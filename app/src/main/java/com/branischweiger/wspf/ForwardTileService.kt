package com.branischweiger.wspf

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Плитка Quick Settings: тапом включает/выключает проброс.
 *
 * Правила берутся из RuleStore (UI автосохраняет валидные правила с
 * debounce 800 мс), поэтому плитка стартует сервис всегда с актуальным
 * списком. Состояние плитки синхронизируется с ServiceState.running —
 * в том числе когда проброс запущен/остановлен из приложения, пока
 * шторка открыта.
 */
class ForwardTileService : TileService() {

    private var scope: CoroutineScope? = null

    override fun onClick() {
        super.onClick()
        if (ServiceState.running.value) {
            stopForwardService(this)
        } else {
            // без валидных правил сервис стартует и показывает
            // «Правила проброса не заданы» — не критично
            runCatching { startForwardService(this) }
        }
    }

    override fun onStartListening() {
        super.onStartListening()
        qsTile.label = getString(R.string.app_name)
        // иконка берётся из манифеста (android:icon)
        qsTile.state = if (ServiceState.running.value) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { s ->
            s.launch {
                ServiceState.running.collect { running ->
                    qsTile.state = if (running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                }
            }
        }
    }

    override fun onStopListening() {
        super.onStopListening()
        scope?.cancel()
        scope = null
    }
}