package com.branischweiger.wspf

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicLongArray
import kotlin.coroutines.coroutineContext

object ServiceState {
    private val _running = MutableStateFlow(false)
    val running = _running.asStateFlow()

    private val _wifiIp = MutableStateFlow<String?>(null)
    val wifiIp = _wifiIp.asStateFlow()

    /** ruleId -> текст ошибки привязки/статуса (пусто = работает). */
    private val _ruleStatus = MutableStateFlow<Map<Long, String>>(emptyMap())
    val ruleStatus = _ruleStatus.asStateFlow()

    /** ruleId -> [0] принято от клиентов, [1] отправлено клиентам. */
    private val _traffic = ConcurrentHashMap<Long, AtomicLongArray>()

    /** Снимок счётчиков трафика для UI. */
    fun trafficSnapshot(): Map<Long, LongArray> =
        _traffic.mapValues { longArrayOf(it.value[0], it.value[1]) }

    internal fun addTraffic(ruleId: Long, dir: Int, bytes: Long) {
        _traffic.computeIfAbsent(ruleId) { AtomicLongArray(2) }.addAndGet(dir, bytes)
    }

    internal fun clearTraffic() {
        _traffic.clear()
    }

    internal fun setRunning(v: Boolean) { _running.value = v }
    internal fun setWifiIp(ip: String?) { _wifiIp.value = ip }
    internal fun setRuleStatus(id: Long, status: String?) {
        _ruleStatus.value = if (status == null) {
            _ruleStatus.value - id
        } else {
            _ruleStatus.value + (id to status)
        }
    }
}

/**
 * Движок проброса: держит прослушивающий сокет на Wi-Fi-адресе и
 * проксирует трафик на 127.0.0.1:localPort.
 *
 * Отмена: сокеты имеют soTimeout, поэтому блокирующие accept()
 * не держат корутину в заложниках и cancelAndJoin всегда завершается.
 * Активные соединения хранятся в реестре и принудительно закрываются
 * при остановке правила/сервиса.
 */
class ForwardEngine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val jobs = ConcurrentHashMap<Long, List<Job>>()
    private val connections = CopyOnWriteArraySet<Socket>()

    /** Перезапускает все правила с новым адресом привязки. */
    suspend fun restartAll(rules: List<ForwardRule>, bindIp: String) {
        mutex.withLock {
            stopAllLocked()
            rules.forEach { startRuleLocked(it, bindIp) }
        }
    }

    suspend fun stopAll() = mutex.withLock { stopAllLocked() }

    private suspend fun stopAllLocked() {
        // сначала рвём активные соединения и закрывающие сокеты,
        // чтобы accept()/receive() разблокировались
        connections.forEach { runCatching { it.close() } }
        connections.clear()
        val all = jobs.values.flatten()
        jobs.clear()
        all.forEach { it.cancelAndJoin() }
    }

    private fun startRuleLocked(rule: ForwardRule, bindIp: String) {
        jobs[rule.id] = listOf(scope.launch { runTcp(rule, bindIp) })
    }

    private suspend fun runTcp(rule: ForwardRule, bindIp: String) {
        val server = ServerSocket()
        try {
            server.reuseAddress = true
            server.bind(InetSocketAddress(bindIp, rule.externalPort))
            // accept() без таймаута блокирует корутину навсегда — отмена не сработает
            server.soTimeout = POLL_TIMEOUT_MS
            ServiceState.setRuleStatus(rule.id, null)
            while (coroutineContext.isActive) {
                val client = try {
                    server.accept()
                } catch (_: SocketTimeoutException) {
                    continue
                } catch (e: Exception) {
                    if (!coroutineContext.isActive) break
                    ServiceState.setRuleStatus(rule.id, "порт ${rule.externalPort}: ${e.javaClass.simpleName}")
                    break
                }
                connections += client
                scope.launch { handleTcpConnection(client, rule) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ServiceState.setRuleStatus(
                rule.id,
                "порт ${rule.externalPort}: ${e.javaClass.simpleName}",
            )
        } finally {
            runCatching { server.close() }
        }
    }

    private suspend fun handleTcpConnection(client: Socket, rule: ForwardRule) {
        var upstream: Socket? = null
        try {
            val up = Socket()
            upstream = up
            connections += up
            up.tcpNoDelay = true
            up.connect(InetSocketAddress(InetAddress.getByName("127.0.0.1"), rule.localPort), CONNECT_TIMEOUT_MS)
            client.tcpNoDelay = true

            coroutineScope {
                val toTarget = launch {
                    runCatching {
                        pump(client.getInputStream(), up.getOutputStream()) {
                            ServiceState.addTraffic(rule.id, 0, it)
                        }
                    }
                }
                val toClient = launch {
                    runCatching {
                        pump(up.getInputStream(), client.getOutputStream()) {
                            ServiceState.addTraffic(rule.id, 1, it)
                        }
                    }
                }
                toTarget.join()
                toClient.join()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // соединение оборвано/таймаут — просто закрываем
        } finally {
            runCatching { upstream?.close() }
            runCatching { client.close() }
            connections -= client
            upstream?.let { connections -= it }
        }
    }

    /** Копирует поток со счётчиком байт. */
    private fun pump(input: InputStream, output: OutputStream, onBytes: (Long) -> Unit) {
        val buf = ByteArray(COPY_BUFFER)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            if (n > 0) {
                output.write(buf, 0, n)
                output.flush()
                onBytes(n.toLong())
            }
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 5_000
        const val POLL_TIMEOUT_MS = 500
        const val COPY_BUFFER = 16_384
    }
}