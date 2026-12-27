package com.example.engine

import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Structured, human-readable diagnostic shown in an AlertDialog whenever the app
 * cannot complete an action (scraping, extracting text, storage scan, import, AI call, etc.).
 */
data class AppErrorReport(
    val title: String,
    val reason: String,
    val suggestion: String = "",
    val details: String = "",
)

object AppErrorDiagnostics {

    private const val MAX_LOG_LINES = 80
    private val ringLog = ArrayDeque<String>(MAX_LOG_LINES)
    private val secretPatterns = listOf(
        Regex("""(sk-[A-Za-z0-9_\-]{12,})"""),
        Regex("""(AIza[0-9A-Za-z_\-]{20,})"""),
        Regex("""(gsk_[A-Za-z0-9_\-]{16,})"""),
        Regex("""(Bearer\s+)[A-Za-z0-9._\-]+""", RegexOption.IGNORE_CASE),
        Regex("""(password|api[_-]?key|token)\s*[:=]\s*\S+""", RegexOption.IGNORE_CASE),
    )

    fun scrubSecrets(raw: String): String {
        var out = raw
        secretPatterns.forEach { rx ->
            out = out.replace(rx, "[REDACTED]")
        }
        return out
    }

    @Synchronized
    fun log(tag: String, message: String) {
        val ts = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())
        if (ringLog.size >= MAX_LOG_LINES) ringLog.removeFirst()
        ringLog.addLast("$ts [$tag] ${scrubSecrets(message).take(220)}")
    }

    @Synchronized
    fun formatLogSnapshot(): String = ringLog.joinToString("\n")

    /**
     * Turns raw HTTP/network/HTML extraction exceptions or empty results into a crystal-clear
     * explanation telling the user *why* extraction failed and what to do next.
     */
    fun diagnoseWebExtraction(
        url: String,
        error: Throwable? = null,
        httpCode: Int? = null,
        rawHtml: String = "",
    ): AppErrorReport {
        val host = runCatching { java.net.URI(url).host }.getOrNull().orEmpty().ifBlank { url }
        val msg = error?.localizedMessage.orEmpty()
        val lowerMsg = msg.lowercase()
        val lowerHtml = rawHtml.lowercase()

        return when {
            error is UnknownHostException || lowerMsg.contains("unable to resolve host") -> AppErrorReport(
                title = "Cannot Reach Website",
                reason = "The app could not connect to $host because there is no internet connection or the domain name could not be resolved.",
                suggestion = "Check your Wi-Fi / mobile data connection, verify the URL spelling, or check if the site requires a VPN.",
                details = msg
            )
            error is SocketTimeoutException || lowerMsg.contains("timeout") -> AppErrorReport(
                title = "Website Timed Out",
                reason = "$host took too long to respond and the connection timed out.",
                suggestion = "Try again in a moment, increase scraping delay in Speed & Background, or open the page in the Browser tab first.",
                details = msg
            )
            error is SSLException || lowerMsg.contains("ssl") || lowerMsg.contains("certificate") -> AppErrorReport(
                title = "Secure Connection (SSL) Error",
                reason = "The site's security certificate could not be verified safely.",
                suggestion = "Make sure the URL is correct and your device date/time is accurate. Try opening $host in the Browser tab.",
                details = msg
            )
            httpCode == 403 || lowerMsg.contains("403") || lowerHtml.contains("cf-browser-verification") || lowerHtml.contains("just a moment...") || lowerHtml.contains("cloudflare") -> AppErrorReport(
                title = "Blocked by Bot Protection / Cloudflare",
                reason = "$host rejected the direct request (HTTP 403 / Cloudflare verification challenge).",
                suggestion = "Open the novel in Lumina's Browser tab first, wait for the page challenge to pass (or log in), and then tap \"Build EPUB\" from the browser so cookies are shared.",
                details = "Host: $host · HTTP ${httpCode ?: 403}"
            )
            httpCode == 401 || lowerMsg.contains("401") || lowerHtml.contains("sign in to continue") || lowerHtml.contains("please log in") || lowerHtml.contains("buy this chapter") || lowerHtml.contains("locked chapter") -> AppErrorReport(
                title = "Login or Paywall Required",
                reason = "$host requires signing in or unlocking this chapter before its text can be read.",
                suggestion = "Sign in to your account inside Lumina's Browser tab first, then scrape from the browser so your logged-in session is reused.",
                details = "Host: $host · HTTP ${httpCode ?: "auth/paywall"}"
            )
            httpCode == 404 || lowerMsg.contains("404") -> AppErrorReport(
                title = "Page Not Found (404)",
                reason = "The link on $host does not exist or has been removed/moved.",
                suggestion = "Verify the URL in the Browser tab and start from the novel's Table of Contents page.",
                details = "URL: $url"
            )
            httpCode == 429 || lowerMsg.contains("429") -> AppErrorReport(
                title = "Rate Limited by Website",
                reason = "$host temporarily blocked requests because chapters were requested too quickly (HTTP 429).",
                suggestion = "Open Speed & Background, turn off No Delay, increase Min/Max delay (e.g. 1200–3000 ms), and try again.",
                details = "Host: $host · HTTP 429"
            )
            httpCode != null && httpCode >= 500 -> AppErrorReport(
                title = "Website Server Error (HTTP $httpCode)",
                reason = "$host is currently experiencing server issues and failed to send the page.",
                suggestion = "Wait a few minutes or add a backup mirror URL if available.",
                details = "URL: $url · HTTP $httpCode"
            )
            rawHtml.isNotBlank() && (lowerHtml.contains("__next_data__") || lowerHtml.contains("id=\"root\"") || lowerHtml.contains("id=\"app\"")) && rawHtml.length < 15000 -> AppErrorReport(
                title = "JavaScript-Only Page Detected",
                reason = "$host loads chapter text dynamically with JavaScript, so the raw HTML download did not contain the story text yet.",
                suggestion = "Open the page in Lumina's Browser tab so JavaScript renders the full text, then tap the \"Reader\" pill or \"Build EPUB\".",
                details = "Host: $host · HTML bytes: ${rawHtml.length}"
            )
            rawHtml.isNotBlank() -> AppErrorReport(
                title = "Could Not Extract Chapter Text",
                reason = "The page downloaded from $host, but no readable story content matched the site's chapter selectors (the site layout may have changed, or the page is only an index/ad page).",
                suggestion = "Open the page in the Browser tab, use Menu → Picker to tap the story text and save a custom selector profile, or make sure you selected a chapter/TOC page.",
                details = "Host: $host · HTML bytes: ${rawHtml.length}"
            )
            else -> AppErrorReport(
                title = "Could Not Extract Text from Website",
                reason = msg.ifBlank { "An unexpected error prevented Lumina from downloading or reading $host." },
                suggestion = "Try opening $host directly in the Browser tab to see if it loads normally.",
                details = "URL: $url\n$msg".trim()
            )
        }
    }
}
