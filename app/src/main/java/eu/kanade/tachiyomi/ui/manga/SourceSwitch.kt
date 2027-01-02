package eu.kanade.tachiyomi.ui.manga

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import eu.kanade.presentation.components.AppBar
import eu.kanade.tachiyomi.source.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.MangaRoute
import mihon.domain.manga.model.toDomainManga
import mihon.domain.source.interactor.UpdateMangaFromRemote
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.SwapCalls
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.interactor.UpdateChapter
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.model.legacyLang
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.source.local.isLocal

private val NOT_ALPHANUMERIC = Regex("[^\\p{L}\\p{N}]")

private fun String.titleKey() = lowercase().replace(NOT_ALPHANUMERIC, "")

data class SourceMatch(val source: Source, val manga: Manga)

/** Looks for the same title in the other enabled sources. */
@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class SourceSwitchViewModel(
    private val sourcePreferences: SourcePreferences,
    private val sourceManager: SourceManager,
    private val networkToLocalManga: NetworkToLocalManga,
    private val updateMangaFromRemote: UpdateMangaFromRemote,
    private val getChaptersByMangaId: GetChaptersByMangaId,
    private val updateChapter: UpdateChapter,
) : ViewModel() {

    val matches: StateFlow<List<SourceMatch>>
        field = MutableStateFlow(emptyList<SourceMatch>())

    private var searchedId: Long? = null

    val switching: StateFlow<Boolean>
        field = MutableStateFlow(false)

    /** Marks the chapters already read in [current] as read in the other source, then calls [onDone]. */
    fun switchTo(current: Manga, match: SourceMatch, onDone: () -> Unit) {
        if (switching.value) return
        switching.update { true }
        viewModelScope.launch {
            try {
                // The old chapters are local, so this works even when the old source is down
                val readNumbers = getChaptersByMangaId.await(current.id)
                    .filter { it.read && it.chapterNumber >= 0 }
                    .mapTo(HashSet()) { it.chapterNumber }
                updateMangaFromRemote(
                    source = match.source,
                    manga = match.manga,
                    updateDetails = true,
                    updateChapters = true,
                    manualFetch = false,
                ).getOrThrow()
                val updates = getChaptersByMangaId.await(match.manga.id)
                    .filter { !it.read && it.chapterNumber in readNumbers }
                    .map { ChapterUpdate(it.id) { read = true } }
                updateChapter.awaitAll(updates)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                // Still open the other source, its page reports the error
            }
            switching.update { false }
            onDone()
        }
    }

    fun find(manga: Manga) {
        if (searchedId == manga.id) return
        searchedId = manga.id
        matches.update { emptyList() }

        viewModelScope.launch {
            val languages = sourcePreferences.enabledLanguages.get()
            val disabled = sourcePreferences.disabledSources.get()
            val key = manga.title.titleKey()
            if (key.isEmpty()) return@launch

            sourceManager.getAll()
                .filter {
                    it.id != manga.source && !it.isLocal() && it.legacyLang in languages && "${it.id}" !in disabled
                }
                .forEach { source ->
                    launch(Dispatchers.IO) {
                        try {
                            val found = source.getSearchManga(1, manga.title, source.getFilterList())
                                .mangas
                                .map { it.toDomainManga(source.id) }
                                .firstOrNull { it.title.titleKey() == key }
                                ?: return@launch
                            val local = networkToLocalManga(listOf(found)).first()
                            if (searchedId == manga.id) {
                                matches.update { it + SourceMatch(source, local) }
                            }
                        } catch (e: Exception) {
                            if (e is kotlinx.coroutines.CancellationException) throw e
                            // A source that fails is just left out of the list
                        }
                    }
                }
        }
    }
}

/**
 * Toolbar action to switch sources, or null while no other source has this title.
 */
@Composable
fun rememberSourceSwitchAction(manga: Manga, currentSource: Source): AppBar.Action? {
    val navigator = LocalNavigator.current
    val viewModel = metroViewModel<SourceSwitchViewModel>(key = "source_switch_${manga.id}")
    val matches by viewModel.matches.collectAsStateWithLifecycle()
    val switching by viewModel.switching.collectAsStateWithLifecycle()
    var showSheet by remember { mutableStateOf(false) }

    LaunchedEffect(manga.id) { viewModel.find(manga) }

    if (matches.isEmpty()) return null

    if (showSheet) {
        AdaptiveSheet(onDismissRequest = { showSheet = false }) {
            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                if (switching) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                ListItem(
                    // Follow the sheet color instead of painting a darker block
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text(text = currentSource.name) },
                    supportingContent = { Text(text = manga.title) },
                    leadingContent = { RadioButton(selected = true, onClick = null) },
                )
                matches.sortedBy { it.source.name.lowercase() }.forEach { match ->
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        headlineContent = { Text(text = match.source.name) },
                        supportingContent = { Text(text = match.manga.title) },
                        leadingContent = { RadioButton(selected = false, onClick = null) },
                        modifier = Modifier.clickable {
                            viewModel.switchTo(manga, match) {
                                showSheet = false
                                navigator.replace(MangaRoute(match.manga.id, true))
                            }
                        },
                    )
                }
            }
        }
    }

    return AppBar.Action(
        title = stringResource(MR.strings.label_sources),
        icon = MaterialSymbols.Rounded.SwapCalls,
        onClick = { showSheet = true },
    )
}
