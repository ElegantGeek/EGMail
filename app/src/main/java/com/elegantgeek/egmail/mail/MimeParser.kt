package com.elegantgeek.egmail.mail

import com.elegantgeek.egmail.verify.VerificationEngine
import java.nio.charset.Charset
import javax.mail.Address
import javax.mail.Message
import javax.mail.Multipart
import javax.mail.Part
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage
import javax.mail.internet.MimeUtility

/** 解析后的邮件内容（纯文本 + HTML 双份，附件只记是否有）。 */
data class ParsedMail(
    val subject: String,
    val fromName: String,
    val fromAddr: String,
    val toAddr: String,
    val ccAddr: String,
    val messageId: String,
    val dateMillis: Long,
    val bodyText: String,
    val bodyHtml: String,
    val preview: String,
    val hasAttachments: Boolean,
)

/** MIME 解析：递归遍历 multipart，取 text/plain 与 text/html，识别附件。 */
object MimeParser {

    fun parse(msg: MimeMessage): ParsedMail {
        val subject = runCatching { MimeUtility.decodeText(msg.subject ?: "") }.getOrElse { msg.subject ?: "" }
        val from = runCatching { msg.from?.firstOrNull() }.getOrNull()
        val (fromName, fromAddr) = from?.let { addr(it) } ?: ("" to "")
        val to = runCatching { joinAddresses(msg.getRecipients(Message.RecipientType.TO)) }.getOrDefault("")
        val cc = runCatching { joinAddresses(msg.getRecipients(Message.RecipientType.CC)) }.getOrDefault("")
        val messageId = runCatching { msg.messageID ?: "" }.getOrDefault("")
        val date = runCatching { msg.receivedDate?.time ?: msg.sentDate?.time }.getOrNull() ?: System.currentTimeMillis()

        var text: String? = null
        var html: String? = null
        var attachments = false

        fun walk(part: Part, depth: Int) {
            if (depth > 12) return
            runCatching {
                if (part.isMimeType("multipart/*")) {
                    val mp = part.content as? Multipart ?: return
                    for (i in 0 until mp.count) {
                        val child = mp.getBodyPart(i)
                        // 附件：显式 disposition 或带文件名
                        val disp = runCatching { child.disposition }.getOrNull()
                        val fname = runCatching { child.fileName }.getOrNull()
                        if (disp == Part.ATTACHMENT || !fname.isNullOrBlank()) {
                            if (disp == Part.ATTACHMENT || !fname.isNullOrBlank()) attachments = true
                            // 仍然读取内嵌的 text 部分（例如内联图片之外的 alternative）
                            if (!child.isMimeType("text/plain") && !child.isMimeType("text/html")) return@runCatching
                        }
                        walk(child, depth + 1)
                    }
                    return
                }
                if (part.isMimeType("message/rfc822")) {
                    val nested = part.content as? Part
                    if (nested != null) walk(nested, depth + 1)
                    return
                }
                when {
                    part.isMimeType("text/plain") -> if (text.isNullOrBlank()) text = readText(part)
                    part.isMimeType("text/html") -> if (html.isNullOrBlank()) html = readText(part)
                }
            }
        }
        runCatching { walk(msg, 0) }

        val htmlText = html
        val bodyText = when {
            !text.isNullOrBlank() -> text!!
            !htmlText.isNullOrBlank() -> VerificationEngine.htmlToText(htmlText)
            else -> ""
        }
        val preview = bodyText.replace(Regex("\\s+"), " ").trim().take(160)
        return ParsedMail(
            subject = subject.ifBlank { "(无主题)" },
            fromName = fromName,
            fromAddr = fromAddr,
            toAddr = to,
            ccAddr = cc,
            messageId = messageId,
            dateMillis = date,
            bodyText = bodyText,
            bodyHtml = html ?: "",
            preview = preview,
            hasAttachments = attachments,
        )
    }

    private fun addr(a: Address): Pair<String, String> {
        return if (a is InternetAddress) {
            val name = runCatching { MimeUtility.decodeText(a.personal ?: "") }.getOrDefault("")
            name to (a.address ?: "")
        } else {
            "" to (a.toString() ?: "")
        }
    }

    private fun joinAddresses(arr: Array<Address>?): String =
        arr?.joinToString(", ") { a ->
            if (a is InternetAddress) {
                val p = runCatching { MimeUtility.decodeText(a.personal ?: "") }.getOrDefault("")
                if (p.isBlank()) a.address ?: "" else "$p <${a.address}>"
            } else a.toString()
        } ?: ""

    private fun readText(part: Part): String {
        val charsetName = runCatching {
            part.contentType.substringAfter("charset=", "").substringBefore(';').trim().trim('"')
        }.getOrDefault("")
        val charset = runCatching { if (charsetName.isBlank()) Charsets.UTF_8 else Charset.forName(charsetName) }
            .getOrDefault(Charsets.UTF_8)
        val content = runCatching { part.content }.getOrNull()
        if (content is String) return content
        return runCatching { part.inputStream.readBytes().toString(charset) }.getOrDefault("")
    }
}
