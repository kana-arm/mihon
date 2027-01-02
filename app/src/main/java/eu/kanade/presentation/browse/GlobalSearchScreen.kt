package eu.kanade.presentation.browse

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.browse.components.GlobalSearchCardRow
import eu.kanade.presentation.browse.components.GlobalSearchErrorResultItem
import eu.kanade.presentation.browse.components.GlobalSearchLoadingResultItem
import eu.kanade.presentation.browse.components.GlobalSearchResultItem
import eu.kanade.presentation.browse.components.GlobalSearchToolbar
import eu.kanade.presentation.components.AdaptiveSheet
import eu.kanade.presentation.library.components.MangaCompactGridItem
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.GENRE_PREFIX
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.PERSON_PREFIX
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.SOURCE_PREFIX
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.SearchItemResult
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.SearchViewModel
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.SourceFilter
import eu.kanade.tachiyomi.util.system.LocaleHelper
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaCover
import tachiyomi.domain.source.model.legacyLang
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.Badge
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen

@Composable
fun GlobalSearchScreen(
    state: SearchViewModel.State,
    navigateUp: () -> Unit,
    onChangeSearchQuery: (String?) -> Unit,
    onSearch: (String) -> Unit,
    onChangeSearchFilter: (SourceFilter) -> Unit,
    onToggleResults: () -> Unit,
    getManga: @Composable (Manga) -> State<Manga>,
    onClickSource: (Source) -> Unit,
    onClickItem: (Manga) -> Unit,
    onLongClickItem: (Manga) -> Unit,
) {
    val query = state.searchQuery.orEmpty()
    // These searches show one merged grid; the marker itself is hidden from the toolbar
    val gridPrefix = listOf(GENRE_PREFIX, PERSON_PREFIX, SOURCE_PREFIX).firstOrNull { query.startsWith(it) }

    Scaffold(
        topBar = { scrollBehavior ->
            GlobalSearchToolbar(
                searchQuery = gridPrefix?.let { query.removePrefix(it) } ?: state.searchQuery,
                progress = state.progress,
                total = state.total,
                navigateUp = navigateUp,
                onChangeSearchQuery = onChangeSearchQuery,
                onSearch = onSearch,
                hideSourceFilter = false,
                sourceFilter = state.sourceFilter,
                onChangeSearchFilter = onChangeSearchFilter,
                onlyShowHasResults = state.onlyShowHasResults,
                onToggleResults = onToggleResults,
                scrollBehavior = scrollBehavior,
            )
        },
    ) { paddingValues ->
        // Genre, author, illustrator and source results are one merged grid, like Home
        if (gridPrefix != null) {
            GenreGridContent(
                items = state.items,
                onlySource = query.removePrefix(SOURCE_PREFIX).takeIf { gridPrefix == SOURCE_PREFIX },
                loading = state.progress < state.total,
                contentPadding = paddingValues,
                getManga = getManga,
                onClickItem = onClickItem,
            )
            return@Scaffold
        }
        GlobalSearchContent(
            items = state.filteredItems,
            contentPadding = paddingValues,
            getManga = getManga,
            onClickSource = onClickSource,
            onClickItem = onClickItem,
            onLongClickItem = onLongClickItem,
        )
    }
}

@Composable
internal fun GlobalSearchContent(
    items: Map<Source, SearchItemResult>,
    contentPadding: PaddingValues,
    getManga: @Composable (Manga) -> State<Manga>,
    onClickSource: (Source) -> Unit,
    onClickItem: (Manga) -> Unit,
    onLongClickItem: (Manga) -> Unit,
    fromSourceId: Long? = null,
) {
    LazyColumn(
        contentPadding = contentPadding,
    ) {
        items.forEach { (source, result) ->
            item(key = source.id) {
                GlobalSearchResultItem(
                    title = fromSourceId?.let {
                        "▶ ${source.name}".takeIf { source.id == fromSourceId }
                    } ?: source.name,
                    subtitle = LocaleHelper.getLocalizedDisplayName(source.legacyLang),
                    onClick = { onClickSource(source) },
                    modifier = Modifier.animateItem(),
                ) {
                    when (result) {
                        SearchItemResult.Loading -> {
                            GlobalSearchLoadingResultItem()
                        }
                        is SearchItemResult.Success -> {
                            GlobalSearchCardRow(
                                titles = result.result,
                                getManga = getManga,
                                onClick = onClickItem,
                                onLongClick = onLongClickItem,
                            )
                        }
                        is SearchItemResult.Error -> {
                            GlobalSearchErrorResultItem(message = result.throwable.message)
                        }
                    }
                }
            }
        }
    }
}

private data class GenreEntry(val source: Source, val manga: Manga)

private data class GenreTitle(val key: String, val entries: List<GenreEntry>)

private val NOT_ALPHANUMERIC = Regex("[^\\p{L}\\p{N}]")

/** Same merging rule as Home: titles that match ignoring case and punctuation. */
private fun mergeTitles(items: Map<Source, SearchItemResult>): List<GenreTitle> {
    return items.entries
        .flatMap { (source, result) ->
            (result as? SearchItemResult.Success)?.result.orEmpty()
                .mapIndexed { index, manga -> index to GenreEntry(source, manga) }
        }
        // Interleave sources by their position in each source's list
        .sortedBy { it.first }
        .map { it.second }
        .groupBy { entry ->
            entry.manga.title.lowercase().replace(NOT_ALPHANUMERIC, "").ifEmpty { entry.manga.url }
        }
        .map { (key, entries) -> GenreTitle(key, entries.distinctBy { it.source.id }) }
}

@Composable
private fun GenreGridContent(
    items: Map<Source, SearchItemResult>,
    onlySource: String?,
    loading: Boolean,
    contentPadding: PaddingValues,
    getManga: @Composable (Manga) -> State<Manga>,
    onClickItem: (Manga) -> Unit,
) {
    val titles = remember(items, onlySource) {
        val merged = mergeTitles(items)
        if (onlySource == null) {
            merged
        } else {
            // Only this source's titles, with it selected first; other sources stay as choices
            merged
                .filter { title -> title.entries.any { it.source.name == onlySource } }
                .map { title ->
                    title.copy(entries = title.entries.sortedByDescending { it.source.name == onlySource })
                }
        }
    }
    var chosenSources by remember { mutableStateOf(emptyMap<String, Long>()) }
    var sheetKey by remember { mutableStateOf<String?>(null) }

    fun chosen(title: GenreTitle) =
        title.entries.firstOrNull { it.source.id == chosenSources[title.key] } ?: title.entries.first()

    if (titles.isEmpty() && !loading) {
        EmptyScreen(MR.strings.no_results_found, modifier = Modifier.padding(contentPadding))
        return
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(72.dp),
        contentPadding = PaddingValues(
            start = 8.dp,
            end = 8.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 8.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(titles, key = { it.key }) { title ->
            val manga by getManga(chosen(title).manga)
            MangaCompactGridItem(
                coverData = MangaCover(
                    mangaId = manga.id,
                    sourceId = manga.source,
                    isMangaFavorite = manga.favorite,
                    url = manga.thumbnailUrl,
                    lastModified = manga.coverLastModified,
                ),
                title = manga.title,
                coverBadgeEnd = {
                    Badge(
                        text = if (title.entries.size > 1) {
                            "${title.entries.size} ▾"
                        } else {
                            title.entries.first().source.name
                        },
                        modifier = Modifier.clickable { sheetKey = title.key },
                    )
                },
                onClick = { onClickItem(manga) },
                onLongClick = { sheetKey = title.key },
            )
        }
    }

    val sheetTitle = titles.firstOrNull { it.key == sheetKey } ?: return
    val selected = chosen(sheetTitle)
    AdaptiveSheet(onDismissRequest = { sheetKey = null }) {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            sheetTitle.entries.forEach { entry ->
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text(text = entry.source.name) },
                    supportingContent = { Text(text = entry.manga.title) },
                    leadingContent = {
                        RadioButton(selected = entry.source.id == selected.source.id, onClick = null)
                    },
                    trailingContent = {
                        TextButton(
                            onClick = {
                                chosenSources = chosenSources + (sheetTitle.key to entry.source.id)
                                sheetKey = null
                                onClickItem(entry.manga)
                            },
                        ) {
                            Text(text = stringResource(MR.strings.action_open))
                        }
                    },
                    modifier = Modifier.clickable {
                        chosenSources = chosenSources + (sheetTitle.key to entry.source.id)
                        sheetKey = null
                    },
                )
            }
        }
    }
}
