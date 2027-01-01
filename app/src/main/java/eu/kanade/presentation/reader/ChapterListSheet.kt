package eu.kanade.presentation.reader

import android.icu.text.RelativeDateTimeFormatter
import android.icu.text.RelativeDateTimeFormatter.Direction
import android.icu.text.RelativeDateTimeFormatter.RelativeUnit
import android.icu.text.SimpleDateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.manga.components.ChapterSearchField
import eu.kanade.presentation.util.formatChapterNumber
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Close
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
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
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(MR.strings.chapter_list),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = pluralStringResource(
                        MR.plurals.manga_num_chapters,
                        count = chapters.size,
                        chapters.size,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.width(8.dp))
                FilledTonalIconButton(
                    onClick = onDismissRequest,
                    shape = MaterialTheme.shapes.small,
                ) {
                    Icon(
                        imageVector = MaterialSymbols.Rounded.Close,
                        contentDescription = stringResource(MR.strings.action_close),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            ChapterSearchField(
                query = query,
                onQueryChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            )
            LazyColumn(state = listState) {
                items(filtered, key = { it.id }) { chapter ->
                    val isCurrent = chapter.id == currentChapterId
                    // Belum dibaca: warna teks biasa. Sudah/sedang dibaca: warna tema.
                    val color = if (chapter.read || isCurrent) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.87f)
                    }
                    val date = chapter.dateUpload
                        ?.toEpochMilliseconds()
                        ?.takeIf { it > 0L }
                        ?.let { uploadDateText(it) }
                    val subtitle = listOfNotNull(
                        date,
                        stringResource(MR.strings.unread).takeIf { !chapter.read && !isCurrent },
                    ).joinToString(" · ")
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
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(text = number, color = color, modifier = Modifier.width(52.dp), maxLines = 1)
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
                            if (subtitle.isNotEmpty()) {
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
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

/** "12 hours ago" or "2 weeks ago" for recent uploads, the date for anything older than 4 weeks. */
@Composable
private fun uploadDateText(uploadedAt: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    val minutes = ((System.currentTimeMillis() - uploadedAt) / 60_000L).coerceAtLeast(0L)
    val hours = minutes / 60
    val days = hours / 24
    val (amount, unit) = when {
        minutes < 60 -> minutes to RelativeUnit.MINUTES
        hours < 24 -> hours to RelativeUnit.HOURS
        days < 7 -> days to RelativeUnit.DAYS
        days < 35 -> days / 7 to RelativeUnit.WEEKS
        else -> return SimpleDateFormat("d MMM yyyy", locale).format(Date(uploadedAt))
    }
    return RelativeDateTimeFormatter.getInstance(locale).format(amount.toDouble(), Direction.LAST, unit)
}
