package com.branischweiger.wspf

import android.content.Context
import android.graphics.drawable.Icon
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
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
 * списком.
 *
 * Состояние (активна/нет) берём из ДВУХ источников:
 * - ServiceState.running — in-memory, работает, пока процесс жив;
 * - персистентный флаг «service/running» — выживает после выгрузки
 *   процесса (START_STICKY).
 *
 * Два подводных камня, решённых здесь (проверено на MIUI, Android 10):
 *
 * 1. МГНОВЕННАЯ ПЕРЕРИСОВКА: на MIUI SystemUI перерисовывает живую
 *    плитку только когда иконка выставлена ЯВНО через qsTile.icon +
 *    updateTile(). Чистый setState()+updateTile() визуала не даёт
 *    (цвет меняется лишь при переоткрытии шторки). Поэтому icon
 *    ставим на каждом pushState().
 *
 * 2. ГОНКА КЛИКА: stop/start сервиса асинхронны (stopForwardService
 *    идёт через startService(ACTION_STOP) → stopSelf()), и фактическое
 *    состояние в момент клика ещё СТАРОЕ — collect на ServiceState
 *    пушил бы его обратно поверх оптимистичного. Отсюда pendingState:
 *    целевое состояние клика держится, пока реальное не сойдётся с ним.
 */
class ForwardTileService : TileService() {

    private var scope: CoroutineScope? = null

    /** Целевое состояние после клика; null — нет незавершённого клика. */
    private var pendingState: Int? = null

    private fun isForwarding(): Boolean =
        ServiceState.running.value ||
            getSharedPreferences("service", Context.MODE_PRIVATE)
                .getBoolean("running", false)

    /**
     * Толкает состояние в плитку: приоритет у pendingState (клик),
     * иначе фактическое. Когда реальность сходится с pendingState —
     * клик «закрыт», pendingState сбрасывается.
     */
    private fun pushState() {
        val actual = isForwarding()
        val pending = pendingState
        if (pending != null) {
            if (actual == (pending == Tile.STATE_ACTIVE)) {
                // сервис догнал клик — больше не держим
                pendingState = null
            }
        }
        val target = pendingState
            ?: if (actual) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        // ЯВНАЯ иконка — триггер перерисовки на MIUI (см. шапку класса)
        qsTile.icon = Icon.createWithResource(this, R.drawable.ic_stat_forward)
        qsTile.state = target
        qsTile.updateTile()
        Log.i(TAG, "pushState: actual=$actual pending=$pendingState target=$target")
    }

    override fun onClick() {
        super.onClick()
        val turningOn = !isForwarding()
        Log.i(TAG, "onClick: turningOn=$turningOn")
        // целевое состояние — сразу, до асинхронного старта/стопа
        pendingState =
            if (turningOn) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (turningOn) {
            // без валидных правил сервис стартует и показывает
            // «Правила проброса не заданы» — не критично
            runCatching { startForwardService(this) }
        } else {
            stopForwardService(this)
        }
        pushState()
    }

    override fun onStartListening() {
        super.onStartListening()
        qsTile.label = getString(R.string.app_name)
        pushState()
        Log.i(TAG, "onStartListening: forwarding=${isForwarding()}")
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { s ->
            s.launch {
                // живая синхронизация, пока шторка открыта: проброс
                // могли тронуть из приложения/уведомления
                ServiceState.running.collect {
                    pushState()
                }
            }
        }
    }

    override fun onStopListening() {
        super.onStopListening()
        scope?.cancel()
        scope = null
        Log.i(TAG, "onStopListening")
    }

    companion object {
        private const val TAG = "wspf-tile"
    }
}