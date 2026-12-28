package com.branischweiger.wspf

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class ForwardService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val shutdownScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val engine = ForwardEngine()
    private var watchJob: Job? = null
    private var rulesJob: Job? = null
    private var currentIp: String? = null

    private val store: RuleStore by lazy { (application as PortForwardsApp).ruleStore }

    /**
     * Персистентный флаг работы проброса: ServiceState.running живёт только
     * в памяти процесса, а плитка Quick Settings и экран настроек должны
     * знать состояние и после перезапуска процесса/выгрузки окна.
     */
    private val statePrefs by lazy {
        getSharedPreferences("service", Context.MODE_PRIVATE)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_RESTART -> {
                // счётчики трафика — с последнего запуска проброса
                ServiceState.clearTraffic()
                startForegroundCompat()
                scope.launch {
                    val ip = wifiIp()
                    currentIp = ip
                    ServiceState.setWifiIp(ip)
                    if (ip != null) engine.restartAll(store.rules.value, ip)
                    updateNotification(if (ip == null) "Wi-Fi недоступен" else null)
                }
            }
            else -> {
                ServiceState.clearTraffic()
                startForegroundCompat()
            }
        }

        startWatchers()
        ServiceState.setRunning(true)
        statePrefs.edit().putBoolean("running", true).apply()
        return START_STICKY
    }

    private fun startWatchers() {
        watchJob?.cancel()
        watchJob = scope.launch {
            while (isActive) {
                val ip = wifiIp()
                if (ip == null) {
                    if (currentIp != null) {
                        currentIp = null
                        engine.stopAll()
                        ServiceState.setWifiIp(null)
                        updateNotification("Wi-Fi недоступен")
                    }
                } else if (ip != currentIp) {
                    currentIp = ip
                    ServiceState.setWifiIp(ip)
                    engine.restartAll(store.rules.value, ip)
                    updateNotification(null)
                }
                delay(IP_POLL_MS)
            }
        }

        rulesJob?.cancel()
        rulesJob = scope.launch {
            store.rules.collectLatest { rules ->
                val ip = currentIp
                if (ip != null) {
                    engine.restartAll(rules, ip)
                    // порты в уведомлении должны совпадать с текущими правилами
                    updateNotification(null)
                }
            }
        }
    }

    override fun onDestroy() {
        ServiceState.setRunning(false)
        ServiceState.setWifiIp(null)
        statePrefs.edit().putBoolean("running", false).apply()
        watchJob?.cancel()
        rulesJob?.cancel()
        scope.cancel()
        // Останавливаем сокеты в отдельном scope: основной scope.cancel()
        // выше убил бы попытку сделать это в нём.
        shutdownScope.launch {
            engine.stopAll()
            shutdownScope.cancel()
        }
        super.onDestroy()
    }

    private fun startForegroundCompat() {
        createChannel()
        val notification = buildNotification("Запуск…")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(wifiOverride: String?) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val text = wifiOverride
            ?: currentIp?.let {
                if (store.rules.value.isEmpty()) "Правила проброса не заданы"
                else "Проброс активен · $it"
            }
            ?: "Ожидание Wi-Fi"
        nm.notify(NOTIFICATION_ID, buildNotification(text))
    }

    private fun buildNotification(text: String): Notification {
        val contentIntent = android.app.PendingIntent.getActivity(
            this, 0,
            android.content.Intent(this, MainActivity::class.java),
            android.app.PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = android.app.PendingIntent.getService(
            this, REQUEST_STOP,
            android.content.Intent(this, ForwardService::class.java).setAction(ACTION_STOP),
            android.app.PendingIntent.FLAG_IMMUTABLE,
        )
        val restartIntent = android.app.PendingIntent.getService(
            this, REQUEST_RESTART,
            android.content.Intent(this, ForwardService::class.java).setAction(ACTION_RESTART),
            android.app.PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_forward)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setColor(ContextCompat.getColor(this, R.color.wspf_accent))
            .setOngoing(true)
            .setContentIntent(contentIntent)
            // порядок как в макете шторки: сначала «Перезапустить»,
            // затем основное действие «Остановить»
            .addAction(R.drawable.ic_action_restart, getString(R.string.action_restart), restartIntent)
            .addAction(R.drawable.ic_action_stop, getString(R.string.action_stop), stopIntent)
        // при раскрытии — по строке на правило: «Название → порт»
        val rules = store.rules.value
        if (rules.isNotEmpty()) {
            val style = NotificationCompat.InboxStyle()
            rules.forEach { r ->
                val name = if (r.name.isNotBlank()) r.name else "Правило"
                style.addLine("$name → ${r.externalPort}")
            }
            builder.setStyle(style)
        }
        return builder.build()
    }

    private fun createChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.channel_forward), NotificationManager.IMPORTANCE_LOW),
        )
    }

    /** Текущий IP Wi-Fi-интерфейса или null. */
    private fun wifiIp(): String? {
        val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        @Suppress("DEPRECATION")
        val ipInt = wm.connectionInfo?.ipAddress ?: 0
        if (ipInt == 0) return null
        // connectionInfo.ipAddress упакован little-endian:
        // первый октет — младший байт
        return listOf(0, 8, 16, 24).joinToString(".") { shift ->
            (ipInt shr shift).and(0xFF).toString()
        }
    }

    companion object {
        const val ACTION_STOP = "com.branischweiger.wspf.STOP"
        const val ACTION_RESTART = "com.branischweiger.wspf.RESTART"
        private const val CHANNEL_ID = "forward"
        private const val NOTIFICATION_ID = 1
        private const val IP_POLL_MS = 5_000L
        private const val REQUEST_STOP = 11
        private const val REQUEST_RESTART = 12
    }
}

fun startForwardService(ctx: Context) {
    val i = Intent(ctx, ForwardService::class.java)
    ctx.startForegroundService(i)
}

fun stopForwardService(ctx: Context) {
    ctx.startService(Intent(ctx, ForwardService::class.java).setAction(ForwardService.ACTION_STOP))
}