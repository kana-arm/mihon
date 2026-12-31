package eu.kanade.tachiyomi.ui.home

import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.foundation.layout.width
import coil3.compose.AsyncImage
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import android.content.pm.ActivityInfo
import eu.kanade.presentation.reader.appbars.ReaderBottomBar
import eu.kanade.presentation.reader.components.ChapterNavigator
import eu.kanade.presentation.reader.components.ChapterNavigatorType
import eu.kanade.tachiyomi.ui.reader.setting.ReaderOrientation
import eu.kanade.tachiyomi.ui.reader.setting.ReadingMode
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.FilterChip
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.ui.graphics.Color
import mihon.icons.materialsymbols.rounded.Bookmark
import android.app.Activity
import android.view.GestureDetector
import android.view.MotionEvent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.rememberCoroutineScope
import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.text.TextUtils
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.util.Screen
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.TextFields
import mihon.icons.materialsymbols.roundedfilled.Bookmark
import mihon.icons.materialsymbols.automirroredrounded.ArrowBack
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.io.File
import java.util.zip.ZipFile

data class NovelReaderScreen(
    private val uri: String,
    private val title: String,
    private val type: String,
) : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        if (type == "pdf") {
            PdfReader(uri, title, navigator::pop)
        } else {
            TextReader(uri, title, type, navigator::pop)
        }
    }
}

private class Chapter(val title: String, val file: File)

/** Copies the book into the cache and returns its chapters in reading order. */
private fun openBook(context: Context, uri: String, type: String): List<Chapter> {
    val dir = File(context.cacheDir, "novel/${uri.hashCode()}").apply { mkdirs() }
    val source = File(dir, "source")
    context.contentResolver.openInputStream(Uri.parse(uri))!!.use { input ->
        source.outputStream().use { input.copyTo(it) }
    }

    if (type == "txt") {
        val page = File(dir, "text.html")
        page.writeText(
            "<html><head><meta charset=\"utf-8\"></head><body><div style=\"white-space:pre-wrap\">" +
                TextUtils.htmlEncode(source.readText()) + "</div></body></html>",
        )
        return listOf(Chapter("Teks", page))
    }
    if (type != "epub") return listOf(Chapter("Halaman", source))

    val content = File(dir, "content")
    ZipFile(source).use { zip ->
        zip.entries().asSequence().filterNot { it.isDirectory }.forEach { entry ->
            val out = File(content, entry.name)
            // Refuse entries that point outside of the book's folder
            require(out.canonicalPath.startsWith(content.canonicalPath + File.separator))
            out.parentFile?.mkdirs()
            zip.getInputStream(entry).use { input -> out.outputStream().use { input.copyTo(it) } }
        }
    }

    fun xml(file: File) = file.inputStream().use { Jsoup.parse(it, null, "", Parser.xmlParser()) }

    val opfPath = xml(File(content, "META-INF/container.xml")).selectFirst("rootfile")!!.attr("full-path")
    val opf = File(content, opfPath)
    val doc = xml(opf)
    val manifest = doc.select("manifest > item").associate { it.attr("id") to it.attr("href") }
    return doc.select("spine > itemref")
        .mapNotNull { manifest[it.attr("idref")] }
        .map { File(opf.parentFile, Uri.decode(it)) }
        .filter { it.canonicalPath.startsWith(content.canonicalPath + File.separator) && it.exists() }
        .mapIndexed { index, file ->
            val page = file.inputStream().use { Jsoup.parse(it, null, "") }
            val heading = page.selectFirst("h1, h2, h3")?.text()?.takeIf { it.isNotBlank() }
            Chapter(heading ?: "Bagian ${index + 1}", file)
        }
}

@Composable
private fun TextReader(uri: String, title: String, type: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { NovelStore.prefs(context) }
    val result by produceState<Result<List<Chapter>>?>(null, uri) {
        value = withContext(Dispatchers.IO) { runCatching { cachedBook(context, uri, type) } }
    }
    val chapters = result?.getOrNull().orEmpty()
    var index by remember { mutableIntStateOf(prefs.getInt("chapter:$uri", 0)) }
    var fontSize by remember { mutableIntStateOf(prefs.getInt("fontSize", 100)) }
    var paged by remember { mutableIntStateOf(prefs.getInt("paged", 0)) }
    var font by remember { mutableIntStateOf(prefs.getInt("font", 0)) }
    var line by remember { mutableIntStateOf(prefs.getInt("line", 1)) }
    var margin by remember { mutableIntStateOf(prefs.getInt("margin", 1)) }
    var theme by remember { mutableIntStateOf(prefs.getInt("theme", 0)) }
    var webView by remember { mutableStateOf<WebView?>(null) }

    val background = listOf(MaterialTheme.colorScheme.background.toArgb(), -1, 0xFFF4ECD8.toInt(), -0x1000000)[theme]
    val textColor = listOf(MaterialTheme.colorScheme.onBackground.toArgb(), -0xDDDDDE, 0xFF4B3A2A.toInt(), -0x333334)[theme]
    val linkColor = MaterialTheme.colorScheme.primary.toArgb()

    fun savePosition() {
        webView?.let { prefs.edit().putInt("scroll:$uri", it.scrollY).apply() }
    }

    val finished = stringResource(MR.strings.transition_finished)
    val next = stringResource(MR.strings.transition_next)

    fun markDone() {
        val done = prefs.getStringSet("done:$uri", emptySet()).orEmpty()
        if (index.toString() !in done) prefs.edit().putStringSet("done:$uri", done + index.toString()).apply()
    }

    fun goTo(target: Int) {
        index = target
        prefs.edit().putInt("chapter:$uri", target).putInt("scroll:$uri", 0).apply()
    }

    fun setFontSize(size: Int) {
        fontSize = size.coerceIn(60, 220)
        prefs.edit().putInt("fontSize", fontSize).apply()
    }

    DisposableEffect(Unit) { onDispose { savePosition() } }

    var menu by remember { mutableStateOf(false) }
    var subPage by remember { mutableIntStateOf(0) }
    var subCount by remember { mutableIntStateOf(1) }

    // Pages inside the current chapter: one page is one screen height
    fun updatePages(view: WebView) {
        if (view.height == 0) return
        val content = (view.contentHeight * view.resources.displayMetrics.density).toInt()
        subCount = maxOf(1, (content + view.height - 1) / view.height)
        if (!view.canScrollVertically(1)) markDone()
        subPage = if (!view.canScrollVertically(1)) subCount - 1 else (view.scrollY / view.height).coerceAtMost(subCount - 1)
    }
    val families = listOf("", "serif", "sans-serif", "monospace", "cursive")
    val lines = listOf("1.3", "1.6", "2.0")
    val margins = listOf(8, 16, 32)

    fun choice(label: String, key: String, options: List<String>, selected: Int, set: (Int) -> Unit) =
        Choice(label, options, selected) {
            savePosition()
            set(it)
            prefs.edit().putInt(key, it).apply()
        }

    ReaderFrame(
        uri = uri,
        title = title,
        names = chapters.map { it.title },
        page = index.coerceIn(0, maxOf(chapters.lastIndex, 0)),
        menu = menu,
        onBack = onBack,
        onSeek = { goTo(it) },
        subPage = subPage,
        subCount = subCount,
        onSubSeek = { target ->
            webView?.let { view ->
                val content = (view.contentHeight * view.resources.displayMetrics.density).toInt()
                view.scrollTo(0, minOf(target * view.height, maxOf(0, content - view.height)))
            }
        },
        mode = listOf(choice(stringResource(MR.strings.novel_mode), "paged", listOf(stringResource(MR.strings.novel_scroll), stringResource(MR.strings.novel_paged)), paged) { paged = it }),
        font = listOf(
            choice(stringResource(MR.strings.novel_font), "font", listOf(stringResource(MR.strings.novel_default), "Serif", "Sans", "Mono", stringResource(MR.strings.novel_cursive)), font) { font = it },
        ),
        settings = listOf(
            Choice(stringResource(MR.strings.novel_size), listOf("A-", "$fontSize%", "A+"), 1) {
                if (it != 1) setFontSize(fontSize + (it - 1) * 10)
            },
            choice(stringResource(MR.strings.novel_spacing), "line", listOf(stringResource(MR.strings.novel_tight), stringResource(MR.strings.novel_medium), stringResource(MR.strings.novel_loose)), line) { line = it },
            choice(stringResource(MR.strings.novel_margin), "margin", listOf(stringResource(MR.strings.novel_small), stringResource(MR.strings.novel_medium), stringResource(MR.strings.novel_large)), margin) { margin = it },
            choice(stringResource(MR.strings.novel_theme), "theme", listOf(stringResource(MR.strings.novel_default), stringResource(MR.strings.novel_light), "Sepia", stringResource(MR.strings.novel_dark)), theme) { theme = it },
        ),
    ) {
        Box(modifier = Modifier.fillMaxSize().systemBarsPadding(), contentAlignment = Alignment.Center) {
            if (result == null) {
                CircularProgressIndicator()
            } else if (chapters.isEmpty()) {
                Text(stringResource(MR.strings.novel_open_failed))
            } else {
                val chapter = chapters[index.coerceIn(chapters.indices)]
                val html = remember(chapter.file, background, textColor, linkColor, font, line, margin) {
                    fun hex(color: Int) = String.format("#%06X", 0xFFFFFF and color)
                    val page = chapter.file.inputStream().use { Jsoup.parse(it, null, "") }
                    page.select("script").remove()
                    page.head().appendElement("meta")
                        .attr("name", "viewport")
                        .attr("content", "width=device-width, initial-scale=1")
                    page.head().appendElement("style").appendText(
                        "html,body{background:${hex(background)}!important}" +
                            "body,body *{color:${hex(textColor)}!important;background-color:transparent!important}" +
                            "body{padding:16px ${margins[margin]}px!important;overflow-wrap:break-word}" +
                            "body,body *{line-height:${lines[line]}!important}" +
                            (if (font > 0) "body,body *{font-family:${families[font]}!important}" else "") +
                            "a{color:${hex(linkColor)}!important}img,svg{max-width:100%;height:auto}",
                    )
                    chapters.getOrNull(chapters.indexOf(chapter) + 1)?.let { following ->
                        val box = page.body().appendElement("div")
                            .attr("style", "margin-top:48px;padding:32px 0 96px;border-top:1px solid")
                        box.appendElement("p").text("$finished ${chapter.title}")
                        box.appendElement("p").text("$next ${following.title}")
                    }
                    page.outerHtml()
                }
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = false
                            settings.allowFileAccess = true
                            settings.blockNetworkLoads = true
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView, url: String?) {
                                    view.postDelayed({
                                        val content = (view.contentHeight * view.resources.displayMetrics.density).toInt()
                                        val saved = prefs.getInt("scroll:$uri", 0)
                                        view.scrollTo(0, minOf(saved, maxOf(0, content - view.height)))
                                        updatePages(view)
                                    }, 100)
                                }
                            }
                            val tap = GestureDetector(
                                ctx,
                                object : GestureDetector.SimpleOnGestureListener() {
                                    override fun onSingleTapUp(e: MotionEvent): Boolean {
                                        val step = (height * 0.9f).toInt()
                                        when {
                                            paged == 0 || menu -> menu = !menu
                                            e.x < width * 0.3f ->
                                                if (scrollY > 0) scrollBy(0, -minOf(step, scrollY)) else if (index > 0) goTo(index - 1)
                                            e.x > width * 0.7f ->
                                                if (canScrollVertically(1)) scrollBy(0, step) else if (index < chapters.lastIndex) goTo(index + 1)
                                            else -> menu = true
                                        }
                                        return false
                                    }
                                },
                            )
                            var startY = 0f
                            var atTop = false
                            var atBottom = false
                            setOnTouchListener { _, event ->
                                tap.onTouchEvent(event)
                                if (event.action == MotionEvent.ACTION_DOWN) {
                                    startY = event.y
                                    atTop = !canScrollVertically(-1)
                                    atBottom = !canScrollVertically(1)
                                } else if (event.action == MotionEvent.ACTION_UP) {
                                    val pulled = startY - event.y
                                    if (atBottom && pulled > height * 0.15f && index < chapters.lastIndex) {
                                        goTo(index + 1)
                                    } else if (atTop && -pulled > height * 0.15f && index > 0) {
                                        goTo(index - 1)
                                        prefs.edit().putInt("scroll:$uri", Int.MAX_VALUE).apply()
                                    }
                                }
                                false
                            }
                            setOnScrollChangeListener { _, _, _, _, _ -> updatePages(this) }
                            webView = this
                        }
                    },
                    update = { view ->
                        view.setBackgroundColor(background)
                        view.settings.textZoom = fontSize
                        // Only reload when the content changes, not on every recomposition
                        if (view.tag != html) {
                            view.tag = html
                            view.loadDataWithBaseURL(Uri.fromFile(chapter.file).toString(), html, "text/html", "utf-8", null)
                        }
                    },
                )
            }
        }
    }

}

private class PdfBook(context: Context, uri: String) {
    private val descriptor = context.contentResolver.openFileDescriptor(Uri.parse(uri), "r")!!
    private val renderer = PdfRenderer(descriptor)
    private val mutex = Mutex()
    private var closed = false
    val pageCount = renderer.pageCount

    // PdfRenderer allows only one open page at a time
    suspend fun render(index: Int, width: Int): Bitmap? = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (closed) return@withContext null
            renderer.openPage(index).use { page ->
                val height = width * page.height / page.width
                Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                    it.eraseColor(android.graphics.Color.WHITE)
                    page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            }
        }
    }

    suspend fun close() = mutex.withLock {
        closed = true
        renderer.close()
        descriptor.close()
    }
}

@OptIn(DelicateCoroutinesApi::class)
@Composable
private fun PdfReader(uri: String, title: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { NovelStore.prefs(context) }
    val book = remember(uri) { runCatching { PdfBook(context, uri) }.getOrNull() }
    val listState = rememberLazyListState(prefs.getInt("chapter:$uri", 0))
    val width = context.resources.displayMetrics.widthPixels

    DisposableEffect(book) {
        onDispose {
            GlobalScope.launch { book?.close() }
        }
    }
    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .collect { prefs.edit().putInt("chapter:$uri", it).apply() }
    }

    var menu by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    ReaderFrame(
        uri = uri,
        title = title,
        names = List(book?.pageCount ?: 0) { "Halaman ${it + 1}" },
        page = listState.firstVisibleItemIndex,
        menu = menu,
        onBack = onBack,
        onSeek = { scope.launch { listState.scrollToItem(it) } },
    ) {
        if (book == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(MR.strings.novel_pdf_failed))
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize()
                    .pointerInput(Unit) { detectTapGestures { menu = !menu } },
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(book.pageCount) { index ->
                    val bitmap by produceState<Bitmap?>(null, index) { value = book.render(index, width) }
                    val page = bitmap
                    if (page == null) {
                        Box(Modifier.fillMaxWidth().aspectRatio(0.7f), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    } else {
                        Image(
                            bitmap = page.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier.fillMaxWidth(),
                            contentScale = ContentScale.FillWidth,
                        )
                    }
                }
            }
        }
    }
}

private var lastBook: Pair<String, List<Chapter>>? = null

private fun cachedBook(context: Context, uri: String, type: String): List<Chapter> {
    lastBook?.let { (key, list) -> if (key == uri && list.all { it.file.exists() }) return list }
    return openBook(context, uri, type).also { lastBook = uri to it }
}

/** Cover, info and chapter list, shown before reading like the comic page. */
data class NovelDetailScreen(
    private val uri: String,
    private val title: String,
    private val type: String,
) : Screen() {

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val prefs = remember { NovelStore.prefs(context) }
        val data by produceState<Triple<List<String>, String, File?>?>(null, uri) {
            value = withContext(Dispatchers.IO) {
                val names = runCatching { cachedBook(context, uri, type).map { it.title } }.getOrDefault(emptyList())
                val author = runCatching {
                    val opf = File(context.cacheDir, "novel/${uri.hashCode()}/content").walk().first { it.extension == "opf" }
                    Jsoup.parse(opf.readText(), "", Parser.xmlParser()).select("dc|creator").text()
                }.getOrDefault("")
                Triple(names, author, novelCover(context, Novel(uri, title, type)))
            }
        }
        var newestFirst by remember { mutableStateOf(prefs.getBoolean("newestFirst", false)) }

        // Read again on every visit so progress from the reader shows up
        val current = prefs.getInt("chapter:$uri", 0)
        val done = prefs.getStringSet("done:$uri", emptySet()).orEmpty()
        val marks = prefs.getStringSet("marks:$uri", emptySet()).orEmpty()

        fun read(chapter: Int) {
            if (chapter != current) prefs.edit().putInt("chapter:$uri", chapter).putInt("scroll:$uri", 0).apply()
            navigator.push(NovelReaderScreen(uri, title, type))
        }

        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        IconButton(onClick = navigator::pop) {
                            Icon(MaterialSymbols.AutoMirroredRounded.ArrowBack, contentDescription = null)
                        }
                    },
                    actions = {
                        TextButton(
                            onClick = {
                                newestFirst = !newestFirst
                                prefs.edit().putBoolean("newestFirst", newestFirst).apply()
                            },
                        ) { Text(if (newestFirst) "↓" else "↑") }
                    },
                )
            },
            floatingActionButton = {
                if (data?.first?.isNotEmpty() == true) {
                    ExtendedFloatingActionButton(onClick = { read(current) }) {
                        val started = prefs.contains("chapter:$uri")
                        Text("▶  " + stringResource(if (started) MR.strings.action_resume else MR.strings.action_start))
                    }
                }
            },
        ) { padding ->
            val book = data
            if (book == null) {
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                return@Scaffold
            }
            val (names, author, cover) = book
            LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
                item {
                    Row(Modifier.padding(16.dp)) {
                        AsyncImage(
                            cover,
                            null,
                            Modifier.width(100.dp).aspectRatio(2f / 3f),
                            contentScale = ContentScale.Crop,
                        )
                        Column(Modifier.padding(start = 16.dp)) {
                            Text(title, style = MaterialTheme.typography.titleLarge)
                            Text(author)
                            Text(type.uppercase())
                        }
                    }
                    Text(
                        pluralStringResource(MR.plurals.manga_num_chapters, count = names.size, names.size),
                        Modifier.padding(16.dp),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                items(names.size) { position ->
                    val i = if (newestFirst) names.lastIndex - position else position
                    val isRead = i.toString() in done
                    Text(
                        (if (i.toString() in marks) "★ " else if (isRead) "" else "• ") + names[i],
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (isRead) 0.38f else 1f),
                        modifier = Modifier.fillMaxWidth().clickable { read(i) }.padding(16.dp),
                    )
                }
            }
        }
    }
}

private class Choice(val label: String, val options: List<String>, val selected: Int, val onSelect: (Int) -> Unit)

/** Same menu as the comic reader: top bar with bookmark, chapter slider and the bottom pill. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ReaderFrame(
    uri: String,
    title: String,
    names: List<String>,
    page: Int,
    menu: Boolean,
    onBack: () -> Unit,
    onSeek: (Int) -> Unit,
    subPage: Int = page,
    subCount: Int = names.size,
    onSubSeek: (Int) -> Unit = onSeek,
    mode: List<Choice> = emptyList(),
    font: List<Choice> = emptyList(),
    settings: List<Choice> = emptyList(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as Activity
    val prefs = remember { NovelStore.prefs(context) }
    val view = LocalView.current
    var sheet by remember { mutableStateOf<String?>(null) }
    var marks by remember { mutableStateOf(prefs.getStringSet("marks:$uri", emptySet()).orEmpty()) }
    var rotation by remember { mutableIntStateOf(prefs.getInt("rotation", 0)) }
    val flags = listOf(
        ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
        ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
        ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
    )

    DisposableEffect(rotation) {
        val previous = activity.requestedOrientation
        activity.requestedOrientation = flags[rotation]
        onDispose { activity.requestedOrientation = previous }
    }
    DisposableEffect(menu) {
        val bars = WindowCompat.getInsetsController(activity.window, view)
        if (menu) bars.show(WindowInsetsCompat.Type.systemBars()) else bars.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { bars.show(WindowInsetsCompat.Type.systemBars()) }
    }

    val barColor = MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp)
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        content()
        if (!menu && subCount > 0) {
            Text(
                "${subPage + 1} / $subCount",
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp)
                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.7f))
                    .padding(horizontal = 6.dp),
            )
        }
        if (menu) {
            TopAppBar(
                title = {
                    Column {
                        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(names.getOrNull(page).orEmpty(), maxLines = 1, style = MaterialTheme.typography.bodySmall)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(MaterialSymbols.AutoMirroredRounded.ArrowBack, contentDescription = stringResource(MR.strings.novel_back))
                    }
                },
                actions = {
                    val key = page.toString()
                    IconButton(
                        onClick = {
                            marks = if (key in marks) marks - key else marks + key
                            prefs.edit().putStringSet("marks:$uri", marks).apply()
                        },
                    ) {
                        Icon(
                            if (key in marks) MaterialSymbols.RoundedFilled.Bookmark else MaterialSymbols.Rounded.Bookmark,
                            contentDescription = stringResource(MR.strings.novel_bookmark),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = barColor),
                modifier = Modifier.align(Alignment.TopCenter),
            )
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (names.isNotEmpty()) {
                    var target by remember(subPage) { mutableIntStateOf(subPage) }
                    ChapterNavigator(
                        type = ChapterNavigatorType.HORIZONTAL_LTR,
                        onNextChapter = { if (page < names.lastIndex) onSeek(page + 1) },
                        enabledNext = page < names.lastIndex,
                        onPreviousChapter = { if (page > 0) onSeek(page - 1) },
                        enabledPrevious = page > 0,
                        currentPage = target + 1,
                        totalPages = subCount,
                        onPageIndexChange = {
                            target = it
                            onSubSeek(it)
                        },
                        onPageIndexChangeFinished = { onSubSeek(target) },
                    )
                }
                ReaderBottomBar(
                    readingMode = ReadingMode.WEBTOON,
                    onClickReadingMode = { sheet = "mode" },
                    orientation = ReaderOrientation.FREE,
                    onClickOrientation = { sheet = "rotasi" },
                    cropEnabled = true,
                    onClickCropBorder = { sheet = "font" },
                    onClickSettings = { sheet = "setelan" },
                    onClickChapterList = { sheet = "bab" },
                    cropLabel = "Font",
                    cropIcon = MaterialSymbols.Rounded.TextFields,
                )
            }
        }
    }

    val current = sheet ?: return
    ModalBottomSheet(onDismissRequest = { sheet = null }) {
        if (current == "bab") {
            Text(stringResource(MR.strings.novel_chapters), Modifier.padding(16.dp), style = MaterialTheme.typography.titleLarge)
            LazyColumn(state = rememberLazyListState(maxOf(page - 2, 0))) {
                items(names.size) { i ->
                    Text(
                        (if (i.toString() in marks) "★ " else "") + names[i],
                        color = if (i == page) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.fillMaxWidth()
                            .background(if (i == page) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .clickable {
                                onSeek(i)
                                sheet = null
                            }
                            .padding(16.dp),
                    )
                }
            }
        } else {
            val choices = when (current) {
                "mode" -> mode
                "font" -> font
                "setelan" -> settings
                else -> listOf(
                    Choice(stringResource(MR.strings.novel_rotation), listOf(stringResource(MR.strings.novel_free), stringResource(MR.strings.novel_portrait), stringResource(MR.strings.novel_landscape)), rotation) {
                        rotation = it
                        prefs.edit().putInt("rotation", it).apply()
                    },
                )
            }
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                if (choices.isEmpty()) Text(stringResource(MR.strings.novel_no_pdf))
                choices.forEach { choice ->
                    Text(choice.label, style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        choice.options.forEachIndexed { i, label ->
                            FilterChip(
                                selected = i == choice.selected,
                                onClick = { choice.onSelect(i) },
                                label = { Text(label) },
                            )
                        }
                    }
                }
            }
        }
    }
}
