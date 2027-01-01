package com.elegantgeek.egmail.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.elegantgeek.egmail.core.AppGraph
import com.elegantgeek.egui.ext.EgColorMode
import com.elegantgeek.egui.ext.EgLanguage
import com.elegantgeek.egui.ext.EgNavItem
import com.elegantgeek.egui.ext.EgNavigationBar
import com.elegantgeek.egui.ext.EgPopupDeckHost
import com.elegantgeek.egui.ext.EgTabContent
import com.elegantgeek.egui.ext.EgTheme
import com.elegantgeek.egui.ext.EgThemeColor
import com.elegantgeek.egui.ext.LocalEgPopupDeck
import com.elegantgeek.egui.ext.rememberEgPopupDeckState
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.AppSettings
import top.yukonga.miuix.kmp.icon.symbol.Email
import top.yukonga.miuix.kmp.icon.symbol.Key
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.toImageVector

/**
 * EGMail 根组合树（EGUI 0.25.1 宿主装配基线）：
 * EgTheme → LocalEgPopupDeck → 根 Box[
 *   全屏内容层（layerBackdrop 只挂这一层）→ EgTabContent(三 Tab)
 *   EgNavigationBar（overlay 贴底，Modifier.align(BottomCenter)，禁止 Scaffold bottomBar）
 *   EgPopupDeckHost（根 Box 最后，铺满整屏）
 *   BackHandler（牌堆优先）
 * ]
 */
@Composable
fun EgMailRoot(initialTab: Int = 0) {
    val prefs = AppGraph.prefs
    val initialZh = remember { prefs.language == "zh" }
    val deck = rememberEgPopupDeckState()
    var colorModeName by remember { mutableStateOf(prefs.colorMode) }
    var themeColorIndex by remember { mutableIntStateOf(prefs.themeColorIndex) }
    var zh by remember { mutableStateOf(initialZh) }
    Lang.zh = zh
    var tab by remember { mutableIntStateOf(initialTab.coerceIn(0, 2)) }

    val colorMode = when (colorModeName) {
        "light" -> EgColorMode.Light
        "dark" -> EgColorMode.Dark
        else -> EgColorMode.System
    }
    val themeColor = EgThemeColor.entries.getOrElse(themeColorIndex) { EgThemeColor.Green }
    val dark = when (colorMode) {
        EgColorMode.Light -> false
        EgColorMode.Dark -> true
        EgColorMode.System -> isSystemInDarkTheme()
    }
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }

    EgTheme(
        colorMode = colorMode,
        themeColor = themeColor,
        language = if (zh) EgLanguage.Chinese else EgLanguage.English,
    ) {
        CompositionLocalProvider(LocalEgPopupDeck provides deck, LocalZh provides zh) {
            val backdrop = if (isRuntimeShaderSupported()) rememberLayerBackdrop() else null
            val navItems = remember(zh) {
                listOf(
                    EgNavItem(icon = MiuixIcons.Symbol.Email.toImageVector(), label = if (zh) "邮件" else "Mail"),
                    EgNavItem(icon = MiuixIcons.Symbol.Key.toImageVector(), label = if (zh) "验证码" else "Codes"),
                    EgNavItem(icon = MiuixIcons.Symbol.AppSettings.toImageVector(), label = if (zh) "设置" else "Settings"),
                )
            }
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier),
                ) {
                    EgTabContent(selectedIndex = tab) { index ->
                        when (index) {
                            0 -> MailTab(deck)
                            1 -> VerifyTab(deck)
                            else -> SettingsTab(
                                deck = deck,
                                colorModeName = colorModeName,
                                onColorModeChange = { colorModeName = it; prefs.colorMode = it },
                                themeColorIndex = themeColorIndex,
                                onThemeColorChange = { themeColorIndex = it; prefs.themeColorIndex = it },
                                zh = zh,
                                onLanguageChange = { zh = it; prefs.language = if (it) "zh" else "en" },
                            )
                        }
                    }
                }
                EgNavigationBar(
                    items = navItems,
                    selectedIndex = tab,
                    onSelect = { tab = it },
                    modifier = Modifier.align(Alignment.BottomCenter),
                    backdrop = backdrop,
                )
                EgPopupDeckHost(state = deck)
                BackHandler(enabled = deck.canHandleBack) { deck.handleBack() }
            }
        }
    }
}
