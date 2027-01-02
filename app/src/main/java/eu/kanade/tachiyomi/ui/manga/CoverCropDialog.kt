package eu.kanade.tachiyomi.ui.manga

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val COVER_RATIO = 1.5f

/** Lets the user move and zoom a picture inside a 2:3 frame before it becomes the cover. */
@Composable
fun CoverCropDialog(
    uri: Uri,
    onDismissRequest: () -> Unit,
    onCropped: (Uri) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val bitmap by produceState<Bitmap?>(initialValue = null, uri) {
        val request = ImageRequest.Builder(context)
            .data(uri)
            .size(2048)
            .allowHardware(false)
            .build()
        val image = context.imageLoader.execute(request).image
        if (image == null) onDismissRequest() else value = image.toBitmap()
    }

    var area by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    // Frame size and the smallest scale at which the picture still covers it
    fun frame(): Size {
        val width = min(area.width * 0.85f, area.height * 0.9f / COVER_RATIO)
        return Size(width, width * COVER_RATIO)
    }
    fun scale(image: Bitmap) = max(frame().width / image.width, frame().height / image.height) * zoom

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(modifier = Modifier.fillMaxSize().background(Color.Black).systemBarsPadding()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds()
                    .onSizeChanged { area = it }
                    .pointerInput(bitmap) {
                        val image = bitmap ?: return@pointerInput
                        detectTransformGestures { _, pan, gestureZoom, _ ->
                            zoom = (zoom * gestureZoom).coerceIn(1f, 5f)
                            val maxX = ((image.width * scale(image) - frame().width) / 2).coerceAtLeast(0f)
                            val maxY = ((image.height * scale(image) - frame().height) / 2).coerceAtLeast(0f)
                            offset = Offset(
                                (offset.x + pan.x).coerceIn(-maxX, maxX),
                                (offset.y + pan.y).coerceIn(-maxY, maxY),
                            )
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                val image = bitmap
                if (image == null) {
                    CircularProgressIndicator()
                } else {
                    val preview = remember(image) { image.asImageBitmap() }
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val s = scale(image)
                        val drawn = IntSize((image.width * s).roundToInt(), (image.height * s).roundToInt())
                        drawImage(
                            image = preview,
                            dstOffset = IntOffset(
                                (center.x - drawn.width / 2 + offset.x).roundToInt(),
                                (center.y - drawn.height / 2 + offset.y).roundToInt(),
                            ),
                            dstSize = drawn,
                        )
                        val box = frame()
                        val left = center.x - box.width / 2
                        val top = center.y - box.height / 2
                        val dim = Color.Black.copy(alpha = 0.65f)
                        drawRect(dim, Offset.Zero, Size(size.width, top))
                        drawRect(dim, Offset(0f, top + box.height), Size(size.width, size.height - top - box.height))
                        drawRect(dim, Offset(0f, top), Size(left, box.height))
                        drawRect(dim, Offset(left + box.width, top), Size(size.width - left - box.width, box.height))
                        drawRect(Color.White, Offset(left, top), box, style = Stroke(2.dp.toPx()))
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TextButton(onClick = onDismissRequest) {
                    Text(text = stringResource(MR.strings.action_cancel))
                }
                TextButton(
                    enabled = bitmap != null,
                    onClick = {
                        val image = bitmap ?: return@TextButton
                        val s = scale(image)
                        val box = frame()
                        val width = (box.width / s).roundToInt().coerceIn(1, image.width)
                        val height = (box.height / s).roundToInt().coerceIn(1, image.height)
                        val x = (((image.width * s - box.width) / 2 - offset.x) / s).roundToInt()
                            .coerceIn(0, image.width - width)
                        val y = (((image.height * s - box.height) / 2 - offset.y) / s).roundToInt()
                            .coerceIn(0, image.height - height)
                        scope.launch {
                            val file = withContext(Dispatchers.IO) {
                                File(context.cacheDir, "cover_crop.png").also { target ->
                                    target.outputStream().use {
                                        Bitmap.createBitmap(image, x, y, width, height)
                                            .compress(Bitmap.CompressFormat.PNG, 100, it)
                                    }
                                }
                            }
                            onCropped(Uri.fromFile(file))
                        }
                    },
                ) {
                    Text(text = stringResource(MR.strings.action_save))
                }
            }
        }
    }
}
