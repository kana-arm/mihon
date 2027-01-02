package eu.kanade.tachiyomi.ui.manga

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ListItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.SwapCalls
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.model.legacyLang
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.source.local.isLocal

private val NOT_ALPHANUMERIC = Regex("[^\\p{L}\\p{N}]")

private fun String.titleKey() = lowercase().replace(NOT_ALPHANUMERIC, "")

data class SourceMatch(val source: Source, val mangaId: Long, val title: String)

/** Looks for the same title in the other enabled sources. */
@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class SourceSwitchViewModel(
    private val sourcePreferences: SourcePreferences,
    private val sourceManager: SourceManager,
    private val networkToLocalManga: NetworkToLocalManga,
) : ViewModel() {

    val matches: StateFlow<List<SourceMatch>>
        field = MutableStateFlow(emptyList<SourceMatch>())

    private var searchedId: Long? = null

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
                                matches.update { it + SourceMatch(source, local.id, local.title) }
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
    var showSheet by remember { mutableStateOf(false) }

    LaunchedEffect(manga.id) { viewModel.find(manga) }

    if (matches.isEmpty()) return null

    if (showSheet) {
        AdaptiveSheet(onDismissRequest = { showSheet = false }) {
            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                ListItem(
                    headlineContent = { Text(text = currentSource.name) },
                    supportingContent = { Text(text = manga.title) },
                    leadingContent = { RadioButton(selected = true, onClick = null) },
                )
                matches.sortedBy { it.source.name.lowercase() }.forEach { match ->
                    ListItem(
                        headlineContent = { Text(text = match.source.name) },
                        supportingContent = { Text(text = match.title) },
                        leadingContent = { RadioButton(selected = false, onClick = null) },
                        modifier = Modifier.clickable {
                            showSheet = false
                            navigator.replace(MangaRoute(match.mangaId, true))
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
