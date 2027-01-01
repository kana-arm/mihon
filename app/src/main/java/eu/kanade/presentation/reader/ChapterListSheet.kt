package eu.kanade.presentation.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.util.formatChapterNumber
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import java.text.DateFormat
import java.util.Date

val ChapterListIcon: ImageVector by lazy {
    ImageVector.Builder("ChapterList", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            listOf(5f, 11f, 17f).forEach { y ->
                moveTo(3f, y)
                horizontalLineToRelative(2f)
                verticalLineToRelative(2f)
                horizontalLineToRelative(-2f)
                close()
                moveTo(7f, y)
                horizontalLineToRelative(14f)
                verticalLineToRelative(2f)
                horizontalLineToRelative(-14f)
                close()
            }
        }
    }.build()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChapterListSheet(
    manga: Manga?,
    chapters: List<Chapter>,
    currentChapterId: Long?,
    onDismissRequest: () -> Unit,
    onClickChapter: (Chapter) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val showNumber = manga?.displayMode == Manga.CHAPTER_DISPLAY_NUMBER
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = chapters.indexOfFirst { it.id == currentChapterId }.minus(2).coerceAtLeast(0),
    )
    val dateFormat = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    val filtered = chapters.filter {
        query.isBlank() ||
            it.name.contains(query.trim(), ignoreCase = true) ||
            formatChapterNumber(it.chapterNumber).contains(query.trim())
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(modifier = Modifier.fillMaxHeight(0.85f)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(MR.strings.chapters),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${chapters.size} ${stringResource(MR.strings.chapters)}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(text = stringResource(MR.strings.action_search_hint)) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().padding(16.dp),
            )
            LazyColumn(state = listState) {
                items(filtered, key = { it.id }) { chapter ->
                    val isCurrent = chapter.id == currentChapterId
                    // Dibaca sampai akhir: warna teks tema. Belum: warna utama tema.
                    val color = if (chapter.read && !isCurrent) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                    val number = if (chapter.chapterNumber >= 0) formatChapterNumber(chapter.chapterNumber) else "-"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isCurrent) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                } else {
                                    Color.Transparent
                                },
                            )
                            .clickable { onClickChapter(chapter) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(text = number, color = color, modifier = Modifier.width(48.dp), maxLines = 1)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (showNumber) {
                                    stringResource(MR.strings.display_mode_chapter, number)
                                } else {
                                    chapter.name
                                },
                                color = color,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            chapter.dateUpload?.let { uploaded ->
                                Text(
                                    text = dateFormat.format(Date(uploaded.toEpochMilliseconds())),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (isCurrent) {
                            Text(
                                text = stringResource(MR.strings.reading),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f))
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
