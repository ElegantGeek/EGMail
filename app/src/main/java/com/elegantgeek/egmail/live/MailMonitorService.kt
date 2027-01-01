package com.elegantgeek.egmail.live

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.elegantgeek.egmail.core.AppGraph
import com.elegantgeek.egmail.data.Account
import com.elegantgeek.egmail.data.FolderRole
import com.elegantgeek.egmail.data.Message
import com.elegantgeek.egmail.eglc.EglcLevel
import com.elegantgeek.egmail.mail.MailClient
import com.elegantgeek.egmail.mail.MimeParser
import com.elegantgeek.egmail.verify.VerificationEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.mail.Folder as JFolder
import javax.mail.Message as JMessage
import javax.mail.Store
import javax.mail.UIDFolder
import javax.mail.internet.MimeMessage
import kotlin.coroutines.cancellation.CancellationException

/**
 * 实时邮件监测前台服务：
 * - 每个账号保持一条 IMAP 收件箱长连接，每 [POLL_INTERVAL_MS] 毫秒拉取 UID > 上次游标的新邮件（QQ/163/Gmail 通用）；
 * - 新邮件解析 + 本地规则识别后落库，验证码 / 验证链接立刻推实时通知（Android 16 Live Updates / 流体云 / 上岛）；
 * - 断线自动重连，UIDVALIDITY 变化或首次启动时以服务器最新 UID 建基线，避免把历史邮件当新邮件提醒；
 * - 只记录事件与布尔/数量字段，不记录验证码、链接、正文、口令。
 */
class MailMonitorService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = ConcurrentHashMap<Long, Job>()
    private val connected = AtomicInteger(0)
    private var supervisor: Job? = null

    override fun onCreate() {
        super.onCreate()
        if (!AppGraph.isReady) AppGraph.init(applicationContext)
        VerificationNotifier.ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            AppGraph.prefs.liveMonitorEnabled = false
            LiveMonitor.update(LiveMonitor.State(running = false))
            stopSelf()
            return START_NOT_STICKY
        }
        startAsForeground()
        if (!AppGraph.prefs.liveMonitorEnabled) {
            stopSelf()
            return START_NOT_STICKY
        }
        LiveMonitor.update(LiveMonitor.State(running = true, accounts = runCatching { AppGraph.db.accounts().size }.getOrDefault(0)))
        if (supervisor?.isActive != true) {
            supervisor = scope.launch { superviseAccounts() }
        }
        return START_STICKY
    }

    private fun startAsForeground() {
        val notif = VerificationNotifier.buildMonitorNotification(this)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(VerificationNotifier.MONITOR_NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(VerificationNotifier.MONITOR_NOTIF_ID, notif)
        }
    }

    override fun onDestroy() {
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        supervisor?.cancel()
        supervisor = null
        scope.cancel()
        LiveMonitor.update(LiveMonitor.State(running = false))
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        AppGraph.log(EglcLevel.Info, "live", "monitor service stopped")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private suspend fun superviseAccounts() {
        while (scope.isActive && AppGraph.prefs.liveMonitorEnabled) {
            val accounts = runCatching { AppGraph.db.accounts() }.getOrDefault(emptyList())
            val ids = accounts.map { it.id }.toSet()
            val removed = jobs.keys.filter { it !in ids }
            for (id in removed) {
                jobs.remove(id)?.cancel()
                AppGraph.prefs.clearMonitorCursor(id)
            }
            for (a in accounts) {
                if (jobs[a.id]?.isActive != true) {
                    jobs[a.id] = scope.launch { monitorAccount(a.id) }
                }
            }
            LiveMonitor.update(
                LiveMonitor.State(
                    running = true,
                    accounts = accounts.size,
                    connected = connected.get(),
                    message = if (accounts.isEmpty()) "还没有账号" else "",
                ),
            )
            delay(SUPERVISE_INTERVAL_MS)
        }
    }

    private suspend fun monitorAccount(accountId: Long) {
        var initialized = false
        var lastUid = -1L
        var validity = -1L
        var backoff = 2_000L
        while (scope.isActive && AppGraph.prefs.liveMonitorEnabled) {
            val acc = runCatching { AppGraph.db.account(accountId) }.getOrNull() ?: break
            val pwd = runCatching { AppGraph.decryptPassword(acc) }.getOrDefault("")
            if (pwd.isBlank()) {
                delay(15_000)
                continue
            }
            var store: Store? = null
            var folder: JFolder? = null
            var counted = false
            try {
                store = MailClient.openStore(acc, pwd)
                val inboxRow = runCatching { AppGraph.db.folders(accountId).firstOrNull { it.role == FolderRole.INBOX } }.getOrNull()
                val serverName = inboxRow?.serverName ?: "INBOX"
                val remote = store.getFolder(serverName)
                remote.open(JFolder.READ_ONLY)
                folder = remote
                val uidFolder = remote as? UIDFolder ?: throw IllegalStateException("IMAP 文件夹不支持 UID")
                val folderId = inboxRow?.id ?: AppGraph.db.ensureFolder(accountId, serverName, serverName, FolderRole.INBOX).id
                val v = uidFolder.uidValidity
                if (!initialized) {
                    val storedValidity = AppGraph.prefs.monitorUidValidity(accountId)
                    val storedUid = AppGraph.prefs.monitorUid(accountId)
                    if (storedUid >= 0 && storedValidity == v) {
                        lastUid = storedUid
                        validity = v
                        AppGraph.log(
                            EglcLevel.Info, "live", "monitor resumed",
                            JSONObject().put("accountId", accountId).put("cursorUid", lastUid).toString(),
                        )
                    } else {
                        lastUid = latestUid(remote, uidFolder)
                        validity = v
                        AppGraph.prefs.setMonitorCursor(accountId, lastUid, validity)
                        AppGraph.log(
                            EglcLevel.Info, "live", "monitor baseline set",
                            JSONObject().put("accountId", accountId).put("baselineUid", lastUid).toString(),
                        )
                    }
                    initialized = true
                } else if (validity != v) {
                    lastUid = latestUid(remote, uidFolder)
                    validity = v
                    AppGraph.prefs.setMonitorCursor(accountId, lastUid, validity)
                    AppGraph.log(EglcLevel.Info, "live", "monitor uidvalidity changed", JSONObject().put("accountId", accountId).toString())
                }
                connected.incrementAndGet()
                counted = true
                backoff = 2_000L
                while (scope.isActive && AppGraph.prefs.liveMonitorEnabled) {
                    val arrived = uidFolder.getMessagesByUID(lastUid + 1, UIDFolder.LASTUID) ?: emptyArray()
                    val fresh = ArrayList<Pair<Long, JMessage>>()
                    for (m in arrived) {
                        val uid = runCatching { uidFolder.getUID(m) }.getOrNull() ?: continue
                        if (uid > lastUid) fresh += uid to (m as JMessage)
                    }
                    fresh.sortBy { it.first }
                    for ((uid, jm) in fresh) {
                        processIncoming(acc, folderId, uid, jm)
                        lastUid = maxOf(lastUid, uid)
                        AppGraph.prefs.setMonitorCursor(accountId, lastUid, validity)
                    }
                    delay(POLL_INTERVAL_MS)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                AppGraph.log(
                    EglcLevel.Warn, "live", "monitor connection error",
                    JSONObject().put("accountId", accountId).put("error", t.message ?: t.javaClass.simpleName).toString(),
                )
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(30_000L)
            } finally {
                if (counted) connected.decrementAndGet()
                runCatching { folder?.close(false) }
                runCatching { store?.close() }
            }
        }
    }

    private fun latestUid(folder: JFolder, uidFolder: UIDFolder): Long {
        val count = folder.messageCount
        if (count <= 0) return 0L
        val last = folder.getMessage(count) ?: return 0L
        return runCatching { uidFolder.getUID(last) }.getOrDefault(0L)
    }

    private fun processIncoming(acc: Account, folderId: Long, uid: Long, jm: JMessage) {
        val parsed = runCatching { MimeParser.parse(jm as? MimeMessage ?: return) }.getOrNull() ?: return
        val vr = if (AppGraph.prefs.verifyEnabled) {
            VerificationEngine.analyze(parsed.subject, parsed.bodyText, parsed.bodyHtml, AppGraph.prefs.extraCodeKeywords)
        } else {
            null
        }
        val msg = Message(
            accountId = acc.id,
            folderId = folderId,
            uid = uid,
            messageId = parsed.messageId,
            subject = parsed.subject,
            fromName = parsed.fromName,
            fromAddr = parsed.fromAddr,
            toAddr = parsed.toAddr,
            ccAddr = parsed.ccAddr,
            dateMillis = parsed.dateMillis,
            preview = parsed.preview,
            bodyText = parsed.bodyText,
            bodyHtml = parsed.bodyHtml,
            unread = true,
            hasAttachments = parsed.hasAttachments,
            verificationCode = vr?.code ?: "",
            verificationLinks = if (vr != null && vr.links.isNotEmpty()) JSONArray(vr.links).toString() else "[]",
            fetchedAt = System.currentTimeMillis(),
        )
        val result = AppGraph.db.upsertMessages(listOf(msg))
        if (result.newCount > 0) {
            for (m in result.inserted) {
                val posted = VerificationNotifier.notifyMessage(this, acc, m, requireRecent = true)
                AppGraph.log(
                    EglcLevel.Info, "live", "new mail processed",
                    JSONObject()
                        .put("accountId", acc.id)
                        .put("hasCode", m.verificationCode.isNotBlank())
                        .put("linkCount", m.links.size)
                        .put("alertPosted", posted)
                        .toString(),
                )
            }
            AppGraph.bumpData()
        }
    }

    companion object {
        const val ACTION_STOP = "com.elegantgeek.egmail.action.STOP_MONITOR"
        const val POLL_INTERVAL_MS = 5_000L
        private const val SUPERVISE_INTERVAL_MS = 10_000L
    }
}
