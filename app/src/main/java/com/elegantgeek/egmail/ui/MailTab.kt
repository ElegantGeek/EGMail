package com.elegantgeek.egmail.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.elegantgeek.egmail.core.AppGraph
import com.elegantgeek.egmail.data.Account
import com.elegantgeek.egmail.data.Folder
import com.elegantgeek.egmail.data.FolderRole
import com.elegantgeek.egmail.data.Message
import com.elegantgeek.egmail.eglc.EglcLevel
import com.elegantgeek.egmail.mail.MailClient
import com.elegantgeek.egui.ext.EgCardRow
import com.elegantgeek.egui.ext.EgPopupDeckState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Send
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** 写信入口预填内容。 */
data class ComposeTarget(
    val accountId: Long,
    val to: String = "",
    val cc: String = "",
    val subject: String = "",
    val body: String = "",
    val inReplyTo: String = "",
    val references: String = "",
)

@Composable
fun MailTab(deck: EgPopupDeckState) {
    val version by AppGraph.dataVersion.collectAsState()
    val syncState by AppGraph.sync.state.collectAsState()
    val accounts = remember(version) { AppGraph.db.accounts() }
    var selectedAccountId by remember { mutableStateOf<Long?>(null) }
    var openFolder by remember { mutableStateOf<Folder?>(null) }
    var openMessageId by remember { mutableStateOf(-1L) }
    var compose by remember { mutableStateOf<ComposeTarget?>(null) }

    BackHandler(enabled = compose != null) { compose = null }
    BackHandler(enabled = compose == null && openMessageId > 0) { openMessageId = -1 }
    BackHandler(enabled = compose == null && openMessageId <= 0 && openFolder != null) { openFolder = null }

    val target = compose
    when {
        target != null -> ComposePage(target, deck) { compose = null }
        openMessageId > 0 -> ReaderPage(
            messageId = openMessageId,
            accounts = accounts,
            onBack = { openMessageId = -1 },
            onReply = { msg ->
                val acc = accounts.firstOrNull { it.id == msg.accountId }
                if (acc != null) {
                    compose = ComposeTarget(
                        accountId = acc.id,
                        to = msg.fromAddr,
                        subject = if (msg.subject.startsWith("Re:", true)) msg.subject else "Re: ${msg.subject}",
                        body = "\n\n---- ${tr("原邮件", "Original message")} ----\n${msg.bodyText.take(2000)}",
                        inReplyTo = msg.messageId,
                        references = msg.messageId,
                    )
                }
            },
        )
        openFolder != null -> FolderPage(openFolder!!, accounts, onBack = { openFolder = null }, onOpen = { openMessageId = it.id })
        else -> InboxPage(
            accounts = accounts,
            selectedAccountId = selectedAccountId,
            onSelectAccount = { selectedAccountId = it },
            syncMessage = syncState.message,
            onOpen = { openMessageId = it.id },
            onCompose = {
                val accId = selectedAccountId ?: accounts.firstOrNull()?.id
                if (accId == null) {
                    deck.push(
                        title = tr("还没有账号", "No account"),
                        subtitle = tr("请先到「设置 → 账户」添加邮箱账号", "Add a mailbox in Settings → Accounts first"),
                        rows = emptyList(),
                        cancelText = "",
                        confirmText = tr("知道了", "OK"),
                        onCancel = {},
                        onConfirm = {},
                    )
                } else {
                    compose = ComposeTarget(accountId = accId)
                }
            },
        )
    }
}

// ───────────────────────── 收件箱 ─────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InboxPage(
    accounts: List<Account>,
    selectedAccountId: Long?,
    onSelectAccount: (Long?) -> Unit,
    syncMessage: String,
    onOpen: (Message) -> Unit,
    onCompose: () -> Unit,
) {
    val version by AppGraph.dataVersion.collectAsState()
    val messages = remember(version, selectedAccountId) {
        AppGraph.db.inboxMessages(selectedAccountId, 200)
    }
    val accMap = remember(accounts) { accounts.associateBy { it.id } }
    val ctx = LocalContext.current
    val copy = rememberCopyText()

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        PageHeader(tr("邮件", "Mail")) {
            ActionIcon(MiuixIcons.Symbol.Refresh.toImageVector(), tr("同步", "Sync"), onClick = {
                AppGraph.sync.syncAll("manual")
            })
            ActionIcon(MiuixIcons.Symbol.Edit.toImageVector(), tr("写信", "Compose"), onClick = onCompose)
        }
        if (syncMessage.isNotBlank()) {
            Text(
                text = syncMessage,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (accounts.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val allSelected = selectedAccountId == null
                Chip(
                    text = tr("全部", "All"),
                    background = if (allSelected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surfaceContainerHigh,
                    contentColor = if (allSelected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface,
                    onClick = { onSelectAccount(null) },
                )
                for (a in accounts) {
                    val sel = selectedAccountId == a.id
                    Chip(
                        text = a.name.ifBlank { a.email },
                        background = if (sel) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surfaceContainerHigh,
                        contentColor = if (sel) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface,
                        onClick = { onSelectAccount(if (sel) null else a.id) },
                    )
                }
            }
        }
        if (accounts.isEmpty()) {
            EmptyHint(tr("还没有邮箱账号\n请到「设置 → 账户」添加 QQ / 网易 / Gmail 或自定义 IMAP 邮箱", "No mailbox yet.\nAdd QQ / NetEase / Gmail or custom IMAP in Settings → Accounts"))
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = pageListPadding(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (messages.isEmpty()) {
                    item {
                        EmptyHint(tr("收件箱是空的，点右上角刷新按钮同步邮件", "Inbox is empty. Tap refresh to sync."))
                    }
                }
                items(messages, key = { it.id }) { m ->
                    MessageCard(
                        m = m,
                        account = accMap[m.accountId],
                        onClick = { onOpen(m) },
                        onCopyCode = { code -> copy(code, tr("已复制验证码", "Code copied")) },
                        onOpenLink = { url -> openUrl(ctx, url) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MessageCard(
    m: Message,
    account: Account?,
    onClick: () -> Unit,
    onCopyCode: (String) -> Unit,
    onOpenLink: (String) -> Unit,
) {
    val ctx = LocalContext.current
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        insideMargin = PaddingValues(12.dp),
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(width = 4.dp, height = 16.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(account?.color?.let { Color(it) } ?: MiuixTheme.colorScheme.primary),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = m.fromName.ifBlank { m.fromAddr },
                    style = MiuixTheme.textStyles.body1,
                    color = MiuixTheme.colorScheme.onSurface,
                    fontWeight = if (m.unread) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (m.unread) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(MiuixTheme.colorScheme.primary),
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = formatMessageTime(m.dateMillis),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = m.subject,
                style = MiuixTheme.textStyles.body1,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (m.preview.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = m.preview,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (m.hasVerification) {
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (m.verificationCode.isNotBlank()) {
                        Chip(
                            text = tr("验证码 ${m.verificationCode} · 复制", "Code ${m.verificationCode} · Copy"),
                            background = MiuixTheme.colorScheme.primary,
                            contentColor = MiuixTheme.colorScheme.onPrimary,
                            onClick = { onCopyCode(m.verificationCode) },
                        )
                    }
                    m.links.take(2).forEachIndexed { i, url ->
                        Chip(
                            text = if (i == 0) tr("打开验证链接", "Open verification link") else tr("验证链接 ${i + 1}", "Link ${i + 1}"),
                            background = MiuixTheme.colorScheme.secondaryContainer,
                            contentColor = MiuixTheme.colorScheme.onSecondaryContainer,
                            onClick = { if (url.startsWith("http")) openUrl(ctx, url) else onOpenLink(url) },
                        )
                    }
                }
            }
        }
    }
}

// ───────────────────────── 读信 ─────────────────────────

@Composable
private fun ReaderPage(messageId: Long, accounts: List<Account>, onBack: () -> Unit, onReply: (Message) -> Unit) {
    val version by AppGraph.dataVersion.collectAsState()
    val m = remember(messageId, version) { AppGraph.db.message(messageId) }
    val ctx = LocalContext.current
    val copy = rememberCopyText()
    LaunchedEffect(messageId) {
        AppGraph.db.markRead(messageId, false)
        AppGraph.bumpData()
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        SubPageHeader(tr("邮件详情", "Message"), onBack = onBack) {
            if (m != null) {
                ActionIcon(MiuixIcons.Symbol.Send.toImageVector(), tr("回复", "Reply"), onClick = { onReply(m) })
            }
        }
        if (m == null) {
            EmptyHint(tr("邮件不存在", "Message not found"))
            return@Column
        }
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = pageListPadding()) {
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                    Text(
                        text = m.subject,
                        style = MiuixTheme.textStyles.title2,
                        color = MiuixTheme.colorScheme.onBackground,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = tr("发件人", "From") + "：" + (if (m.fromName.isNotBlank()) "${m.fromName} <${m.fromAddr}>" else m.fromAddr),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    if (m.toAddr.isNotBlank()) {
                        Text(
                            text = tr("收件人", "To") + "：" + m.toAddr,
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    if (m.ccAddr.isNotBlank()) {
                        Text(
                            text = "CC：" + m.ccAddr,
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    Text(
                        text = formatFullTime(m.dateMillis),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    if (m.hasAttachments) {
                        Spacer(Modifier.height(4.dp))
                        Chip(text = tr("含附件", "Has attachments"))
                    }
                }
            }
            if (m.hasVerification) {
                item {
                    Card(modifier = Modifier.fillMaxWidth().padding(top = 10.dp), insideMargin = PaddingValues(14.dp)) {
                        Column {
                            if (m.verificationCode.isNotBlank()) {
                                Text(
                                    text = tr("识别到的验证码", "Detected code"),
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                                Spacer(Modifier.height(4.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = m.verificationCode,
                                        style = MiuixTheme.textStyles.title1,
                                        color = MiuixTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Chip(
                                        text = tr("复制", "Copy"),
                                        background = MiuixTheme.colorScheme.primary,
                                        contentColor = MiuixTheme.colorScheme.onPrimary,
                                        onClick = { copy(m.verificationCode, tr("已复制验证码", "Code copied")) },
                                    )
                                }
                            }
                            m.links.forEachIndexed { i, url ->
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = tr("验证链接 ${i + 1}", "Verification link ${i + 1}"),
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                                Text(
                                    text = url,
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.primary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.clickable { openUrl(ctx, url) },
                                )
                            }
                        }
                    }
                }
            }
            item {
                Spacer(Modifier.height(12.dp))
                SelectionContainer {
                    BodyText(
                        text = m.bodyText.ifBlank { tr("（无正文）", "(No body)") },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

// ───────────────────────── 文件夹消息页 ─────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FolderPage(folder: Folder, accounts: List<Account>, onBack: () -> Unit, onOpen: (Message) -> Unit) {
    val version by AppGraph.dataVersion.collectAsState()
    val zh = LocalZh.current
    val ctx = LocalContext.current
    val copy = rememberCopyText()
    val messages = remember(folder.id, version) { AppGraph.db.folderMessages(folder.id, 200) }
    val acc = accounts.firstOrNull { it.id == folder.accountId }
    LaunchedEffect(folder.id) {
        // 点开文件夹时拉取最新邮件（若无已缓存则同步）
        AppGraph.sync.syncFolder(folder.id)
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        SubPageHeader(FolderRole.displayName(folder.role, folder.displayName, zh), onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = pageListPadding(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (messages.isEmpty()) {
                item { EmptyHint(tr("该文件夹暂无邮件，正在同步…", "No messages yet, syncing…")) }
            }
            items(messages, key = { it.id }) { m ->
                MessageCard(
                    m = m,
                    account = acc,
                    onClick = { onOpen(m) },
                    onCopyCode = { code -> copy(code, tr("已复制验证码", "Code copied")) },
                    onOpenLink = { url -> openUrl(ctx, url) },
                )
            }
        }
    }
}

// ───────────────────────── 写信 ─────────────────────────

@Composable
private fun ComposePage(target: ComposeTarget, deck: EgPopupDeckState, onClose: () -> Unit) {
    var to by remember(target) { mutableStateOf(target.to) }
    var cc by remember(target) { mutableStateOf(target.cc) }
    var subject by remember(target) { mutableStateOf(target.subject) }
    var body by remember(target) { mutableStateOf(target.body) }
    var sending by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val account = remember(target.accountId) { AppGraph.db.account(target.accountId) }

    fun send() {
        if (sending) return
        if (to.isBlank()) {
            result = tr("请填写收件人", "Recipient is required")
            return
        }
        sending = true
        result = tr("正在发送…", "Sending…")
        scope.launch {
            val acc = account
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    if (acc == null) error("账号不存在")
                    MailClient.sendPlain(
                        account = acc,
                        password = AppGraph.decryptPassword(acc),
                        to = to.trim(),
                        cc = cc.trim(),
                        subject = subject.trim().ifBlank { "(无主题)" },
                        body = body,
                        inReplyTo = target.inReplyTo,
                        references = target.references,
                    )
                }
            }
            sending = false
            outcome.fold(
                onSuccess = {
                    AppGraph.log(
                        EglcLevel.Info, "smtp", "mail sent",
                        JSONObject().put("accountId", target.accountId).toString(),
                    )
                    result = tr("发送成功", "Sent")
                    deck.push(
                        title = tr("邮件已发送", "Message sent"),
                        subtitle = subject.trim().ifBlank { "(无主题)" },
                        rows = listOf(EgCardRow(title = tr("收件人", "To"), subtitle = to.trim())),
                        cancelText = tr("留在此页", "Stay"),
                        confirmText = tr("完成", "Done"),
                        onCancel = {},
                        onConfirm = onClose,
                    )
                },
                onFailure = { t ->
                    AppGraph.log(
                        EglcLevel.Warn, "smtp", "mail send failed",
                        JSONObject().put("accountId", target.accountId).put("error", t.message ?: t.javaClass.simpleName).toString(),
                    )
                    result = tr("发送失败：", "Send failed: ") + (t.message ?: t.javaClass.simpleName)
                },
            )
        }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        SubPageHeader(tr("写邮件", "Compose"), onBack = onClose) {
            ActionIcon(
                MiuixIcons.Symbol.Send.toImageVector(),
                tr("发送", "Send"),
                onClick = { send() },
                tint = if (sending) MiuixTheme.colorScheme.disabledOnSurface else MiuixTheme.colorScheme.primary,
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = tr("发件账号", "From") + "：" + (account?.let { "${it.name} <${it.email}>" } ?: "?"),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            EgTextField(to, { to = it }, label = tr("收件人", "To"), placeholder = "name@example.com")
            EgTextField(cc, { cc = it }, label = tr("抄送（可选）", "Cc (optional)"), placeholder = "name@example.com")
            EgTextField(subject, { subject = it }, label = tr("主题", "Subject"))
            EgTextField(body, { body = it }, label = tr("正文", "Body"), singleLine = false, minLines = 10)
            if (result.isNotBlank()) {
                Text(
                    text = result,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            Spacer(Modifier.height(24.dp))
            Spacer(Modifier.height(navBottomPadding()))
        }
    }
}

// ───────────────────────── 时间格式 ─────────────────────────

fun formatMessageTime(ms: Long): String {
    if (ms <= 0) return ""
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = ms }
    val sameDay = now.get(Calendar.YEAR) == then.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)
    val sameYear = now.get(Calendar.YEAR) == then.get(Calendar.YEAR)
    val fmt = when {
        sameDay -> "HH:mm"
        sameYear -> "MM-dd"
        else -> "yyyy-MM-dd"
    }
    return SimpleDateFormat(fmt, Locale.getDefault()).format(Date(ms))
}

fun formatFullTime(ms: Long): String {
    if (ms <= 0) return ""
    return SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(ms))
}
