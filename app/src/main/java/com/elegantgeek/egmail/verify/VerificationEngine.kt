package com.elegantgeek.egmail.verify

import java.net.URI

/** 识别结果：验证码（可空）+ 验证链接（最多 3 条，主候选在前）。 */
data class VerificationResult(
    val code: String? = null,
    val links: List<String> = emptyList(),
) {
    val hasAnything: Boolean get() = code != null || links.isNotEmpty()
}

/**
 * 本地规则识别引擎（无 AI、无网络）：
 * - 验证码：关键词 ±40 字符窗口内得分最高的 4~8 位数字或含数字的大写字母数字，过滤年份/日期/金额/订单号；
 * - 验证链接：URL 命中验证类关键词且不含退订/跟踪/像素/CDN，去重后最多取 [MAX_LINKS] 条。
 * 纯 Kotlin，可单测。
 */
object VerificationEngine {
    const val MAX_LINKS = 3
    private const val WINDOW = 40

    private const val BASE_CODE_KEYWORDS =
        "验证码|校验码|动态码|确认码|安全码|verification\\s*code|verify\\s*code|confirmation\\s*code|security\\s*code|passcode|one[-\\s]?time\\s*(?:code|password|pin)|OTP|login\\s*code"

    private val NUM_CANDIDATE = Regex("""(?<![0-9A-Za-z])\d{4,8}(?![0-9A-Za-z])""")
    private val ALNUM_CANDIDATE = Regex("""(?<![0-9A-Za-z])(?=[A-Z0-9]*\d)(?=[A-Z0-9]*[A-Z])[A-Z0-9]{4,8}(?![0-9A-Za-z])""")
    private val URL_IN_TEXT = Regex("""https?://[^\s<>"'）)】\]，。；、]+""", RegexOption.IGNORE_CASE)
    private val HREF = Regex("""<a\b[^>]*?href\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val LINK_KEYWORDS = Regex("""verify|verification|confirm|confirmation|activate|activation|validate|magic|login|signin|sign-in|sign_in|reset|register|unlock|token|auth""", RegexOption.IGNORE_CASE)
    private val LINK_EXCLUDE = Regex("""unsubscribe|tracking|pixel|cdn""", RegexOption.IGNORE_CASE)
    private val ASSET_EXT = Regex("""\.(png|jpe?g|gif|webp|css|js|ico|svg)(\?|$)""", RegexOption.IGNORE_CASE)
    private val ANCHOR_HINT = Regex("""验证|激活|确认|verify|confirm|activate""", RegexOption.IGNORE_CASE)

    private val YEAR = Regex("""^(19|20)\d{2}$""")
    private val DATE_FOLLOW = Regex("""^\s*(?:年|[.\-/]\d{1,2}(?:[.\-/]|日|号|$))""")
    private val DATE_PRECEDE = Regex("""[年月]$""")
    private val AMOUNT_FOLLOW = Regex("""^\s*(元|块|美元|USD|RMB|CNY)""", RegexOption.IGNORE_CASE)
    private val AMOUNT_PRECEDE = Regex("""[¥￥$]$""")
    private val ORDER_PRECEDE = Regex("""(订单|单号|运单|快递|order|tracking|invoice|no\.?)[\s:#：]*${'$'}""", RegexOption.IGNORE_CASE)
    private val ORDER_FOLLOW = Regex("""^\s*(号|订单|单号|order)""", RegexOption.IGNORE_CASE)

    private fun codeRegex(extraKeywords: String): Regex {
        val extras = extraKeywords.split(',', '，', '、', ';', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { Regex.escape(it) }
        val pattern = if (extras.isEmpty()) BASE_CODE_KEYWORDS else BASE_CODE_KEYWORDS + "|" + extras.joinToString("|")
        return Regex(pattern, RegexOption.IGNORE_CASE)
    }

    fun analyze(
        subject: String,
        bodyText: String,
        bodyHtml: String = "",
        extraKeywords: String = "",
    ): VerificationResult {
        val text = buildString {
            if (subject.isNotBlank()) {
                append(subject)
                append('\n')
            }
            append(bodyText)
            if (bodyText.isBlank() && bodyHtml.isNotBlank()) {
                append('\n')
                append(htmlToText(bodyHtml))
            }
        }.take(20000)
        val code = extractCode(text, extraKeywords)
        val links = extractLinks(text, bodyHtml)
        return VerificationResult(code = code, links = links)
    }

    // ───────────── 验证码 ─────────────

    fun extractCode(text: String, extraKeywords: String = ""): String? {
        if (text.isBlank()) return null
        val keywordRegex = codeRegex(extraKeywords)
        val keywordMatches = keywordRegex.findAll(text).toList()
        if (keywordMatches.isEmpty()) return null

        data class Scored(val value: String, val score: Int, val pos: Int)
        val scored = ArrayList<Scored>()

        fun consider(value: String, start: Int, end: Int) {
            if (!passesFilters(value, text, start, end)) return
            var best: Int? = null
            for (km in keywordMatches) {
                val dist = when {
                    start >= km.range.last + 1 -> start - (km.range.last + 1)
                    end <= km.range.first -> km.range.first - end
                    else -> 0
                }
                if (dist > WINDOW) continue
                var s = 100 - dist * 2
                if (start >= km.range.last + 1) {
                    val gap = text.substring(km.range.last + 1, start)
                    if (gap.length <= 12) s += 30
                    if (gap.isBlank() || gap.any { it == ':' || it == '：' || it == '=' } || gap.contains("为") || gap.contains("is", ignoreCase = true)) s += 15
                } else if (end <= km.range.first) {
                    s -= 10
                }
                if (s > (best ?: Int.MIN_VALUE)) best = s
            }
            if (best != null) scored += Scored(value, best, start)
        }

        for (m in NUM_CANDIDATE.findAll(text)) consider(m.value, m.range.first, m.range.last + 1)
        for (m in ALNUM_CANDIDATE.findAll(text)) consider(m.value, m.range.first, m.range.last + 1)

        if (scored.isEmpty()) return null
        // 分数高者胜；同分取距离关键词更近（位置靠前）
        return scored.sortedWith(compareByDescending<Scored> { it.score }.thenBy { it.pos }).first().value
    }

    private fun passesFilters(value: String, text: String, start: Int, end: Int): Boolean {
        // 年份
        if (YEAR.matches(value)) return false
        val before = text.substring(maxOf(0, start - 6), start)
        val after = text.substring(end, minOf(text.length, end + 6))
        // 日期
        if (DATE_FOLLOW.containsMatchIn(after)) return false
        if (DATE_PRECEDE.containsMatchIn(before)) return false
        // 金额
        if (AMOUNT_FOLLOW.containsMatchIn(after)) return false
        if (AMOUNT_PRECEDE.containsMatchIn(before)) return false
        // 订单 / 运单号
        if (ORDER_PRECEDE.containsMatchIn(before)) return false
        if (ORDER_FOLLOW.containsMatchIn(after)) return false
        return true
    }

    // ───────────── 验证链接 ─────────────

    fun extractLinks(text: String, bodyHtml: String = ""): List<String> {
        data class Candidate(val url: String, val anchorHint: Boolean)

        val candidates = ArrayList<Candidate>()
        // 1) HTML <a href> + 锚文本
        for (m in Regex("""<a\b([^>]*?)href\s*=\s*["']([^"']+)["']([^>]*)>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).findAll(bodyHtml)) {
            val url = decodeEntities(m.groupValues[2].trim())
            val anchor = htmlToText(m.groupValues[4])
            candidates += Candidate(url, ANCHOR_HINT.containsMatchIn(anchor))
        }
        // 2) 纯正文 URL
        for (m in URL_IN_TEXT.findAll(text)) candidates += Candidate(cleanUrl(m.value), false)
        // 3) HTML 中裸露 URL
        for (m in URL_IN_TEXT.findAll(bodyHtml)) candidates += Candidate(cleanUrl(decodeEntities(m.value)), false)

        val byUrl = LinkedHashMap<String, Candidate>()
        for (c in candidates) {
            val url = cleanUrl(c.url)
            if (!isCandidateLink(url)) continue
            val old = byUrl[url]
            if (old == null) byUrl[url] = c.copy(url = url) else if (c.anchorHint && !old.anchorHint) byUrl[url] = old.copy(anchorHint = true)
        }
        return byUrl.values
            .sortedWith(compareByDescending<Candidate> { it.anchorHint }.thenByDescending { keywordHits(it.url) }.thenBy { it.url.length })
            .take(MAX_LINKS)
            .map { it.url }
    }

    private fun keywordHits(url: String): Int =
        LINK_KEYWORDS.findAll(url).count()

    private fun cleanUrl(raw: String): String =
        raw.trim().trimEnd('.', ',', ';', ':', '!', '?', '"', '\'', '）', ')', '】', ']', '>', '。', '，', '；')

    fun isCandidateLink(url: String): Boolean {
        val u = url.trim()
        if (!u.startsWith("http://", true) && !u.startsWith("https://", true)) return false
        if (u.length > 2048) return false
        if (LINK_EXCLUDE.containsMatchIn(u)) return false
        if (ASSET_EXT.containsMatchIn(u)) return false
        if (!LINK_KEYWORDS.containsMatchIn(u)) return false
        // 必须是合法 URI 且有 host
        val host = runCatching { URI(u).host }.getOrNull()
        if (host.isNullOrBlank()) return false
        return true
    }

    // ───────────── HTML 文本工具 ─────────────

    private val SCRIPT_STYLE = Regex("""<(script|style)\b[^>]*>.*?</\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val TAG = Regex("""<[^>]+>""")

    fun htmlToText(html: String): String {
        if (html.isBlank()) return ""
        var s = SCRIPT_STYLE.replace(html, " ")
        s = s.replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
        s = s.replace(Regex("""</(p|div|tr|li|h[1-6])>""", RegexOption.IGNORE_CASE), "\n")
        s = TAG.replace(s, " ")
        s = decodeEntities(s)
        return s.replace(Regex("""[ \t\u00A0]+"""), " ").replace(Regex("""\n\s*\n+"""), "\n").trim()
    }

    fun decodeEntities(s: String): String = s
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
}
