package eu.kanade.tachiyomi.ui.home

import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.unit.sp
import android.content.res.Configuration
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.width
import eu.kanade.presentation.library.LibrarySettingsDialog
import eu.kanade.tachiyomi.ui.library.LibrarySettingsViewModel
import dev.zacsweers.metrox.viewmodel.metroViewModel
import mihon.app.di.appGraph
import mihon.icons.materialsymbols.rounded.FilterList
import tachiyomi.core.common.preference.TriState
import tachiyomi.domain.library.model.LibraryDisplayMode
import tachiyomi.domain.library.model.LibrarySort
import tachiyomi.presentation.core.util.collectAsState
import kotlin.random.Random
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import coil3.compose.AsyncImage
import java.io.File
import java.util.zip.ZipFile
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import eu.kanade.presentation.components.SearchToolbar
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Add
import mihon.icons.materialsymbols.rounded.Book
import mihon.icons.materialsymbols.rounded.CollectionsBookmark
import org.json.JSONArray
import org.json.JSONObject

data class Novel(val uri: String, val title: String, val type: String)

object NovelStore {
    fun prefs(context: Context) = context.getSharedPreferences("novel_mode", Context.MODE_PRIVATE)

    fun load(context: Context): List<Novel> {
        val array = JSONArray(prefs(context).getString("books", "[]"))
        return List(array.length()) {
            val book = array.getJSONObject(it)
            Novel(book.getString("uri"), book.getString("title"), book.getString("type"))
        }
    }

    fun save(context: Context, books: List<Novel>) {
        val array = JSONArray()
        books.forEach {
            array.put(JSONObject().put("uri", it.uri).put("title", it.title).put("type", it.type))
        }
        prefs(context).edit().putString("books", array.toString()).apply()
    }
}

private val supportedTypes = setOf("epub", "pdf", "txt", "html", "htm", "xhtml")

private fun readNovel(context: Context, uri: Uri): Novel? {
    val name = context.contentResolver
        .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }
        ?: return null
    val type = name.substringAfterLast('.', "").lowercase()
    if (type !in supportedTypes) return null
    return Novel(uri.toString(), name.substringBeforeLast('.'), type)
}

@Composable
fun NovelLibrary(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val navigator = LocalNavigator.currentOrThrow
    var books by remember { mutableStateOf(NovelStore.load(context)) }
    var toDelete by remember { mutableStateOf<Novel?>(null) }
    var unsupported by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val novel = runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            readNovel(context, uri)
        }.getOrNull()
        if (novel == null) {
            unsupported = true
        } else {
            books = listOf(novel) + books.filterNot { it.uri == novel.uri }
            NovelStore.save(context, books)
        }
    }

    var query by rememberSaveable { mutableStateOf<String?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    // Same preferences as the comic library, so one setting applies to both
    val library = context.appGraph.libraryPreferences
    val displayMode by library.displayMode.collectAsState()
    val sort by library.sortingMode.collectAsState()
    val seed by library.randomSortSeed.collectAsState()
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val columns by (if (landscape) library.landscapeColumns else library.portraitColumns).collectAsState()
    val filterUnread by library.filterUnread.collectAsState()
    val filterStarted by library.filterStarted.collectAsState()
    val filterBookmarked by library.filterBookmarked.collectAsState()

    val prefs = NovelStore.prefs(context)
    fun started(novel: Novel) = prefs.contains("read:${novel.uri}") || prefs.contains("chapter:${novel.uri}")
    fun match(filter: TriState, value: Boolean) =
        filter == TriState.DISABLED || value == (filter == TriState.ENABLED_IS)

    val filtered = books.filter {
        it.title.contains(query.orEmpty(), ignoreCase = true) &&
            match(filterUnread, !started(it)) &&
            match(filterStarted, started(it)) &&
            match(filterBookmarked, !prefs.getStringSet("marks:${it.uri}", null).isNullOrEmpty())
    }
    // The stored list is newest first
    val ascending = when (sort.type) {
        LibrarySort.Type.Alphabetical -> filtered.sortedBy { it.title.lowercase() }
        LibrarySort.Type.LastRead -> filtered.sortedBy { prefs.getLong("read:${it.uri}", 0) }
        LibrarySort.Type.Random -> filtered.shuffled(Random(seed))
        else -> filtered.asReversed()
    }
    val shown = if (sort.isAscending || sort.type == LibrarySort.Type.Random) ascending else ascending.asReversed()

    fun open(novel: Novel) {
        prefs.edit().putLong("read:${novel.uri}", System.currentTimeMillis()).apply()
        navigator.push(
            if (novel.type == "pdf") {
                NovelReaderScreen(novel.uri, novel.title, novel.type)
            } else {
                NovelDetailScreen(novel.uri, novel.title, novel.type)
            },
        )
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            SearchToolbar(
                titleContent = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(MR.strings.novel_library))
                        LocalModeSwitch.current?.invoke()
                    }
                },
                searchQuery = query,
                onChangeSearchQuery = { query = it },
                actions = {
                    AppBarActions(
                        listOf(
                            AppBar.Action(
                                title = stringResource(MR.strings.novel_add),
                                icon = MaterialSymbols.Rounded.Add,
                                onClick = { picker.launch(arrayOf("*/*")) },
                            ),
                            AppBar.Action(
                                title = "Filter",
                                icon = MaterialSymbols.Rounded.FilterList,
                                onClick = { showSettings = true },
                            ),
                        ),
                    )
                },
            )
        },
    ) { padding ->
        if (shown.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text(stringResource(MR.strings.novel_empty))
            }
        } else {
            LazyVerticalGrid(
                columns = when {
                    displayMode == LibraryDisplayMode.List -> GridCells.Fixed(1)
                    columns > 0 -> GridCells.Fixed(columns)
                    else -> GridCells.Adaptive(128.dp)
                },
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(shown, key = { it.uri }) { novel ->
                    val cover by produceState<File?>(null, novel.uri) {
                        value = withContext(Dispatchers.IO) { novelCover(context, novel) }
                    }
                    val list = displayMode == LibraryDisplayMode.List
                    val click = Modifier.combinedClickable(onClick = { open(novel) }, onLongClick = { toDelete = novel })
                    val coverBox: @Composable (Modifier) -> Unit = { size ->
                        Box(
                            size.aspectRatio(2f / 3f).clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (!list) Text(novel.type.uppercase())
                            cover?.let {
                                AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            }
                        }
                    }
                    val label: @Composable (Modifier, Color) -> Unit = { modifier, color ->
                        Text(
                            novel.title,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                shadow = if (color == Color.White) Shadow(Color.Black, blurRadius = 4f) else null,
                            ),
                            color = color,
                            modifier = modifier.padding(4.dp),
                        )
                    }
                    val textColor = MaterialTheme.colorScheme.onBackground
                    when (displayMode) {
                        LibraryDisplayMode.List -> Row(click, verticalAlignment = Alignment.CenterVertically) {
                            coverBox(Modifier.width(40.dp))
                            label(Modifier.padding(start = 8.dp), textColor)
                        }
                        LibraryDisplayMode.CompactGrid -> Box(click) {
                            coverBox(Modifier.fillMaxWidth())
                            label(
                                Modifier.align(Alignment.BottomStart).fillMaxWidth()
                                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xAA000000))))
                                    .padding(top = 24.dp),
                                Color.White,
                            )
                        }
                        else -> Column(click) {
                            coverBox(Modifier.fillMaxWidth())
                            if (displayMode != LibraryDisplayMode.CoverOnlyGrid) label(Modifier, textColor)
                        }
                    }
                }
            }
        }
    }

    if (showSettings) {
        LibrarySettingsDialog(
            onDismissRequest = { showSettings = false },
            viewModel = metroViewModel<LibrarySettingsViewModel>(),
            category = null,
        )
    }

    toDelete?.let { novel ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(MR.strings.novel_remove_title)) },
            text = { Text(novel.title) },
            confirmButton = {
                TextButton(
                    onClick = {
                        books = books - novel
                        NovelStore.save(context, books)
                        toDelete = null
                    },
                ) { Text(stringResource(MR.strings.novel_remove)) }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text(stringResource(MR.strings.novel_cancel)) } },
        )
    }

    if (unsupported) {
        AlertDialog(
            onDismissRequest = { unsupported = false },
            text = { Text(stringResource(MR.strings.novel_unsupported)) },
            confirmButton = { TextButton(onClick = { unsupported = false }) { Text("OK") } },
        )
    }
}

val LocalModeSwitch = compositionLocalOf<(@Composable () -> Unit)?> { null }

/** Cached cover: the EPUB's cover image, or page 1 of a PDF. */
internal fun novelCover(context: Context, novel: Novel): File? = runCatching {
    val out = File(context.filesDir, "novel_covers/${novel.uri.hashCode()}")
    if (out.exists()) return@runCatching out
    out.parentFile?.mkdirs()
    val uri = Uri.parse(novel.uri)
    if (novel.type == "pdf") {
        context.contentResolver.openFileDescriptor(uri, "r")!!.use { fd ->
            PdfRenderer(fd).use { pdf ->
                pdf.openPage(0).use { page ->
                    val bitmap = Bitmap.createBitmap(300, 300 * page.height / page.width, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(android.graphics.Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                }
            }
        }
    } else if (novel.type == "epub") {
        val temp = File(context.cacheDir, "cover.epub")
        context.contentResolver.openInputStream(uri)!!.use { i -> temp.outputStream().use { i.copyTo(it) } }
        ZipFile(temp).use { zip ->
            fun xml(path: String) =
                zip.getInputStream(zip.getEntry(path)).use { Jsoup.parse(it, null, "", Parser.xmlParser()) }
            val opfPath = xml("META-INF/container.xml").selectFirst("rootfile")!!.attr("full-path")
            val opf = xml(opfPath)
            val metaId = opf.selectFirst("meta[name=cover]")?.attr("content")
            val items = opf.select("manifest > item")
            val images = items.filter { it.attr("media-type").startsWith("image/") }
            val item = images.firstOrNull { "cover-image" in it.attr("properties") }
                ?: images.firstOrNull { it.attr("id") == metaId }
                ?: images.firstOrNull { "cover" in (it.attr("id") + it.attr("href")).lowercase() }
                ?: images.firstOrNull()
            val base = opfPath.substringBeforeLast('/', "")
            val path = File("/$base", Uri.decode(item!!.attr("href"))).canonicalPath.removePrefix("/")
            zip.getInputStream(zip.getEntry(path)).use { i -> out.outputStream().use { i.copyTo(it) } }
        }
        temp.delete()
    }
    out.takeIf { it.exists() }
}.getOrNull()

/** Small Komik / Novel toggle shown next to the library title. */
@Composable
fun ModeSwitch(novelMode: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.padding(horizontal = 8.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp)).padding(2.dp),
    ) {
        listOf(false to MaterialSymbols.Rounded.CollectionsBookmark, true to MaterialSymbols.Rounded.Book)
            .forEach { (novel, icon) ->
                val selected = novel == novelMode
                Box(
                    Modifier.clip(CircleShape)
                        .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
                        .clickable { onChange(novel) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Icon(
                        icon,
                        contentDescription = if (novel) "Novel" else "Komik",
                        tint = if (selected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
    }
}
