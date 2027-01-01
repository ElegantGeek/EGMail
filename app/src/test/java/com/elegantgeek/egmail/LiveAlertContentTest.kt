package com.elegantgeek.egmail

import com.elegantgeek.egmail.live.LiveAlertContentBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LiveAlertContentTest {
    @Test fun codeOnlyUsesShortCodeAndCopyTimeout() {
        val c = LiveAlertContentBuilder.build("QQ邮箱", "登录验证码", "482913", emptyList(), zh = true)!!
        assertEquals("验证码 482913", c.title)
        assertEquals("482913", c.shortText)
        assertEquals("482913", c.code)
        assertNull(c.link)
        assertEquals(LiveAlertContentBuilder.TIMEOUT_CODE_MS, c.timeoutMs)
    }

    @Test fun linkOnlyUsesShortOpenLabel() {
        val c = LiveAlertContentBuilder.build("Nia", "Verify your membership", null, listOf("https://nia.example.com/verify?token=abc"), zh = true)!!
        assertEquals("验证链接", c.title)
        assertEquals("打开链接", c.shortText)
        assertEquals("https://nia.example.com/verify?token=abc", c.link)
        assertNull(c.code)
        assertEquals(LiveAlertContentBuilder.TIMEOUT_LINK_MS, c.timeoutMs)
    }

    @Test fun bothKeepsCodeAndLinkWithLinkTimeout() {
        val c = LiveAlertContentBuilder.build("QQ邮箱", "Confirm login", "123456", listOf("https://example.com/confirm?t=1"), zh = true)!!
        assertEquals("123456", c.code)
        assertEquals("https://example.com/confirm?t=1", c.link)
        assertEquals(LiveAlertContentBuilder.TIMEOUT_LINK_MS, c.timeoutMs)
    }

    @Test fun noVerificationReturnsNull() {
        assertNull(LiveAlertContentBuilder.build("QQ邮箱", "Weekly newsletter", null, emptyList(), zh = true))
        assertNull(LiveAlertContentBuilder.build("QQ邮箱", "", "  ", listOf("ftp://bad"), zh = true))
    }

    @Test fun longCodeFallsBackToLabelInsteadOfTruncating() {
        val c = LiveAlertContentBuilder.build("QQ邮箱", "code", "12345678", emptyList(), zh = true)!!
        assertEquals("验证码", c.shortText)
        assertEquals("12345678", c.code)
        assertNotNull(c.title)
    }

    @Test fun englishStrings() {
        val c = LiveAlertContentBuilder.build("Gmail", "Login", "654321", emptyList(), zh = false)!!
        assertEquals("Code 654321", c.title)
        assert(c.text.contains("Tap to copy code"))
        val l = LiveAlertContentBuilder.build("Gmail", "Magic link", null, listOf("https://example.com/login?token=x"), zh = false)!!
        assertEquals("Verification link", l.title)
        assertEquals("Open link", l.shortText)
    }
}
