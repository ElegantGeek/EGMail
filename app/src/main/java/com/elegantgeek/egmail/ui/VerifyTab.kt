package com.elegantgeek.egmail.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.elegantgeek.egmail.core.AppGraph
import com.elegantgeek.egmail.data.Message
import com.elegantgeek.egui.ext.EgPopupDeckState
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 验证码中心：本地规则识别出的验证码与验证链接汇总（最新在前）。 */
@Composable
fun VerifyTab(@Suppress("UNUSED_PARAMETER") deck: EgPopupDeckState) {
    val version by AppGraph.dataVersion.collectAsState()
    val list = remember(version) { AppGraph.db.verificationMessages(limit = 100) }
    val ctx = LocalContext.current
    val copy = rememberCopyText()

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        PageHeader(tr("验证码", "Codes"))
        Text(
            text = tr("本地规则识别，不联网、不内置 AI；识别结果来自已同步的邮件。", "Detected on-device by local rules (no AI, no network) from synced mail."),
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
        )
        if (list.isEmpty()) {
            EmptyHint(tr("还没有识别到验证码或验证链接\n同步邮件后会自动出现", "No verification code or link detected yet.\nSync mail to see them here."))
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = pageListPadding(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(list, key = { it.id }) { m -> VerificationCard(m, onCopy = { copy(it, tr("已复制验证码", "Code copied")) }, onOpen = { openUrl(ctx, it) }) }
            }
        }
    }
}

@Composable
private fun VerificationCard(m: Message, onCopy: (String) -> Unit, onOpen: (String) -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(14.dp)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = m.fromName.ifBlank { m.fromAddr },
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = formatMessageTime(m.dateMillis),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = m.subject,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (m.verificationCode.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = m.verificationCode,
                        style = MiuixTheme.textStyles.title1,
                        color = MiuixTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    Chip(
                        text = tr("一键复制", "Copy"),
                        background = MiuixTheme.colorScheme.primary,
                        contentColor = MiuixTheme.colorScheme.onPrimary,
                        onClick = { onCopy(m.verificationCode) },
                    )
                }
            }
            m.links.forEachIndexed { i, url ->
                Spacer(Modifier.height(6.dp))
                Text(
                    text = url,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable { onOpen(url) },
                )
            }
        }
    }
}
