package eu.kanade.tachiyomi.ui.browse.source

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.presentation.components.AdaptiveSheet
import eu.kanade.presentation.components.SearchToolbar
import eu.kanade.presentation.library.components.MangaComfortableGridItem
import eu.kanade.presentation.library.components.MangaCompactGridItem
import eu.kanade.presentation.library.components.MangaListItem
import eu.kanade.tachiyomi.source.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.MangaRoute
import mihon.domain.manga.model.toDomainManga
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.FilterList
import mihon.icons.materialsymbols.rounded.MoreVert
import tachiyomi.domain.library.model.LibraryDisplayMode
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaCover
import tachiyomi.domain.source.model.legacyLang
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.Badge
import tachiyomi.presentation.core.components.material.PullRefresh
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.source.local.isLocal

data class CombinedEntry(val source: Source, val manga: Manga)

/** One title, with every source that has it. */
data class CombinedTitle(val key: String, val entries: List<CombinedEntry>)

data class CombinedState(
    val query: String? = null,
    val titles: List<CombinedTitle> = emptyList(),
    val chosenSources: Map<String, Long> = emptyMap(),
    val loading: Boolean = false,
    val failed: List<String> = emptyList(),
    val hiddenSources: Set<Long> = emptySet(),
    val libraryOnly: Boolean = false,
    val sortByTitle: Boolean = false,
)

private val NOT_ALPHANUMERIC = Regex("[^\\p{L}\\p{N}]")

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class CombinedViewModel(
    private val sourcePreferences: SourcePreferences,
    private val sourceManager: SourceManager,
    private val networkToLocalManga: NetworkToLocalManga,
    libraryPreferences: LibraryPreferences,
) : ViewModel() {

    val state: StateFlow<CombinedState>
        field = MutableStateFlow(CombinedState())

    // Same grid settings as the library
    val displayMode = libraryPreferences.displayMode
    val portraitColumns = libraryPreferences.portraitColumns
    val landscapeColumns = libraryPreferences.landscapeColumns

    private var job: Job? = null
    private var page = 1

    // Position in its source's list is the first key, so sources are interleaved
    private val results = mutableMapOf<Pair<Int, Int>, CombinedEntry>()

    init {
        load(reset = true)
    }

    fun setQuery(query: String?) {
        val wasSearching = !state.value.query.isNullOrBlank()
        state.update { it.copy(query = query) }
        if (query == null && wasSearching) load(reset = true)
    }

    fun search() = load(reset = true)

    fun toggleSource(id: Long) {
        state.update {
            it.copy(hiddenSources = if (id in it.hiddenSources) it.hiddenSources - id else it.hiddenSources + id)
        }
    }

    fun toggleLibraryOnly() = state.update { it.copy(libraryOnly = !it.libraryOnly) }

    fun setSortByTitle(value: Boolean) = state.update { it.copy(sortByTitle = value) }

    fun loadMore() {
        if (!state.value.loading) load(reset = false)
    }

    fun chooseSource(key: String, sourceId: Long) {
        state.update { it.copy(chosenSources = it.chosenSources + (key to sourceId)) }
    }

    /** Pinned sources, or every enabled source if nothing is pinned. */
    private suspend fun sources(): List<Source> {
        val languages = sourcePreferences.enabledLanguages.get()
        val disabled = sourcePreferences.disabledSources.get()
        val pinned = sourcePreferences.pinnedSources.get()
        val enabled = sourceManager.getAll()
            .filter { !it.isLocal() && it.legacyLang in languages && "${it.id}" !in disabled }
        return enabled.filter { "${it.id}" in pinned }
            .ifEmpty { enabled }
            .sortedBy { it.name.lowercase() }
    }

    private fun load(reset: Boolean) {
        job?.cancel()
        if (reset) {
            page = 1
            results.clear()
            state.update { it.copy(titles = emptyList()) }
        } else {
            page++
        }
        val requestedPage = page
        val query = state.value.query.orEmpty()
        state.update { it.copy(loading = true, failed = emptyList()) }

        job = viewModelScope.launch {
            val limit = Semaphore(3)
            sources().mapIndexed { sourceIndex, source ->
                launch(Dispatchers.IO) {
                    limit.withPermit {
                        try {
                            val response = when {
                                query.isNotBlank() ->
                                    source.getSearchManga(requestedPage, query, source.getFilterList())
                                source.supportsLatest -> source.getLatestUpdates(requestedPage)
                                else -> source.getPopularManga(requestedPage)
                            }
                            val manga = networkToLocalManga(
                                response.mangas.map { it.toDomainManga(source.id) }.distinctBy { it.url },
                            )
                            launch(Dispatchers.Main) { add(source, sourceIndex, requestedPage, manga) }
                        } catch (e: Exception) {
                            if (e is kotlinx.coroutines.CancellationException) throw e
                            state.update { it.copy(failed = it.failed + source.name) }
                        }
                    }
                }
            }.joinAll()
            state.update { it.copy(loading = false) }
        }
    }

    private fun add(source: Source, sourceIndex: Int, requestedPage: Int, manga: List<Manga>) {
        manga.forEachIndexed { index, item ->
            results[(requestedPage * 10_000 + index) to sourceIndex] = CombinedEntry(source, item)
        }
        val titles = results.entries
            .sortedWith(compareBy({ it.key.first }, { it.key.second }))
            .map { it.value }
            .groupBy { entry ->
                entry.manga.title.lowercase().replace(NOT_ALPHANUMERIC, "").ifEmpty { entry.manga.url }
            }
            .map { (key, entries) -> CombinedTitle(key, entries.distinctBy { it.source.id }) }
        state.update { it.copy(titles = titles) }
    }
}

@Composable
fun CombinedScreen() {
    val navigator = LocalNavigator.current
    val viewModel = metroViewModel<CombinedViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    var sheetKey by remember { mutableStateOf<String?>(null) }

    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val columnsPreference = if (isLandscape) viewModel.landscapeColumns else viewModel.portraitColumns
    val columns by columnsPreference.changes().collectAsStateWithLifecycle(columnsPreference.get())
    val displayMode by viewModel.displayMode.changes().collectAsStateWithLifecycle(viewModel.displayMode.get())
    val isList = displayMode == LibraryDisplayMode.List

    fun chosen(title: CombinedTitle) =
        title.entries.firstOrNull { it.source.id == state.chosenSources[title.key] } ?: title.entries.first()

    var showSettings by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }

    val visibleTitles = state.titles
        .mapNotNull { title ->
            val entries = title.entries.filter { it.source.id !in state.hiddenSources }
            if (entries.isEmpty()) null else title.copy(entries = entries)
        }
        .filter { title -> !state.libraryOnly || title.entries.any { it.manga.favorite } }
        .let { list -> if (state.sortByTitle) list.sortedBy { chosen(it).manga.title.lowercase() } else list }
    val isFiltered = state.libraryOnly || state.hiddenSources.isNotEmpty()

    Scaffold(
        topBar = { scrollBehavior ->
            SearchToolbar(
                searchQuery = state.query,
                onChangeSearchQuery = viewModel::setQuery,
                titleContent = { Text(text = stringResource(MR.strings.label_home)) },
                onSearch = { viewModel.search() },
                actions = {
                    IconButton(onClick = { showSettings = true }) {
                        Icon(
                            imageVector = MaterialSymbols.Rounded.FilterList,
                            contentDescription = stringResource(MR.strings.action_filter),
                            tint = if (isFiltered) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                        )
                    }
                    Box {
                        IconButton(onClick = { showMenu = true }) {
                            Icon(
                                imageVector = MaterialSymbols.Rounded.MoreVert,
                                contentDescription = stringResource(MR.strings.action_menu_overflow_description),
                            )
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(text = stringResource(MR.strings.action_webview_refresh)) },
                                onClick = {
                                    showMenu = false
                                    viewModel.search()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(text = stringResource(MR.strings.action_open_random_manga)) },
                                onClick = {
                                    showMenu = false
                                    visibleTitles.randomOrNull()?.let {
                                        navigator.push(MangaRoute(chosen(it).manga.id, true))
                                    }
                                },
                            )
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { contentPadding ->
        // Pull down from the top to reload, like the library
        PullRefresh(
            refreshing = state.loading && state.titles.isEmpty(),
            enabled = true,
            onRefresh = { viewModel.search() },
            indicatorPadding = PaddingValues(top = contentPadding.calculateTopPadding()),
        ) {
            LazyVerticalGrid(
                columns = when {
                    isList -> GridCells.Fixed(1)
                    columns == 0 -> GridCells.Adaptive(128.dp)
                    else -> GridCells.Fixed(columns)
                },
                contentPadding = PaddingValues(
                    start = 8.dp,
                    end = 8.dp,
                    top = contentPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 8.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(visibleTitles, key = { it.key }) { title ->
                    val manga = chosen(title).manga
                    val coverData = MangaCover(
                        mangaId = manga.id,
                        sourceId = manga.source,
                        isMangaFavorite = manga.favorite,
                        url = manga.thumbnailUrl,
                        lastModified = manga.coverLastModified,
                    )
                    val badge: @Composable RowScope.() -> Unit = {
                        Badge(
                            text = if (title.entries.size > 1) {
                                "${title.entries.size} ▾"
                            } else {
                                title.entries.first().source.name
                            },
                            modifier = Modifier.clickable { sheetKey = title.key },
                        )
                    }
                    val onClick: () -> Unit = { navigator.push(MangaRoute(manga.id, true)) }
                    val onLongClick: () -> Unit = { sheetKey = title.key }

                    when (displayMode) {
                        LibraryDisplayMode.List -> MangaListItem(
                            coverData = coverData,
                            title = manga.title,
                            badge = badge,
                            onClick = onClick,
                            onLongClick = onLongClick,
                        )
                        LibraryDisplayMode.CompactGrid, LibraryDisplayMode.CoverOnlyGrid -> MangaCompactGridItem(
                            coverData = coverData,
                            title = manga.title.takeIf { displayMode == LibraryDisplayMode.CompactGrid },
                            coverBadgeEnd = badge,
                            onClick = onClick,
                            onLongClick = onLongClick,
                        )
                        LibraryDisplayMode.ComfortableGrid -> MangaComfortableGridItem(
                            coverData = coverData,
                            title = manga.title,
                            coverBadgeEnd = badge,
                            onClick = onClick,
                            onLongClick = onLongClick,
                        )
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (state.failed.isNotEmpty()) {
                            Text(
                                text = stringResource(MR.strings.internal_error) + ": " + state.failed.joinToString(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(8.dp),
                            )
                        }
                        if (state.loading) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        } else {
                            TextButton(
                                // Sources may still be loading the first time, so start over if empty
                                onClick = if (state.titles.isEmpty()) viewModel::search else viewModel::loadMore, modifier = Modifier.fillMaxWidth()) {
                                Text(text = stringResource(MR.strings.action_load_more))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSettings) {
        var tab by remember { mutableIntStateOf(0) }
        AdaptiveSheet(onDismissRequest = { showSettings = false }) {
            Column {
                PrimaryTabRow(selectedTabIndex = tab, containerColor = Color.Transparent) {
                    listOf(MR.strings.action_filter, MR.strings.action_sort, MR.strings.action_display)
                        .forEachIndexed { index, label ->
                            Tab(
                                selected = tab == index,
                                onClick = { tab = index },
                                text = { Text(text = stringResource(label)) },
                            )
                        }
                }
                Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
                    when (tab) {
                        0 -> {
                            OptionRow(stringResource(MR.strings.in_library), state.libraryOnly, true) {
                                viewModel.toggleLibraryOnly()
                            }
                            state.titles.flatMap { it.entries }
                                .map { it.source }
                                .distinctBy { it.id }
                                .sortedBy { it.name.lowercase() }
                                .forEach { source ->
                                    OptionRow(source.name, source.id !in state.hiddenSources, true) {
                                        viewModel.toggleSource(source.id)
                                    }
                                }
                        }
                        1 -> {
                            OptionRow(stringResource(MR.strings.latest), !state.sortByTitle, false) {
                                viewModel.setSortByTitle(false)
                            }
                            OptionRow(stringResource(MR.strings.action_sort_alpha), state.sortByTitle, false) {
                                viewModel.setSortByTitle(true)
                            }
                        }
                        else -> listOf(
                            LibraryDisplayMode.CompactGrid to MR.strings.action_display_grid,
                            LibraryDisplayMode.ComfortableGrid to MR.strings.action_display_comfortable_grid,
                            LibraryDisplayMode.CoverOnlyGrid to MR.strings.action_display_cover_only_grid,
                            LibraryDisplayMode.List to MR.strings.action_display_list,
                        ).forEach { (mode, label) ->
                            OptionRow(stringResource(label), displayMode == mode, false) {
                                viewModel.displayMode.set(mode)
                            }
                        }
                    }
                }
            }
        }
    }

    // Switch source from the list, without opening the title
    val sheetTitle = visibleTitles.firstOrNull { it.key == sheetKey } ?: return
    val selected = chosen(sheetTitle)
    AdaptiveSheet(onDismissRequest = { sheetKey = null }) {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            sheetTitle.entries.forEach { entry ->
                ListItem(
                    // Follow the sheet color instead of painting a darker block
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text(text = entry.source.name) },
                    supportingContent = { Text(text = entry.manga.title) },
                    leadingContent = {
                        RadioButton(selected = entry.source.id == selected.source.id, onClick = null)
                    },
                    trailingContent = {
                        TextButton(
                            onClick = {
                                viewModel.chooseSource(sheetTitle.key, entry.source.id)
                                sheetKey = null
                                navigator.push(MangaRoute(entry.manga.id, true))
                            },
                        ) {
                            Text(text = stringResource(MR.strings.action_open))
                        }
                    },
                    modifier = Modifier.clickable {
                        viewModel.chooseSource(sheetTitle.key, entry.source.id)
                        sheetKey = null
                    },
                )
            }
        }
    }
}

@Composable
private fun OptionRow(label: String, selected: Boolean, checkbox: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        if (checkbox) {
            Checkbox(checked = selected, onCheckedChange = null)
        } else {
            RadioButton(selected = selected, onClick = null)
        }
        Text(text = label)
    }
}
