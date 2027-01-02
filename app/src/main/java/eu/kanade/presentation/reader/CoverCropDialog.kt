package eu.kanade.presentation.reader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import eu.kanade.presentation.components.AppBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Close
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val COVER_RATIO = 2f / 3f
private const val MAX_PREVIEW_SIDE = 4096
private const val MAX_ZOOM = 5f

/** Crop area as fractions (0..1) of the image. */
private data class CropArea(val left: Float, val top: Float, val width: Float, val height: Float)

private data class Preview(val bitmap: Bitmap?)

/**
 * Lets the user drag and pinch the page inside a 2:3 frame before setting it as cover.
 * [onConfirm] receives null if the image can't be cropped, so the whole page is used.
 */
@Composable
fun CoverCropDialog(
    imageStream: () -> InputStream,
    onConfirm: (ByteArray?) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val preview by produceState<Preview?>(initialValue = null) {
        value = withContext(Dispatchers.IO) { Preview(decodePreview(imageStream)) }
    }
    val scope = rememberCoroutineScope()
    var cropping by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var area by remember { mutableStateOf<CropArea?>(null) }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column {
                AppBar(
                    title = stringResource(MR.strings.set_as_cover),
                    navigateUp = onDismissRequest,
                    navigationIcon = MaterialSymbols.Rounded.Close,
                )

                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds(),
                    contentAlignment = Alignment.Center,
                ) {
                    val bitmap = preview?.bitmap
                    if (bitmap == null) {
                        if (preview == null) {
                            CircularProgressIndicator()
                        }
                        return@BoxWithConstraints
                    }

                    val margin = with(LocalDensity.current) { 32.dp.toPx() }
                    val frameWidth = min(
                        constraints.maxWidth - margin * 2,
                        (constraints.maxHeight - margin * 2) * COVER_RATIO,
                    )
                    val frameHeight = frameWidth / COVER_RATIO
                    // Smallest scale at which the image still fills the frame
                    val baseScale = max(frameWidth / bitmap.width, frameHeight / bitmap.height)
                    val image = remember(bitmap) { bitmap.asImageBitmap() }
                    val frameColor = MaterialTheme.colorScheme.primary

                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(frameWidth, baseScale) {
                                detectTransformGestures { centroid, pan, gestureZoom, _ ->
                                    val newZoom = (zoom * gestureZoom).coerceIn(1f, MAX_ZOOM)
                                    val focus = centroid - Offset(size.width / 2f, size.height / 2f)
                                    val moved = (offset - focus) * (newZoom / zoom) + focus + pan
                                    val maxX = max(0f, (bitmap.width * baseScale * newZoom - frameWidth) / 2)
                                    val maxY = max(0f, (bitmap.height * baseScale * newZoom - frameHeight) / 2)
                                    zoom = newZoom
                                    offset = Offset(moved.x.coerceIn(-maxX, maxX), moved.y.coerceIn(-maxY, maxY))
                                }
                            },
                    ) {
                        val scale = baseScale * zoom
                        val width = bitmap.width * scale
                        val height = bitmap.height * scale
                        val left = center.x + offset.x - width / 2
                        val top = center.y + offset.y - height / 2
                        val frameLeft = center.x - frameWidth / 2
                        val frameTop = center.y - frameHeight / 2

                        drawImage(
                            image = image,
                            dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                            dstSize = IntSize(width.roundToInt(), height.roundToInt()),
                        )

                        // Dim everything outside the frame
                        val scrim = Color.Black.copy(alpha = 0.6f)
                        drawRect(scrim, Offset.Zero, Size(size.width, frameTop))
                        drawRect(scrim, Offset(0f, frameTop + frameHeight), Size(size.width, frameTop))
                        drawRect(scrim, Offset(0f, frameTop), Size(frameLeft, frameHeight))
                        drawRect(scrim, Offset(frameLeft + frameWidth, frameTop), Size(frameLeft, frameHeight))
                        drawRect(
                            color = frameColor,
                            topLeft = Offset(frameLeft, frameTop),
                            size = Size(frameWidth, frameHeight),
                            style = Stroke(width = 2.dp.toPx()),
                        )

                        area = CropArea(
                            left = (frameLeft - left) / width,
                            top = (frameTop - top) / height,
                            width = frameWidth / width,
                            height = frameHeight / height,
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    TextButton(onClick = onDismissRequest) {
                        Text(text = stringResource(MR.strings.action_cancel))
                    }
                    Button(
                        enabled = preview != null && !cropping,
                        onClick = {
                            cropping = true
                            val selected = area
                            scope.launch {
                                val result = selected?.let {
                                    withContext(Dispatchers.IO) { cropImage(imageStream, it) }
                                }
                                onConfirm(result)
                            }
                        },
                    ) {
                        Text(text = stringResource(MR.strings.action_ok))
                    }
                }
            }
        }
    }
}

/** Decodes a downscaled copy, since very long pages are too big to draw directly. */
private fun decodePreview(imageStream: () -> InputStream): Bitmap? = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    imageStream().use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (max(bounds.outWidth, bounds.outHeight) / sample > MAX_PREVIEW_SIDE) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    imageStream().use { BitmapFactory.decodeStream(it, null, options) }
} catch (e: Exception) {
    null
}

/** Crops the selected area from the full resolution image. */
private fun cropImage(imageStream: () -> InputStream, area: CropArea): ByteArray? = try {
    @Suppress("DEPRECATION")
    val decoder = imageStream().use { BitmapRegionDecoder.newInstance(it, false) }!!
    val left = (area.left * decoder.width).roundToInt().coerceIn(0, decoder.width - 1)
    val top = (area.top * decoder.height).roundToInt().coerceIn(0, decoder.height - 1)
    val right = (left + (area.width * decoder.width).roundToInt()).coerceIn(left + 1, decoder.width)
    val bottom = (top + (area.height * decoder.height).roundToInt()).coerceIn(top + 1, decoder.height)
    val cropped = decoder.decodeRegion(Rect(left, top, right, bottom), null)
    decoder.recycle()
    ByteArrayOutputStream().use {
        cropped.compress(Bitmap.CompressFormat.JPEG, 95, it)
        it.toByteArray()
    }
} catch (e: Exception) {
    null
}
