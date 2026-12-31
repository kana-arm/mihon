package eu.kanade.tachiyomi.ui.home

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.graphics.vector.ImageVector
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

    Scaffold(
        modifier = modifier,
        topBar = { TopAppBar(title = { Text("Novel") }) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { picker.launch(arrayOf("*/*")) },
                icon = { Icon(MaterialSymbols.Rounded.Add, contentDescription = null) },
                text = { Text("Tambah buku") },
            )
        },
    ) { padding ->
        if (books.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Text("Belum ada buku (EPUB, PDF, TXT, HTML)")
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = padding) {
                items(books, key = { it.uri }) { novel ->
                    ListItem(
                        modifier = Modifier.combinedClickable(
                            onClick = { navigator.push(NovelReaderScreen(novel.uri, novel.title, novel.type)) },
                            onLongClick = { toDelete = novel },
                        ),
                        leadingContent = {
                            Icon(
                                MaterialSymbols.Rounded.Book,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        },
                        headlineContent = { Text(novel.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(novel.type.uppercase()) },
                    )
                }
            }
        }
    }

    toDelete?.let { novel ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Hapus dari daftar?") },
            text = { Text(novel.title) },
            confirmButton = {
                TextButton(
                    onClick = {
                        books = books - novel
                        NovelStore.save(context, books)
                        toDelete = null
                    },
                ) { Text("Hapus") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Batal") } },
        )
    }

    if (unsupported) {
        AlertDialog(
            onDismissRequest = { unsupported = false },
            text = { Text("File tidak bisa dibuka. Yang didukung: EPUB, PDF, TXT, HTML.") },
            confirmButton = { TextButton(onClick = { unsupported = false }) { Text("OK") } },
        )
    }
}

/** Komik / Novel pill, colored by the app theme. */
@Composable
fun ModeSwitch(
    novelMode: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 6.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ModeItem("KOMIK", MaterialSymbols.Rounded.CollectionsBookmark, !novelMode, { onChange(false) }, Modifier.weight(1f))
        ModeItem("NOVEL", MaterialSymbols.Rounded.Book, novelMode, { onChange(true) }, Modifier.weight(1f))
    }
}

@Composable
private fun ModeItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
        Text(label, color = color, style = MaterialTheme.typography.labelLarge)
    }
}
