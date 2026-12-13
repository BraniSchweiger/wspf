package com.branischweiger.wspf

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Точечная проверка: слушается ли порт на 127.0.0.1 или ::1.
 * Используется диалогом правила при ручном вводе порта.
 */
object PortProber {

    private const val CONNECT_TIMEOUT_MS = 300
    private val LOOPBACKS = listOf("127.0.0.1", "::1")

    suspend fun isListening(port: Int): Boolean = withContext(Dispatchers.IO) {
        LOOPBACKS.any { addr ->
            try {
                Socket().use { s ->
                    s.connect(InetSocketAddress(InetAddress.getByName(addr), port), CONNECT_TIMEOUT_MS)
                }
                true
            } catch (_: Exception) {
                false
            }
        }
    }
}