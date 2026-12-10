package dev.toby.pulse

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.toby.pulse.data.Site
import dev.toby.pulse.data.SiteChecker
import dev.toby.pulse.data.SiteStore
import dev.toby.pulse.data.UrlTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

class PulseViewModel(application: Application) : AndroidViewModel(application) {

    private val store = SiteStore(application)

    private val _sites = MutableStateFlow(store.load())
    val sites = _sites.asStateFlow()

    private val _checking = MutableStateFlow<Set<String>>(emptySet())
    val checking = _checking.asStateFlow()

    private val _summaryExpanded = MutableStateFlow(store.summaryExpanded())
    val summaryExpanded = _summaryExpanded.asStateFlow()

    fun setSummaryExpanded(expanded: Boolean) {
        _summaryExpanded.value = expanded
        store.setSummaryExpanded(expanded)
    }

    fun add(text: String): Int {
        val known = _sites.value.map { it.url.lowercase() }.toMutableSet()
        val fresh = UrlTools.parseList(text)
            .filter { known.add(it.lowercase()) }
            .map(UrlTools::newSite)
        if (fresh.isNotEmpty()) {
            _sites.update { it + fresh }
            persist()
            check(fresh.map { it.id })
        }
        return fresh.size
    }

    fun remove(site: Site) {
        _sites.update { list -> list.filterNot { it.id == site.id } }
        _checking.update { it - site.id }
        persist()
    }

    fun restore(site: Site) {
        if (_sites.value.any { it.id == site.id }) return
        _sites.update { it + site }
        persist()
        check(listOf(site.id))
    }

    fun checkAll() = check(_sites.value.map { it.id })

    fun checkStale(maxAgeMs: Long) {
        val now = System.currentTimeMillis()
        check(
            _sites.value
                .filter { site ->
                    val result = site.result
                    result == null || now - result.checkedAt > maxAgeMs
                }
                .map { it.id },
        )
    }

    fun check(ids: List<String>) {
        if (ids.isEmpty()) return
        val targets = _sites.value.filter { it.id in ids && it.id !in _checking.value }
        if (targets.isEmpty()) return

        _checking.update { current -> current + targets.map { it.id } }
        viewModelScope.launch {
            val gate = Semaphore(6)
            targets.forEach { site ->
                launch(Dispatchers.IO) {
                    gate.withPermit {
                        val result = SiteChecker.check(site.url)
                        _sites.update { list ->
                            list.map { if (it.id == site.id) it.copy(result = result) else it }
                        }
                        _checking.update { it - site.id }
                        persist()
                    }
                }
            }
        }
    }

    private fun persist() = store.save(_sites.value)
}
