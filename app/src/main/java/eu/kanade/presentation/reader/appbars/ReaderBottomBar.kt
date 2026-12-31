package eu.kanade.presentation.reader.appbars

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.kanade.tachiyomi.ui.reader.setting.ReaderOrientation
import eu.kanade.tachiyomi.ui.reader.setting.ReadingMode

private fun lineIcon(pathData: String): ImageVector {
    return ImageVector.Builder(
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
        .addPath(
            pathData = addPathNodes(pathData),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        .build()
}

private val ChapterIcon = lineIcon("M8 6h13M8 12h13M8 18h13M3 6h0.01M3 12h0.01M3 18h0.01")
private val ModeIcon = lineIcon("M3 6h18M3 12h18M3 18h18M15 4v4M8 10v4M16 16v4")
private val RotateIcon = lineIcon("M21 12a9 9 0 1 1 -3 -6.7L21 8M21 3v5h-5")
private val CropIcon = lineIcon("M6 2v14a2 2 0 0 0 2 2h14M18 22V8a2 2 0 0 0 -2 -2H2")
private val CropOffIcon = lineIcon("M6 2v14a2 2 0 0 0 2 2h14M18 22V8a2 2 0 0 0 -2 -2H2M3 21L21 3")
private val SettingsIcon = lineIcon("M12 2l8.7 5v10L12 22l-8.7 -5V7zM9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0")

@Composable
fun ReaderBottomBar(
    readingMode: ReadingMode,
    onClickReadingMode: () -> Unit,
    orientation: ReaderOrientation,
    onClickOrientation: () -> Unit,
    cropEnabled: Boolean,
    onClickCropBorder: () -> Unit,
    onClickSettings: () -> Unit,
    onClickChapterList: () -> Unit,
    modifier: Modifier = Modifier,
    cropLabel: String = "Potong",
    cropIcon: ImageVector? = null,
) {
    // Same background as the top bar and chapter navigator
    val pillColor = MaterialTheme.colorScheme
        .surfaceColorAtElevation(3.dp)
        .copy(alpha = if (isSystemInDarkTheme()) 0.9f else 0.95f)

    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(pillColor)
            .pointerInput(Unit) {}
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BarItem(ChapterIcon, "Chapter", onClickChapterList)
        BarItem(ModeIcon, "Mode", onClickReadingMode)
        BarItem(RotateIcon, "Rotasi", onClickOrientation)
        BarItem(cropIcon ?: if (cropEnabled) CropIcon else CropOffIcon, cropLabel, onClickCropBorder)
        BarItem(SettingsIcon, "Setelan", onClickSettings)
    }
}

@Composable
private fun BarItem(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(62.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Text(text = label, color = MaterialTheme.colorScheme.onSurface, fontSize = 11.sp, maxLines = 1)
    }
}
