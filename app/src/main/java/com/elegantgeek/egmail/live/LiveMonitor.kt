package com.elegantgeek.egmail.live

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.elegantgeek.egmail.core.AppGraph
import com.elegantgeek.egmail.eglc.EglcLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/** 实时监测开关与服务状态（UI 可观察）。 */
object LiveMonitor {
    data class State(
        val running: Boolean = false,
        val accounts: Int = 0,
        val connected: Int = 0,
        val message: String = "",
    )

    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()

    fun update(s: State) {
        _state.value = s
    }

    fun start(ctx: Context) {
        if (!AppGraph.isReady) AppGraph.init(ctx)
        AppGraph.prefs.liveMonitorEnabled = true
        runCatching {
            ContextCompat.startForegroundService(ctx.applicationContext, Intent(ctx.applicationContext, MailMonitorService::class.java))
        }.onFailure {
            AppGraph.log(EglcLevel.Warn, "live", "start monitor service failed", JSONObject().put("error", it.message ?: it.javaClass.simpleName).toString())
        }
    }

    fun startIfEnabled(ctx: Context) {
        if (!AppGraph.isReady) AppGraph.init(ctx)
        if (AppGraph.prefs.liveMonitorEnabled) start(ctx)
    }

    fun stop(ctx: Context) {
        if (!AppGraph.isReady) AppGraph.init(ctx)
        AppGraph.prefs.liveMonitorEnabled = false
        runCatching { ctx.stopService(Intent(ctx.applicationContext, MailMonitorService::class.java)) }
        ctx.getSystemService(NotificationManager::class.java)?.cancel(VerificationNotifier.MONITOR_NOTIF_ID)
        _state.value = State(running = false)
    }

    fun stopFromNotification(ctx: Context) {
        if (!AppGraph.isReady) AppGraph.init(ctx)
        AppGraph.prefs.liveMonitorEnabled = false
        _state.value = State(running = false)
        runCatching { ctx.stopService(Intent(ctx.applicationContext, MailMonitorService::class.java)) }
    }
}
