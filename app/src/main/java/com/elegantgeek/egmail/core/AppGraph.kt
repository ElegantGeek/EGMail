package com.elegantgeek.egmail.core

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import com.elegantgeek.egmail.data.Account
import com.elegantgeek.egmail.data.MailDb
import com.elegantgeek.egmail.eglc.EgLogStore
import com.elegantgeek.egmail.eglc.EglcLevel
import com.elegantgeek.egmail.live.VerificationNotifier
import com.elegantgeek.egmail.mail.SyncManager
import com.elegantgeek.egmail.mail.SyncWorker
import com.elegantgeek.egmail.mcp.McpRuntime
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** 进程级依赖图：数据库 / 设置 / EGLC 日志 / 同步 / EGM MCP。 */
object AppGraph {
    lateinit var appContext: Context
        private set
    lateinit var prefs: Prefs
        private set
    lateinit var db: MailDb
        private set
    lateinit var logStore: EgLogStore
        private set
    lateinit var sync: SyncManager
        private set
    lateinit var mcp: McpRuntime
        private set

    /** 数据版本号：任何 DB 写入后自增，驱动 Compose 重新查询。 */
    val dataVersion = MutableStateFlow(0)

    val isReady: Boolean get() = ::db.isInitialized
    val eglcVersion: String get() = if (::logStore.isInitialized) EgLogStore.version else "?"

    fun init(context: Context) {
        if (isReady) return
        appContext = context.applicationContext
        prefs = Prefs(appContext)
        db = MailDb(appContext)
        val dir = appContext.filesDir.resolve("eglc").absolutePath
        val store = EgLogStore.open(
            dir = dir,
            appId = EgLogStore.APP_ID,
            minLevel = EglcLevel.Trace,
            maxFiles = EgLogStore.DEFAULT_MAX_FILES,
            maxTotalBytes = EgLogStore.DEFAULT_MAX_TOTAL_BYTES,
            maxAgeDays = EgLogStore.DEFAULT_MAX_AGE_DAYS,
            queueCapacity = EgLogStore.DEFAULT_QUEUE_CAPACITY,
        )
        store.installPanicHook()
        logStore = store
        sync = SyncManager(this)
        mcp = McpRuntime(this)
        VerificationNotifier.ensureChannels(appContext)
        log(EglcLevel.Info, "app", "EGMail started", JSONObject().put("eglc", EgLogStore.version).toString())
        scheduleSync(prefs.syncIntervalMinutes)
        mcp.autoStart()
    }

    fun log(level: EglcLevel, target: String, message: String, fieldsJson: String = "{}") {
        if (!::logStore.isInitialized) return
        runCatching { logStore.log(level, target, message, fieldsJson) }
    }

    fun decryptPassword(account: Account): String = PasswordCrypto.decrypt(account.passwordEnc)

    fun bumpData() {
        dataVersion.value = dataVersion.value + 1
    }

    fun scheduleSync(minutes: Int) {
        runCatching {
            val req = PeriodicWorkRequest.Builder(SyncWorker::class.java, minutes.toLong(), TimeUnit.MINUTES).build()
            WorkManager.getInstance(appContext).enqueueUniquePeriodicWork(
                "egmail-periodic-sync", ExistingPeriodicWorkPolicy.UPDATE, req,
            )
        }
    }
}
