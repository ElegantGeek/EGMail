package com.elegantgeek.egmail.verify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VerificationEngineTest {

    @Test
    fun chineseCodeAfterKeyword() {
        val r = VerificationEngine.analyze("【示例】验证码 123456", "您的验证码是 123456，5 分钟内有效，请勿泄露。")
        assertEquals("123456", r.code)
    }

    @Test
    fun chineseCodeWithColon() {
        val r = VerificationEngine.analyze("登录验证", "验证码为：482913，10分钟内有效。")
        assertEquals("482913", r.code)
    }

    @Test
    fun englishVerificationCode() {
        val r = VerificationEngine.analyze("Verify your email", "Your verification code is 839201")
        assertEquals("839201", r.code)
    }

    @Test
    fun otpKeyword() {
        val r = VerificationEngine.analyze("Security", "Your OTP: 4821. It expires in 5 minutes.")
        assertEquals("4821", r.code)
    }

    @Test
    fun yearIsNotCode() {
        val r = VerificationEngine.analyze("Verification", "Your 2026 verification code: 5678")
        assertEquals("5678", r.code)
    }

    @Test
    fun orderNumberIsSkipped() {
        val r = VerificationEngine.analyze("通知", "订单号 88886666，验证码 998877，请尽快使用。")
        assertEquals("998877", r.code)
    }

    @Test
    fun amountIsSkipped() {
        val r = VerificationEngine.analyze("支付", "订单金额 ¥12345，验证码 4321。")
        assertEquals("4321", r.code)
    }

    @Test
    fun alphanumericCode() {
        val r = VerificationEngine.analyze("Verify", "Your verification code is A7K9X2")
        assertEquals("A7K9X2", r.code)
    }

    @Test
    fun noKeywordNoCode() {
        val r = VerificationEngine.analyze("Hello", "This is a normal newsletter with number 123456.")
        assertNull(r.code)
        assertFalse(r.hasAnything)
    }

    @Test
    fun verifyLinkInPlainText() {
        val r = VerificationEngine.analyze(
            "Confirm your account",
            "Please click https://example.com/verify?token=abc123 to confirm. Thank you.",
        )
        assertTrue(r.links.any { it.startsWith("https://example.com/verify?token=abc123") })
    }

    @Test
    fun unsubscribeAndCdnExcluded() {
        val r = VerificationEngine.analyze(
            "Account",
            "Verify: https://example.com/confirm?token=1 Unsubscribe: https://example.com/unsubscribe?token=2 pixel: https://cdn.example.com/verify/p.png",
        )
        val links = r.links
        assertTrue(links.any { it.contains("/confirm") })
        assertFalse(links.any { it.contains("unsubscribe") })
        assertFalse(links.any { it.contains("cdn.") })
    }

    @Test
    fun htmlAnchorExtracted() {
        val html = """<html><body><p>请激活您的账号</p><a href="https://example.com/activate?t=abc&amp;u=1">立即激活</a></body></html>"""
        val text = VerificationEngine.htmlToText(html)
        val r = VerificationEngine.analyze("激活账号", text, html)
        assertTrue(r.links.contains("https://example.com/activate?t=abc&u=1"))
    }

    @Test
    fun atMostThreeLinks() {
        val body = """
            https://example.com/verify/1
            https://example.com/confirm/2
            https://example.com/activate/3
            https://example.com/reset/4
            https://example.com/login/5
        """.trimIndent()
        val r = VerificationEngine.analyze("验证", body)
        assertEquals(3, r.links.size)
    }

    @Test
    fun htmlToTextStripsTags() {
        val text = VerificationEngine.htmlToText("<div>Hello <b>world</b><br/>验证码 778899</div>")
        assertTrue(text.contains("Hello"))
        assertTrue(text.contains("778899"))
        assertFalse(text.contains("<div>"))
    }

    @Test
    fun extraKeywordsExtendDetection() {
        val r = VerificationEngine.analyze("登录", "您的动态口令 5566，请查收。", extraKeywords = "动态口令")
        assertEquals("5566", r.code)
    }

    @Test
    fun isCandidateLinkChecksKeyword() {
        assertTrue(VerificationEngine.isCandidateLink("https://example.com/login?next=/"))
        assertFalse(VerificationEngine.isCandidateLink("https://example.com/news/hello"))
        assertFalse(VerificationEngine.isCandidateLink("ftp://example.com/verify"))
    }
}
