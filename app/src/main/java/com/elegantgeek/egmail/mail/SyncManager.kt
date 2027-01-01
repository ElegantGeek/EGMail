package com.elegantgeek.egmail.mail

import com.elegantgeek.egmail.core.AppGraph
import com.elegantgeek.egmail.data.Account
import com.elegantgeek.egmail.data.Folder
import com.elegantgeek.egmail.data.FolderRole
import com.elegantgeek.egmail.data.Message
import com.elegantgeek.egmail.eglc.EglcLevel
import com.elegantgeek.egmail.live.VerificationNotifier
import com.elegantgeek.egmail.verify.VerificationEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

data class SyncState(
    val syncing: Boolean = false,
    val message: String = "",
)

/** 同步调度：统一收件箱 / 单账号 / 单文件夹拉取 → 解析 → 验证码识别 → 落库。 */
class SyncManager(private val app: AppGraph) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(SyncState())
    val state: StateFlow<SyncState> = _state.asStateFlow()

    /** 后台触发全部账号同步（已在进行则忽略）。 */
    fun syncAll(reason: String) {
        if (_state.value.syncing) return
        scope.launch {
            runSyncAll(reason)
        }
    }

    /** 阻塞式同步（Worker 使用）。 */
    fun syncAllBlocking(reason: String) {
        if (_state.value.syncing) return
        runSyncAll(reason)
    }

    private fun runSyncAll(reason: String) {
        _state.value = SyncState(syncing = true, message = "")
        val accounts = app.db.accounts()
        var okCount = 0
        val errors = ArrayList<String>()
        app.log(EglcLevel.Info, "sync", "sync all started", JSONObject().put("reason", reason).put("accounts", accounts.size).toString())
        for (acc in accounts) {
            try {
                syncAccountInternal(acc)
                okCount++
            } catch (t: Throwable) {
                errors += "${acc.email}: ${t.message ?: t.javaClass.simpleName}"
                app.log(
                    EglcLevel.Error, "sync", "account sync failed",
                    JSONObject().put("accountId", acc.id).put("error", t.message ?: t.javaClass.simpleName).toString(),
                )
            }
        }
        app.prefs.lastSyncAt = System.currentTimeMillis()
        val msg = when {
            accounts.isEmpty() -> "还没有账号，先到设置里添加邮箱"
            errors.isEmpty() -> "同步完成：$okCount 个账号"
            else -> "同步完成：成功 $okCount，失败 ${errors.size}"
        }
        _state.value = SyncState(syncing = false, message = msg)
        app.log(
            EglcLevel.Info, "sync", "sync all finished",
            JSONObject().put("ok", okCount).put("failed", errors.size).toString(),
        )
        app.bumpData()
    }

    /** 单账号同步（手动触发，异步）。 */
    fun syncAccount(accountId: Long) {
        scope.launch {
            val acc = app.db.account(accountId) ?: return@launch
            _state.value = SyncState(syncing = true, message = "")
            try {
                val n = syncAccountInternal(acc)
                _state.value = SyncState(syncing = false, message = "同步完成：${acc.name}（${n.newCount} 封新邮件）")
                app.prefs.lastSyncAt = System.currentTimeMillis()
            } catch (t: Throwable) {
                _state.value = SyncState(syncing = false, message = "同步失败：${t.message ?: t.javaClass.simpleName}")
            }
            app.bumpData()
        }
    }

    /** 同步某文件夹（点开文件夹时按需拉取，异步）。 */
    fun syncFolder(folderId: Long) {
        scope.launch {
            val folder = app.db.folder(folderId) ?: return@launch
            val acc = app.db.account(folder.accountId) ?: return@launch
            _state.value = SyncState(syncing = true, message = "")
            try {
                val n = syncFolderInternal(acc, folder)
                _state.value = SyncState(syncing = false, message = "同步完成：${folder.displayName}（${n.newCount} 封新邮件）")
            } catch (t: Throwable) {
                _state.value = SyncState(syncing = false, message = "同步失败：${t.message ?: t.javaClass.simpleName}")
            }
            app.bumpData()
        }
    }

    data class AccountSyncResult(val newCount: Int, val fetched: Int)

    private fun syncAccountInternal(acc: Account): AccountSyncResult {
        val pwd = app.decryptPassword(acc)
        if (pwd.isBlank()) throw IllegalStateException("账号未保存口令")
        val remoteFolders = MailClient.listFolders(acc, pwd)
        val folders = app.db.upsertFolders(acc.id, remoteFolders)
        val inbox = folders.firstOrNull { it.role == FolderRole.INBOX } ?: throw IllegalStateException("未找到收件箱")
        val r = syncFolderInternal(acc, inbox, pwd)
        app.log(
            EglcLevel.Info, "sync", "account sync ok",
            JSONObject().put("accountId", acc.id).put("folders", folders.size).put("fetched", r.fetched).put("new", r.newCount).toString(),
        )
        return r
    }

    private fun syncFolderInternal(acc: Account, folder: Folder, pwd: String = app.decryptPassword(acc)): AccountSyncResult {
        if (pwd.isBlank()) throw IllegalStateException("账号未保存口令")
        val fetched = MailClient.fetchFolder(acc, pwd, folder.serverName, app.prefs.fetchLimit)
        val now = System.currentTimeMillis()
        val verifyEnabled = app.prefs.verifyEnabled
        val extra = app.prefs.extraCodeKeywords
        val messages = fetched.map { f ->
            val p = f.parsed
            val vr = if (verifyEnabled) VerificationEngine.analyze(p.subject, p.bodyText, p.bodyHtml, extra) else null
            val linksJson = if (vr != null && vr.links.isNotEmpty()) JSONArray(vr.links).toString() else "[]"
            Message(
                accountId = acc.id,
                folderId = folder.id,
                uid = f.uid,
                messageId = p.messageId,
                subject = p.subject,
                fromName = p.fromName,
                fromAddr = p.fromAddr,
                toAddr = p.toAddr,
                ccAddr = p.ccAddr,
                dateMillis = p.dateMillis,
                preview = p.preview,
                bodyText = p.bodyText,
                bodyHtml = p.bodyHtml,
                unread = f.unread,
                hasAttachments = p.hasAttachments,
                verificationCode = vr?.code ?: "",
                verificationLinks = linksJson,
                fetchedAt = now,
            )
        }
        val upserted = app.db.upsertMessages(messages)
        app.log(
            EglcLevel.Debug, "verify", "verification scan finished",
            JSONObject()
                .put("accountId", acc.id)
                .put("fetched", messages.size)
                .put("new", upserted.newCount)
                .put("withCode", messages.count { it.verificationCode.isNotBlank() })
                .put("withLinks", messages.count { it.links.isNotEmpty() })
                .toString(),
        )
        // 新同步到的近期验证邮件也推实时提醒（后台监测可能未运行时的兜底；旧邮件由 isRecent 过滤）
        for (m in upserted.inserted) {
            if (m.hasVerification) {
                runCatching { VerificationNotifier.notifyMessage(app.appContext, acc, m, requireRecent = true) }
            }
        }
        return AccountSyncResult(newCount = upserted.newCount, fetched = messages.size)
    }
}
