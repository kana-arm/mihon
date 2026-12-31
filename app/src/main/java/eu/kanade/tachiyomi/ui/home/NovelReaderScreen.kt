package eu.kanade.tachiyomi.ui.home

import android.app.Activity
import android.view.GestureDetector
import android.view.MotionEvent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Slider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import kotlin.math.roundToInt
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
import androidx.compose.material3.AlertDialog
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
import mihon.icons.materialsymbols.automirroredrounded.ArrowBack
import mihon.icons.materialsymbols.automirroredrounded.FormatListBulleted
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
        value = withContext(Dispatchers.IO) { runCatching { openBook(context, uri, type) } }
    }
    val chapters = result?.getOrNull().orEmpty()
    var index by remember { mutableIntStateOf(prefs.getInt("chapter:$uri", 0)) }
    var fontSize by remember { mutableIntStateOf(prefs.getInt("fontSize", 100)) }
    var showToc by remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<WebView?>(null) }

    val background = MaterialTheme.colorScheme.background.toArgb()
    val textColor = MaterialTheme.colorScheme.onBackground.toArgb()
    val linkColor = MaterialTheme.colorScheme.primary.toArgb()

    fun savePosition() {
        webView?.let { prefs.edit().putInt("scroll:$uri", it.scrollY).apply() }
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
    var marks by remember { mutableStateOf(prefs.getStringSet("marks:$uri", emptySet()).orEmpty()) }

    ReaderFrame(
        title = title,
        menu = menu,
        onBack = onBack,
        page = index.coerceIn(0, maxOf(chapters.lastIndex, 0)),
        count = chapters.size,
        onSeek = { savePosition(); goTo(it) },
        actions = {
            TextButton(
                onClick = {
                    val key = index.toString()
                    marks = if (key in marks) marks - key else marks + key
                    prefs.edit().putStringSet("marks:$uri", marks).apply()
                },
            ) { Text(if (index.toString() in marks) "★" else "☆") }
            TextButton(onClick = { setFontSize(fontSize - 10) }) { Text("A-") }
            TextButton(onClick = { setFontSize(fontSize + 10) }) { Text("A+") }
            IconButton(onClick = { showToc = true }) {
                Icon(MaterialSymbols.AutoMirroredRounded.FormatListBulleted, contentDescription = "Daftar isi")
            }
        },
    ) {
        Box(modifier = Modifier.fillMaxSize().systemBarsPadding(), contentAlignment = Alignment.Center) {
            if (result == null) {
                CircularProgressIndicator()
            } else if (chapters.isEmpty()) {
                Text("Buku gagal dibuka")
            } else {
                val chapter = chapters[index.coerceIn(chapters.indices)]
                val html = remember(chapter.file, background, textColor, linkColor) {
                    fun hex(color: Int) = String.format("#%06X", 0xFFFFFF and color)
                    val page = chapter.file.inputStream().use { Jsoup.parse(it, null, "") }
                    page.select("script").remove()
                    page.head().appendElement("meta")
                        .attr("name", "viewport")
                        .attr("content", "width=device-width, initial-scale=1")
                    page.head().appendElement("style").appendText(
                        "html,body{background:${hex(background)}!important}" +
                            "body,body *{color:${hex(textColor)}!important;background-color:transparent!important}" +
                            "body{padding:16px!important;line-height:1.6;overflow-wrap:break-word}" +
                            "a{color:${hex(linkColor)}!important}img,svg{max-width:100%;height:auto}",
                    )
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
                                    view.postDelayed({ view.scrollTo(0, prefs.getInt("scroll:$uri", 0)) }, 100)
                                }
                            }
                            val tap = GestureDetector(
                                ctx,
                                object : GestureDetector.SimpleOnGestureListener() {
                                    override fun onSingleTapUp(e: MotionEvent): Boolean {
                                        menu = !menu
                                        return false
                                    }
                                },
                            )
                            setOnTouchListener { _, event ->
                                tap.onTouchEvent(event)
                                false
                            }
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

    if (showToc) {
        AlertDialog(
            onDismissRequest = { showToc = false },
            title = { Text("Daftar isi") },
            text = {
                LazyColumn {
                    items(chapters.size) { i ->
                        Text(
                            text = (if (i.toString() in marks) "★ " else "") + chapters[i].title,
                            color = if (i == index) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    goTo(i)
                                    showToc = false
                                }
                                .padding(vertical = 12.dp),
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showToc = false }) { Text("Tutup") } },
        )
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
        title = title,
        menu = menu,
        onBack = onBack,
        page = listState.firstVisibleItemIndex,
        count = book?.pageCount ?: 0,
        onSeek = { scope.launch { listState.scrollToItem(it) } },
    ) {
        if (book == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("PDF gagal dibuka")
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

/** Full-screen reader with a tap-to-show menu, like the comic reader. */
@Composable
private fun ReaderFrame(
    title: String,
    menu: Boolean,
    onBack: () -> Unit,
    page: Int,
    count: Int,
    onSeek: (Int) -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable () -> Unit,
) {
    val window = (LocalContext.current as Activity).window
    val view = LocalView.current
    DisposableEffect(menu) {
        val bars = WindowCompat.getInsetsController(window, view)
        if (menu) bars.show(WindowInsetsCompat.Type.systemBars()) else bars.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { bars.show(WindowInsetsCompat.Type.systemBars()) }
    }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        content()
        if (menu) {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(MaterialSymbols.AutoMirroredRounded.ArrowBack, contentDescription = "Kembali")
                    }
                },
                actions = actions,
                modifier = Modifier.align(Alignment.TopCenter),
            )
            if (count > 1) {
                Row(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface).navigationBarsPadding(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(enabled = page > 0, onClick = { onSeek(page - 1) }) { Text("‹") }
                    Text("${page + 1}")
                    var drag by remember(page) { mutableFloatStateOf(page.toFloat()) }
                    Slider(
                        value = drag,
                        onValueChange = { drag = it },
                        onValueChangeFinished = { onSeek(drag.roundToInt()) },
                        valueRange = 0f..(count - 1).toFloat(),
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    )
                    Text("$count")
                    TextButton(enabled = page < count - 1, onClick = { onSeek(page + 1) }) { Text("›") }
                }
            }
        }
    }
}
