package dev.toby.pulse.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/** Checks one URL the way a browser would, then decides if it is up, gated, or down. */
object SiteChecker {

    private const val TIMEOUT_MS = 12_000
    private const val MAX_BODY = 300_000

    private const val UA =
        "Mozilla/5.0 (Linux; Android 15; Pixel 8 Pro) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/133.0.0.0 Mobile Safari/537.36"

    private val botWalls: Map<String, List<String>> = mapOf(
        "Cloudflare check" to listOf(
            "just a moment",
            "cf-browser-verification",
            "challenge-platform",
            "cf_chl_opt",
            "attention required! | cloudflare",
            "checking your browser before accessing",
            "enable javascript and cookies to continue",
            "ddos protection by cloudflare",
            "_cf_chl",
        ),
        "CAPTCHA wall" to listOf(
            "captcha-delivery",
            "px-captcha",
            "g-recaptcha",
            "h-captcha",
            "are you a robot",
            "please verify you are a human",
            "verify you are human",
            "complete the security check",
        ),
        "Bot protection" to listOf(
            "incapsula incident",
            "_incapsula_resource",
            "request unsuccessful. incapsula",
            "datadome",
            "perimeterx",
            "sucuri website firewall",
            "access to this page has been denied",
            "unusual traffic from your computer network",
            "bot detection",
        ),
    )

    private val titleRegex = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val ogTitleRegex = Regex(
        "<meta[^>]+property=[\"']og:title[\"'][^>]+content=[\"']([^\"']+)",
        RegexOption.IGNORE_CASE,
    )

    suspend fun check(url: String): CheckResult = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = true
                requestMethod = "GET"
                setRequestProperty("User-Agent", UA)
                setRequestProperty(
                    "Accept",
                    "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8",
                )
                setRequestProperty("Accept-Language", "en-GB,en;q=0.9")
                setRequestProperty("Accept-Encoding", "identity")
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("Upgrade-Insecure-Requests", "1")
            }

            val code = connection.responseCode
            val charset = connection.contentType
                ?.substringAfter("charset=", "")
                ?.substringBefore(';')
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: "utf-8"
            val stream: InputStream? = if (code >= 400) connection.errorStream else connection.inputStream
            val body = readLimited(stream, charset)
            val (state, reason) = classify(code, body)

            CheckResult(
                state = state,
                reason = reason,
                code = code,
                ms = System.currentTimeMillis() - started,
                title = extractTitle(body),
                checkedAt = System.currentTimeMillis(),
            )
        } catch (exc: Exception) {
            CheckResult(
                state = SiteState.DOWN,
                reason = describe(exc),
                code = null,
                ms = System.currentTimeMillis() - started,
                title = "",
                checkedAt = System.currentTimeMillis(),
            )
        } finally {
            connection?.disconnect()
        }
    }

    private fun readLimited(stream: InputStream?, charset: String): String {
        if (stream == null) return ""
        return stream.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0
            while (total < MAX_BODY) {
                val read = input.read(buffer)
                if (read <= 0) break
                val take = minOf(read, MAX_BODY - total)
                out.write(buffer, 0, take)
                total += take
            }
            val bytes = out.toByteArray()
            runCatching { bytes.toString(charsetOf(charset)) }.getOrDefault(bytes.toString(Charsets.UTF_8))
        }
    }

    private fun charsetOf(name: String) = runCatching { java.nio.charset.Charset.forName(name) }
        .getOrDefault(Charsets.UTF_8)

    private fun classify(code: Int, body: String): Pair<SiteState, String> {
        val wall = botWall(body)
        if (wall != null && (code == 200 || code in 201..203 || code in setOf(401, 403, 429, 503))) {
            return SiteState.WARN to wall
        }
        return when {
            code == 401 -> SiteState.WARN to "Sign-in required"
            code == 403 -> SiteState.WARN to "Blocked (403)"
            code == 429 -> SiteState.WARN to "Rate limited"
            code == 404 || code == 410 -> SiteState.DOWN to "Not found ($code)"
            code >= 500 -> SiteState.DOWN to "Server error ($code)"
            code in 200..399 -> SiteState.UP to "Looks good"
            else -> SiteState.DOWN to "HTTP $code"
        }
    }

    private fun botWall(body: String): String? {
        if (body.isEmpty()) return null
        val low = body.lowercase()
        return botWalls.entries.firstOrNull { (_, markers) -> markers.any { low.contains(it) } }?.key
    }

    fun extractTitle(body: String): String {
        if (body.isEmpty()) return ""
        val match = titleRegex.find(body) ?: ogTitleRegex.find(body) ?: return ""
        val cleaned = match.groupValues[1]
            .replace(Regex("\\s+"), " ")
            .trim()
            .replace("&amp;", "&")
            .replace("&#39;", "'")
            .replace("&quot;", "\"")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
        return cleaned.take(110)
    }

    private fun describe(exc: Exception): String = when (exc) {
        is SocketTimeoutException -> "Timed out"
        is UnknownHostException -> "DNS lookup failed"
        is ConnectException -> "Connection refused"
        is SSLException -> "Certificate problem"
        is IOException -> {
            val message = exc.message.orEmpty()
            when {
                message.contains("timed out", true) -> "Timed out"
                message.contains("certificate", true) -> "Certificate problem"
                message.contains("unable to resolve", true) -> "DNS lookup failed"
                message.isNotEmpty() -> message.take(90)
                else -> "Unreachable"
            }
        }
        else -> (exc.message ?: "Unreachable").take(90)
    }
}
