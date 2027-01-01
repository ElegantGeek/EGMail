package com.elegantgeek.egmail.mail

import com.elegantgeek.egmail.data.Account
import com.elegantgeek.egmail.data.Folder
import com.elegantgeek.egmail.data.FolderRole
import com.elegantgeek.egmail.data.Message
import java.util.Date
import java.util.Properties
import javax.mail.Address
import javax.mail.Flags
import javax.mail.Folder as JFolder
import javax.mail.Message as JMessage
import javax.mail.Session
import javax.mail.Transport
import javax.mail.UIDFolder
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage

data class ConnectionTestResult(val imapOk: Boolean, val smtpOk: Boolean, val detail: String)

data class FetchedMail(
    val uid: Long,
    val parsed: ParsedMail,
    val unread: Boolean,
)

/** IMAP / SMTP 访问封装（Android 版 JavaMail）。阻塞调用，必须在 IO 线程执行。 */
object MailClient {

    private fun baseProps(): Properties = Properties().apply {
        put("mail.transport.protocol", "smtp")
        put("mail.smtp.auth", "true")
        put("mail.smtp.connectiontimeout", "15000")
        put("mail.smtp.timeout", "20000")
        put("mail.smtp.writetimeout", "20000")
        put("mail.imap.connectiontimeout", "15000")
        put("mail.imap.timeout", "20000")
        put("mail.imaps.connectiontimeout", "15000")
        put("mail.imaps.timeout", "20000")
    }

    internal fun openStore(account: Account, password: String): javax.mail.Store {
        val sec = account.imapSecurity
        val protocol = if (sec == MailPresets.SEC_SSL) "imaps" else "imap"
        val p = baseProps()
        val prefix = "mail.$protocol"
        put(p, "$prefix.host", account.imapHost)
        put(p, "$prefix.port", account.imapPort.toString())
        when (sec) {
            MailPresets.SEC_SSL -> {
                put(p, "$prefix.ssl.enable", "true")
            }
            MailPresets.SEC_STARTTLS -> {
                put(p, "$prefix.starttls.enable", "true")
                put(p, "$prefix.starttls.required", "true")
            }
            else -> put(p, "$prefix.ssl.enable", "false")
        }
        val session = Session.getInstance(p)
        val store = session.getStore(protocol)
        store.connect(account.imapHost, account.imapPort, account.loginUser(), password)
        // 网易（163/126）要求客户端发送 IMAP ID 命令，否则报 Unsafe Login；QQ 等也兼容
        runCatching {
            val idMethod = store.javaClass.getMethod("id", Map::class.java)
            idMethod.invoke(store, mapOf("name" to "EGMail", "version" to com.elegantgeek.egmail.BuildConfig.VERSION_NAME, "vendor" to "ElegantGeek"))
        }
        return store
    }

    private fun put(p: Properties, key: String, value: String) {
        p.setProperty(key, value)
    }

    fun Account.loginUser(): String = username.ifBlank { email }

    // ───────────── 连接测试 ─────────────

    fun testConnection(account: Account, password: String): ConnectionTestResult {
        var imapOk = false
        var smtpOk = false
        val sb = StringBuilder()
        try {
            val store = openStore(account, password)
            store.use2 {
                val inbox = it.getFolder("INBOX")
                inbox.open(JFolder.READ_ONLY)
                sb.append("IMAP 连接成功（收件箱 ${inbox.messageCount} 封）")
                runCatching { inbox.close(false) }
                imapOk = true
            }
        } catch (t: Throwable) {
            sb.append("IMAP 失败：").append(t.message ?: t.javaClass.simpleName)
        }
        sb.append('\n')
        try {
            val tr = openTransport(account, password)
            runCatching { tr.close() }
            smtpOk = true
            sb.append("SMTP 连接成功")
        } catch (t: Throwable) {
            sb.append("SMTP 失败：").append(t.message ?: t.javaClass.simpleName)
        }
        return ConnectionTestResult(imapOk, smtpOk, sb.toString())
    }

    // ───────────── 文件夹 ─────────────

    fun listFolders(account: Account, password: String): List<Folder> {
        val store = openStore(account, password)
        val out = LinkedHashMap<String, Folder>()
        fun add(name: String, role: String) {
            val key = name.uppercase()
            out[key] = Folder(accountId = account.id, serverName = name, displayName = name, role = role)
        }
        runCatching {
            store.use2 { s ->
                val list = s.defaultFolder.list("*") ?: emptyArray()
                for (f in list) add(f.fullName, detectRole(f.fullName, f.type))
            }
        }
        if (out.keys.none { it == "INBOX" }) add("INBOX", FolderRole.INBOX)
        // 收件箱排最前
        return out.values.sortedWith(compareBy<Folder> { if (it.role == FolderRole.INBOX) 0 else 1 }.thenBy { it.serverName })
    }

    private fun detectRole(name: String, type: Int): String {
        val n = name.lowercase()
        val leaf = n.substringAfterLast('/').substringAfterLast('.')
        if (n == "inbox" || leaf == "inbox") return FolderRole.INBOX
        if (leaf.contains("sent") || name.contains("已发送") || leaf.contains("sentmail") || leaf.contains("sent items")) return FolderRole.SENT
        if (leaf.contains("draft") || name.contains("草稿")) return FolderRole.DRAFTS
        if (leaf.contains("trash") || leaf.contains("deleted") || name.contains("废件") || name.contains("已删除")) return FolderRole.TRASH
        if (leaf.contains("archive") || name.contains("归档")) return FolderRole.ARCHIVE
        return FolderRole.OTHER
    }

    // ───────────── 拉取邮件 ─────────────

    fun fetchFolder(account: Account, password: String, folderServerName: String, limit: Int): List<FetchedMail> {
        val store = openStore(account, password)
        return store.use2 { s ->
            val folder = s.getFolder(folderServerName)
            folder.open(JFolder.READ_ONLY)
            try {
                val total = folder.messageCount
                if (total <= 0) return@use2 emptyList()
                val start = maxOf(1, total - limit + 1)
                val msgs = folder.getMessages(start, total)
                val uidFolder = folder as? UIDFolder
                val out = ArrayList<FetchedMail>(msgs.size)
                for (m in msgs) {
                    val jm = m as JMessage
                    val parsed = runCatching { MimeParser.parse(jm as? MimeMessage ?: return@runCatching null) }.getOrNull() ?: continue
                    val uid = runCatching {
                        uidFolder?.getUID(jm) ?: jm.messageNumber.toLong()
                    }.getOrElse { jm.messageNumber.toLong() }
                    val unread = runCatching { !jm.isSet(Flags.Flag.SEEN) }.getOrDefault(true)
                    out += FetchedMail(uid = uid, parsed = parsed, unread = unread)
                }
                out
            } finally {
                runCatching { folder.close(false) }
            }
        }
    }

    // ───────────── 发送 ─────────────

    private fun openTransport(account: Account, password: String): Transport {
        val sec = account.smtpSecurity
        val p = baseProps()
        put(p, "mail.smtp.host", account.smtpHost)
        put(p, "mail.smtp.port", account.smtpPort.toString())
        when (sec) {
            MailPresets.SEC_SSL -> put(p, "mail.smtp.ssl.enable", "true")
            MailPresets.SEC_STARTTLS -> {
                put(p, "mail.smtp.starttls.enable", "true")
                put(p, "mail.smtp.starttls.required", "true")
            }
        }
        val session = Session.getInstance(p)
        val tr = session.getTransport("smtp")
        tr.connect(account.smtpHost, account.smtpPort, account.loginUser(), password)
        return tr
    }

    fun sendPlain(
        account: Account,
        password: String,
        to: String,
        cc: String,
        subject: String,
        body: String,
        inReplyTo: String = "",
        references: String = "",
    ) {
        val sec = account.smtpSecurity
        val p = baseProps()
        put(p, "mail.smtp.host", account.smtpHost)
        put(p, "mail.smtp.port", account.smtpPort.toString())
        when (sec) {
            MailPresets.SEC_SSL -> put(p, "mail.smtp.ssl.enable", "true")
            MailPresets.SEC_STARTTLS -> {
                put(p, "mail.smtp.starttls.enable", "true")
                put(p, "mail.smtp.starttls.required", "true")
            }
        }
        val session = Session.getInstance(p)
        val msg = MimeMessage(session)
        msg.setFrom(InternetAddress(account.email, account.name, "UTF-8"))
        msg.setRecipients(JMessage.RecipientType.TO, parseAddresses(to))
        if (cc.isNotBlank()) msg.setRecipients(JMessage.RecipientType.CC, parseAddresses(cc))
        msg.setSubject(subject, "UTF-8")
        msg.setText(body, "UTF-8")
        msg.setSentDate(Date())
        if (inReplyTo.isNotBlank()) {
            msg.setHeader("In-Reply-To", inReplyTo)
            msg.setHeader("References", if (references.isNotBlank()) references else inReplyTo)
        }
        msg.saveChanges()
        val tr = openTransport(account, password)
        tr.use2 { it.sendMessage(msg, msg.allRecipients) }
    }

    private fun parseAddresses(raw: String): Array<Address> {
        val parsed = InternetAddress.parse(raw, true)
        return Array<Address>(parsed.size) { parsed[it] as Address }
    }

    private inline fun <T : javax.mail.Service, R> T.use2(block: (T) -> R): R =
        try {
            block(this)
        } finally {
            runCatching { close() }
        }
}
