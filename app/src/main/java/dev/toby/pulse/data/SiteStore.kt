package dev.toby.pulse.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Sites live in SharedPreferences as one JSON blob — tiny, atomic, no database needed. */
class SiteStore(context: Context) {

    private val prefs = context.getSharedPreferences("pulse", Context.MODE_PRIVATE)

    fun load(): List<Site> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val id = item.optString("id").ifBlank { null } ?: continue
                    val url = item.optString("url").ifBlank { null } ?: continue
                    add(
                        Site(
                            id = id,
                            url = url,
                            addedAt = item.optLong("addedAt", System.currentTimeMillis()),
                            result = item.optJSONObject("result")?.let(::readResult),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun save(sites: List<Site>) {
        val array = JSONArray()
        sites.forEach { site ->
            val item = JSONObject()
                .put("id", site.id)
                .put("url", site.url)
                .put("addedAt", site.addedAt)
            site.result?.let { result ->
                item.put(
                    "result",
                    JSONObject()
                        .put("state", result.state.name)
                        .put("reason", result.reason)
                        .put("code", result.code ?: JSONObject.NULL)
                        .put("ms", result.ms)
                        .put("title", result.title)
                        .put("checkedAt", result.checkedAt),
                )
            }
            array.put(item)
        }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    fun summaryExpanded(): Boolean = prefs.getBoolean(KEY_SUMMARY_EXPANDED, true)

    fun setSummaryExpanded(expanded: Boolean) {
        prefs.edit().putBoolean(KEY_SUMMARY_EXPANDED, expanded).apply()
    }

    private fun readResult(json: JSONObject): CheckResult = CheckResult(
        state = runCatching { SiteState.valueOf(json.optString("state")) }.getOrDefault(SiteState.DOWN),
        reason = json.optString("reason", "Unreachable"),
        code = if (json.isNull("code")) null else json.optInt("code"),
        ms = json.optLong("ms"),
        title = json.optString("title"),
        checkedAt = json.optLong("checkedAt"),
    )

    private companion object {
        const val KEY = "sites_json"
        const val KEY_SUMMARY_EXPANDED = "summary_expanded"
    }
}
