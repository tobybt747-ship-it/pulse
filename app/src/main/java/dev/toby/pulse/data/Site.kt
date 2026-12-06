package dev.toby.pulse.data

import java.net.URI
import java.util.UUID

enum class SiteState { UP, WARN, DOWN }

data class CheckResult(
    val state: SiteState,
    val reason: String,
    val code: Int?,
    val ms: Long,
    val title: String,
    val checkedAt: Long,
)

data class Site(
    val id: String,
    val url: String,
    val addedAt: Long,
    val result: CheckResult? = null,
) {
    val host: String
        get() = runCatching {
            URI(url).host?.lowercase()?.removePrefix("www.") ?: url
        }.getOrDefault(url)

    val monogram: String
        get() = host.substringAfter('.', host).take(1).ifBlank { host.take(1) }.uppercase()
}

object UrlTools {
    private val hasScheme = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://")

    /** Turns a pasted line into a tidy http(s) URL, or null if it is not one. */
    fun normalize(raw: String): String? {
        var value = raw.trim()
        if (value.isEmpty() || value.startsWith("#")) return null
        if (!hasScheme.containsMatchIn(value)) value = "https://$value"
        if (value.any { it.isWhitespace() }) return null
        val uri = runCatching { URI(value) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.lowercase()?.trim('.') ?: return null
        if (host.isEmpty()) return null
        if (host != "localhost" && !host.contains('.')) return null
        return runCatching {
            val path = uri.rawPath?.takeIf { it.isNotEmpty() } ?: "/"
            URI(scheme, uri.rawAuthority, path, uri.rawQuery, null).toString()
        }.getOrNull()
    }

    fun parseList(text: String): List<String> {
        val seen = HashSet<String>()
        return text.lineSequence()
            .mapNotNull { normalize(it) }
            .filter { seen.add(it.lowercase()) }
            .toList()
    }

    fun newSite(url: String) = Site(
        id = UUID.randomUUID().toString().replace("-", "").take(10),
        url = url,
        addedAt = System.currentTimeMillis(),
    )
}
