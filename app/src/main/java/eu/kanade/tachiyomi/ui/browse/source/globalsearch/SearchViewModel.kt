package eu.kanade.tachiyomi.ui.browse.source.globalsearch

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.produceState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.util.isSameGenre
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mihon.domain.manga.model.toDomainManga
import tachiyomi.core.common.preference.toggle
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.model.legacyLang
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.source.local.isLocal

abstract class SearchViewModel(
    initialState: State = State(),
    sourcePreferences: SourcePreferences,
    private val sourceManager: SourceManager,
    private val extensionManager: ExtensionManager,
    private val networkToLocalManga: NetworkToLocalManga,
    private val getManga: GetManga,
    private val preferences: SourcePreferences,
) : ViewModel() {

    val state: StateFlow<State>
        field = MutableStateFlow<State>(initialState)

    // Subclasses can't touch the backing field (Kotlin forbids a visibility modifier on one),
    // so state writes from them go through here.
    protected fun updateState(function: (State) -> State) {
        state.update(function)
    }

    private val coroutineDispatcher = Dispatchers.IO.limitedParallelism(5)
    private var searchJob: Job? = null

    private val enabledLanguages = sourcePreferences.enabledLanguages.get()
    private val disabledSources = sourcePreferences.disabledSources.get()
    protected val pinnedSources = sourcePreferences.pinnedSources.get()

    private var lastQuery: String? = null
    private var lastSourceFilter: SourceFilter? = null

    protected var extensionFilter: String? = null

    open val sortComparator = { map: Map<Source, SearchItemResult> ->
        compareBy<Source>(
            { (map[it] as? SearchItemResult.Success)?.isEmpty ?: true },
            { "${it.id}" !in pinnedSources },
            { "${it.name.lowercase()} (${it.legacyLang})" },
        )
    }

    init {
        viewModelScope.launch {
            preferences.globalSearchFilterState.changes().collectLatest { onlyShowHasResults ->
                state.update { it.copy(onlyShowHasResults = onlyShowHasResults) }
            }
        }
    }

    @Composable
    fun getManga(initialManga: Manga): androidx.compose.runtime.State<Manga> {
        return produceState(initialValue = initialManga) {
            getManga.subscribe(initialManga.url, initialManga.source)
                .filterNotNull()
                .collectLatest { manga ->
                    value = manga
                }
        }
    }

    open suspend fun getEnabledSources(): List<Source> {
        return sourceManager.getAll()
            .filter { (it.legacyLang in enabledLanguages || it.isLocal()) && "${it.id}" !in disabledSources }
            .sortedWith(
                compareBy(
                    { "${it.id}" !in pinnedSources },
                    { "${it.name.lowercase()} (${it.legacyLang})" },
                ),
            )
    }

    private suspend fun getSelectedSources(): List<Source> {
        val enabledSources = getEnabledSources()

        val filter = extensionFilter
        if (filter.isNullOrEmpty()) {
            return enabledSources
        }

        return extensionManager.getLoadedExtensions()
            .filter { it.pkgName == filter }
            .flatMap { it.sources }
            .filter { it in enabledSources }
    }

    fun updateSearchQuery(query: String?) {
        state.update { it.copy(searchQuery = query) }
    }

    fun setSourceFilter(filter: SourceFilter) {
        state.update { it.copy(sourceFilter = filter) }
        search()
    }

    fun toggleFilterResults() {
        preferences.globalSearchFilterState.toggle()
    }

    fun search() {
        val query = state.value.searchQuery
        val sourceFilter = state.value.sourceFilter

        if (query.isNullOrBlank()) return

        val sameQuery = this.lastQuery == query
        if (sameQuery && this.lastSourceFilter == sourceFilter) return

        this.lastQuery = query
        this.lastSourceFilter = sourceFilter

        searchJob?.cancel()

        searchJob = viewModelScope.launch(Dispatchers.IO) {
            val sources = getSelectedSources()

            // Reuse previous results if possible
            if (sameQuery) {
                val existingResults = state.value.items
                updateItems(
                    sources
                        .associateWith { existingResults[it] ?: SearchItemResult.Loading },
                )
            } else {
                updateItems(
                    sources
                        .associateWith { SearchItemResult.Loading },
                )
            }

            sources.map { source ->
                async {
                    if (state.value.items[source] !is SearchItemResult.Loading) {
                        return@async
                    }

                    try {
                        // Builds the request for one page, or null if this source can't answer
                        var fetch: (suspend (Int) -> MangasPage)? = null
                        var maxPages = 1
                        when {
                            query.startsWith(GENRE_PREFIX) -> {
                                // Search by the source's own genre filter, not by title
                                val filters = source.getFilterList()
                                if (filters.selectGenre(query.removePrefix(GENRE_PREFIX).trim())) {
                                    fetch = { source.getSearchManga(it, "", filters) }
                                    maxPages = Int.MAX_VALUE
                                }
                            }
                            query.startsWith(PERSON_PREFIX) -> {
                                val name = query.removePrefix(PERSON_PREFIX).trim()
                                val filters = source.getFilterList()
                                val field = filters.filterIsInstance<Filter.Text>()
                                    .firstOrNull { filter -> AUTHOR_FIELD.containsMatchIn(filter.name) }
                                if (field != null) {
                                    field.state = name
                                    fetch = { source.getSearchManga(it, "", filters) }
                                    maxPages = Int.MAX_VALUE
                                } else {
                                    fetch = { source.getSearchManga(it, name, filters) }
                                }
                            }
                            query.startsWith(SOURCE_PREFIX) -> {
                                fetch = { source.getPopularManga(it) }
                                // Other sources only need enough to spot the same titles
                                val chosen = source.name == query.removePrefix(SOURCE_PREFIX)
                                maxPages = if (chosen) Int.MAX_VALUE else 5
                            }
                            else -> fetch = { source.getSearchManga(it, query, source.getFilterList()) }
                        }

                        val request = fetch
                        val page = request?.let { withContext(coroutineDispatcher) { it(1) } }

                        val titles = page?.mangas.orEmpty()
                            .map { it.toDomainManga(source.id) }
                            .distinctBy { it.url }
                            .let { networkToLocalManga(it) }

                        if (isActive) {
                            updateItem(source, SearchItemResult.Success(titles))
                        }

                        // Grid results keep filling in, page after page
                        if (request != null && page != null) {
                            loadNextPages(source, titles, page.hasNextPage, maxPages, request)
                        }
                    } catch (e: Exception) {
                        if (isActive) {
                            updateItem(source, SearchItemResult.Error(e))
                        }
                    }
                }
            }
                .awaitAll()
        }
    }

    private suspend fun loadNextPages(
        source: Source,
        firstTitles: List<Manga>,
        hasNextPage: Boolean,
        maxPages: Int,
        fetch: suspend (Int) -> MangasPage,
    ) {
        var titles = firstTitles
        var hasNext = hasNextPage
        var number = 1
        while (hasNext && number < maxPages) {
            number++
            // Short pause so sites don't block us for asking too fast
            delay(500)
            // A failing page keeps the results already shown
            val next = try {
                withContext(coroutineDispatcher) { fetch(number) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return
            }
            val more = networkToLocalManga(next.mangas.map { it.toDomainManga(source.id) })
            val combined = (titles + more).distinctBy { it.url }
            // Some sources repeat the last page forever
            if (combined.size == titles.size) return
            titles = combined
            hasNext = next.hasNextPage
            updateItem(source, SearchItemResult.Success(titles))
        }
    }

    /** Turns on the filter named [genre]. Returns false if the source has none. */
    private fun FilterList.selectGenre(genre: String): Boolean {
        for (filter in this) {
            if (filter is Filter.Group<*>) {
                for (child in filter.state) {
                    if (child is Filter.CheckBox && isSameGenre(child.name, genre)) {
                        child.state = true
                        return true
                    }
                    if (child is Filter.TriState && isSameGenre(child.name, genre)) {
                        child.state = Filter.TriState.STATE_INCLUDE
                        return true
                    }
                }
            } else if (filter is Filter.Select<*>) {
                val index = filter.values.indexOfFirst { isSameGenre(it.toString(), genre) }
                if (index != -1) {
                    filter.state = index
                    return true
                }
            }
        }
        return false
    }

    private fun updateItems(items: Map<Source, SearchItemResult>) {
        state.update {
            it.copy(
                items = items.sorted(),
            )
        }
    }

    private fun updateItem(source: Source, result: SearchItemResult) {
        state.update { currentState ->
            val key = currentState.items.keys.find { it.id == source.id } ?: return@update currentState
            val newItems = currentState.items + (key to result)
            currentState.copy(
                items = newItems.sorted(),
            )
        }
    }

    private fun Map<Source, SearchItemResult>.sorted(): Map<Source, SearchItemResult> {
        return toList()
            .sortedWith(compareBy(sortComparator(this)) { it.first })
            .toMap()
    }

    fun setMigrateDialog(currentId: Long, target: Manga) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = getManga.await(currentId) ?: return@launch
            state.update { it.copy(dialog = Dialog.Migrate(target, current)) }
        }
    }

    fun clearDialog() {
        state.update { it.copy(dialog = null) }
    }

    @Immutable
    data class State(
        val from: Manga? = null,
        val searchQuery: String? = null,
        val sourceFilter: SourceFilter = SourceFilter.All,
        val onlyShowHasResults: Boolean = false,
        val items: Map<Source, SearchItemResult> = mapOf(),
        val dialog: Dialog? = null,
    ) {
        val progress: Int = items.count { it.value !is SearchItemResult.Loading }
        val total: Int = items.size
        val filteredItems = items.filter { (_, result) -> result.isVisible(onlyShowHasResults) }
    }

    sealed interface Dialog {
        data class Migrate(val target: Manga, val current: Manga) : Dialog
    }
}

const val GENRE_PREFIX = "genre:"
const val PERSON_PREFIX = "person:"
const val SOURCE_PREFIX = "source:"

private val AUTHOR_FIELD = Regex("author|artist|penulis|pengarang|ilustrator", RegexOption.IGNORE_CASE)

enum class SourceFilter {
    All,
    PinnedOnly,
}

sealed interface SearchItemResult {
    data object Loading : SearchItemResult

    data class Error(
        val throwable: Throwable,
    ) : SearchItemResult

    data class Success(
        val result: List<Manga>,
    ) : SearchItemResult {
        val isEmpty: Boolean
            get() = result.isEmpty()
    }

    fun isVisible(onlyShowHasResults: Boolean): Boolean {
        return !onlyShowHasResults || (this is Success && !this.isEmpty)
    }
}
