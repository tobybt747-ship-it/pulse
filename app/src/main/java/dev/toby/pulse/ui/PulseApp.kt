package dev.toby.pulse.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import dev.toby.pulse.PulseViewModel
import dev.toby.pulse.data.Site
import dev.toby.pulse.data.SiteState
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PulseApp(viewModel: PulseViewModel) {
    val sites by viewModel.sites.collectAsStateWithLifecycle()
    val checking by viewModel.checking.collectAsStateWithLifecycle()
    val summaryExpanded by viewModel.summaryExpanded.collectAsStateWithLifecycle()

    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("all") }
    var showImport by rememberSaveable { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis()
        }
    }

    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            viewModel.checkStale(10 * 60_000L)
            while (isActive) {
                delay(5 * 60_000L)
                viewModel.checkStale(5 * 60_000L)
                now = System.currentTimeMillis()
            }
        }
    }

    val filtered = remember(sites, query, filter) {
        val needle = query.trim().lowercase()
        sites.filter { site ->
            val matchesFilter = when (filter) {
                "up" -> site.result?.state == SiteState.UP
                "warn" -> site.result?.state == SiteState.WARN
                "down" -> site.result?.state == SiteState.DOWN
                else -> true
            }
            val matchesQuery = needle.isEmpty() ||
                site.host.contains(needle) ||
                site.result?.title?.lowercase()?.contains(needle) == true
            matchesFilter && matchesQuery
        }
    }

    val counts = remember(sites) {
        mapOf(
            "all" to sites.size,
            "up" to sites.count { it.result?.state == SiteState.UP },
            "warn" to sites.count { it.result?.state == SiteState.WARN },
            "down" to sites.count { it.result?.state == SiteState.DOWN },
        )
    }

    fun openSite(site: Site) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(site.url))
        runCatching { context.startActivity(intent) }.onFailure {
            scope.launch { snackbar.showSnackbar("No browser found for ${site.host}.") }
        }
    }

    fun removeSite(site: Site) {
        viewModel.remove(site)
        scope.launch {
            val result = snackbar.showSnackbar(
                message = "Removed ${site.host}.",
                actionLabel = "Undo",
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) viewModel.restore(site)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PulseMark()
                        Spacer(Modifier.width(11.dp))
                        Column {
                            Text("Pulse", style = MaterialTheme.typography.titleLarge)
                            Text(
                                text = "a little heartbeat for your bookmarks",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = { viewModel.checkAll() },
                        enabled = checking.isEmpty() && sites.isNotEmpty(),
                    ) {
                        if (checking.isNotEmpty()) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = "Check all sites")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showImport = true },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Add sites") },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (sites.isEmpty()) {
                EmptyState(onAdd = { showImport = true })
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp),
                ) {
                    SummaryHeader(
                        sites = sites,
                        expanded = summaryExpanded,
                        onToggle = { viewModel.setSummaryExpanded(!summaryExpanded) },
                    )
                    SearchField(query = query, onQueryChange = { query = it })
                    Spacer(Modifier.height(12.dp))
                    FilterRow(
                        filter = filter,
                        counts = counts,
                        onFilterChange = { filter = it },
                    )
                    Spacer(Modifier.height(4.dp))
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 292.dp),
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 110.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(filtered, key = { it.id }) { site ->
                            SiteCard(
                                site = site,
                                checking = checking.contains(site.id),
                                now = now,
                                onOpen = { openSite(site) },
                                onCheck = { viewModel.check(listOf(site.id)) },
                                onRemove = { removeSite(site) },
                            )
                        }
                        if (filtered.isEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(22.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                ) {
                                    Column(
                                        modifier = Modifier.padding(28.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Text(
                                            text = "No sites match that.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        TextButton(
                                            onClick = {
                                                query = ""
                                                filter = "all"
                                            },
                                        ) {
                                            Text("Clear filters")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showImport) {
        ImportDialog(
            onDismiss = { showImport = false },
            onAdd = { viewModel.add(it) },
        )
    }
}

@Composable
private fun SummaryHeader(
    sites: List<Site>,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val total = sites.size
    val up = sites.count { it.result?.state == SiteState.UP }
    val warn = sites.count { it.result?.state == SiteState.WARN }
    val down = sites.count { it.result?.state == SiteState.DOWN }
    val unchecked = sites.count { it.result == null }
    val checked = up + warn + down

    val title = when {
        total == 0 || unchecked == total ->
            "$total ${if (total == 1) "site" else "sites"}, ready when you are."
        up == total -> "Everything is humming."
        else -> "$up of $total look good."
    }
    val subtitle = when {
        unchecked == total -> "Tap refresh to give them a check."
        warn == 0 && down == 0 -> "A clean sweep — nothing is asking for attention."
        else -> buildString {
            if (warn > 0) append("$warn need${if (warn == 1) "s" else ""} a human")
            if (warn > 0 && down > 0) append(" · ")
            if (down > 0) append("$down ${if (down == 1) "is" else "are"} down")
            append(". The rest are just fine.")
        }
    }

    val chevron by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "summaryChevron",
    )

    Surface(
        onClick = onToggle,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 14.dp),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .animateContentSize()
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    modifier = Modifier.weight(1f),
                    style = if (expanded) {
                        MaterialTheme.typography.headlineSmall
                    } else {
                        MaterialTheme.typography.titleMedium
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (checked > 0) {
                    Spacer(Modifier.width(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        StatDot(up, SiteState.UP)
                        StatDot(warn, SiteState.WARN)
                        StatDot(down, SiteState.DOWN)
                    }
                }
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse summary" else "Expand summary",
                    modifier = Modifier
                        .size(22.dp)
                        .rotate(chevron),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(Modifier.padding(top = 10.dp)) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (checked > 0) {
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (up > 0) StatPill(up, "Working", SiteState.UP)
                            if (warn > 0) StatPill(warn, "Needs a human", SiteState.WARN)
                            if (down > 0) StatPill(down, "Down", SiteState.DOWN)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatDot(count: Int, state: SiteState) {
    val (_, dot) = statusColors(state)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dot),
        )
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun StatPill(count: Int, label: String, state: SiteState) {
    val (container, content) = statusColors(state)
    Surface(shape = RoundedCornerShape(50), color = container) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(content),
            )
            Text(
                text = "$count $label",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = content,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier.fillMaxWidth(),
        placeholder = {
            Text(
                text = "Search your sites",
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        },
        singleLine = true,
        shape = RoundedCornerShape(28.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedBorderColor = Color.Transparent,
            unfocusedBorderColor = Color.Transparent,
            disabledBorderColor = Color.Transparent,
        ),
    )
}

@Composable
private fun FilterRow(
    filter: String,
    counts: Map<String, Int>,
    onFilterChange: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = filter == "all",
                onClick = { onFilterChange("all") },
                label = { Text("All ${counts["all"] ?: 0}") },
            )
            StatusFilterChip("up", "Working", counts["up"] ?: 0, filter, onFilterChange)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusFilterChip("warn", "Needs a human", counts["warn"] ?: 0, filter, onFilterChange)
            StatusFilterChip("down", "Down", counts["down"] ?: 0, filter, onFilterChange)
        }
    }
}

@Composable
private fun StatusFilterChip(
    key: String,
    label: String,
    count: Int,
    filter: String,
    onFilterChange: (String) -> Unit,
) {
    val state = when (key) {
        "up" -> SiteState.UP
        "warn" -> SiteState.WARN
        else -> SiteState.DOWN
    }
    val (_, dotColor) = statusColors(state)
    FilterChip(
        selected = filter == key,
        onClick = { onFilterChange(key) },
        label = { Text("$label $count") },
        leadingIcon = {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
        },
    )
}
