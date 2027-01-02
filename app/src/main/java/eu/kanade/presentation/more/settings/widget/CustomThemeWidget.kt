package eu.kanade.presentation.more.settings.widget

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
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
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

private val HexRegex = Regex("[0-9A-Fa-f]{6}")

@Composable
internal fun CustomThemeAddDialog(
    onDismissRequest: () -> Unit,
    onSave: (String) -> Unit,
    initial: String? = null,
) {
    // Filled with the current values when editing a theme
    val parts = initial?.split("|")
    var name by remember { mutableStateOf(parts?.get(0) ?: "") }
    var main by remember { mutableStateOf(parts?.get(1) ?: "0055FF") }
    var accent by remember { mutableStateOf(parts?.get(2) ?: "FF6430") }
    val cleanName = name.replace("|", "").replace("\n", "").trim()
    val mainHex = main.trim().removePrefix("#")
    val accentHex = accent.trim().removePrefix("#")

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = {
            Text(stringResource(if (initial == null) MR.strings.theme_custom_add else MR.strings.action_edit))
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(MR.strings.name)) },
                    singleLine = true,
                )
                ColorField(main, { main = it }, stringResource(MR.strings.theme_custom_main))
                ColorField(accent, { accent = it }, stringResource(MR.strings.theme_custom_accent))
                GalleryColorPicker(onPickMain = { main = it }, onPickAccent = { accent = it })
            }
        },
        confirmButton = {
            TextButton(
                enabled = cleanName.isNotEmpty() && HexRegex.matches(mainHex) && HexRegex.matches(accentHex),
                onClick = { onSave("$cleanName|$mainHex|$accentHex") },
            ) {
                Text(stringResource(if (initial == null) MR.strings.action_add else MR.strings.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(stringResource(MR.strings.action_cancel))
            }
        },
    )
}

@Composable
private fun ColorField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
) {
    val hex = value.trim().removePrefix("#")
    var showWheel by remember { mutableStateOf(false) }
    if (showWheel) {
        ColorWheelDialog(
            initial = hex,
            title = label,
            onDismissRequest = { showWheel = false },
            onPick = {
                onValueChange(it)
                showWheel = false
            },
        )
    }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        prefix = { Text("#") },
        trailingIcon = {
            // Tap the circle to open the color wheel
            val current = if (HexRegex.matches(hex)) Color(0xFF000000L or hex.toLong(16)) else Color.Gray
            Box(Modifier.size(32.dp).background(current, CircleShape).clickable { showWheel = true })
        },
        singleLine = true,
    )
}

@Composable
internal fun CustomThemeDeleteDialog(
    name: String,
    onDismissRequest: () -> Unit,
    onDelete: () -> Unit,
    onEdit: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(name) },
        confirmButton = {
            TextButton(onClick = onEdit) {
                Text(stringResource(MR.strings.action_edit))
            }
            TextButton(onClick = onDelete) {
                Text(stringResource(MR.strings.action_delete))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(stringResource(MR.strings.action_cancel))
            }
        },
    )
}

@Composable
private fun GalleryColorPicker(
    onPickMain: (String) -> Unit,
    onPickAccent: (String) -> Unit,
) {
    val context = LocalContext.current
    val indonesian = LocalConfiguration.current.locales[0].language in listOf("in", "id")
    var uri by remember { mutableStateOf<Uri?>(null) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var showPicker by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) {
        if (it != null) {
            if (it != uri) bitmap = null
            uri = it
            showPicker = true
        }
    }

    LaunchedEffect(uri) {
        val source = uri ?: return@LaunchedEffect
        val request = ImageRequest.Builder(context).data(source).size(1600).allowHardware(false).build()
        bitmap = context.imageLoader.execute(request).image?.toBitmap()
    }

    TextButton(onClick = { picker.launch("image/*") }) {
        Text(if (indonesian) "Ambil warna dari galeri" else "Pick color from gallery")
    }

    val image = bitmap ?: return
    if (showPicker) {
        ImageColorPickerDialog(
            image = image,
            indonesian = indonesian,
            onPickMain = onPickMain,
            onPickAccent = onPickAccent,
            onDismissRequest = { showPicker = false },
        )
    }
}

/** Full screen eyedropper: drag to move the cursor, pinch to zoom, tap to jump. */
@Composable
private fun ImageColorPickerDialog(
    image: Bitmap,
    indonesian: Boolean,
    onPickMain: (String) -> Unit,
    onPickAccent: (String) -> Unit,
    onDismissRequest: () -> Unit,
) {
    var forAccent by remember { mutableStateOf(false) }
    var zoom by remember(image) { mutableFloatStateOf(1f) }
    // Cursor position in image pixels
    var cursor by remember(image) { mutableStateOf(Offset(image.width / 2f, image.height / 2f)) }
    val preview = remember(image) { image.asImageBitmap() }
    val swatches = remember(image) { dominantColors(image) }
    val color = image.getPixel(
        cursor.x.toInt().coerceIn(0, image.width - 1),
        cursor.y.toInt().coerceIn(0, image.height - 1),
    )

    fun pick(value: Int) {
        val hex = "%06X".format(value and 0xFFFFFF)
        if (forAccent) onPickAccent(hex) else onPickMain(hex)
    }

    fun scaleFor(view: Size) = minOf(view.width / image.width, view.height / image.height) * zoom

    // Centers the picture, and follows the cursor once it is bigger than the screen
    fun originFor(view: Size): Offset {
        val scale = scaleFor(view)
        fun axis(room: Float, drawn: Float, at: Float) =
            if (drawn <= room) (room - drawn) / 2 else (room / 2 - at * scale).coerceIn(room - drawn, 0f)
        return Offset(
            axis(view.width, image.width * scale, cursor.x),
            axis(view.height, image.height * scale, cursor.y),
        )
    }

    fun moveTo(target: Offset) {
        cursor = Offset(
            target.x.coerceIn(0f, image.width - 1f),
            target.y.coerceIn(0f, image.height - 1f),
        )
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.padding(MaterialTheme.padding.small),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small)) {
                    FilterChip(
                        selected = !forAccent,
                        onClick = { forAccent = false },
                        label = { Text(stringResource(MR.strings.theme_custom_main)) },
                    )
                    FilterChip(
                        selected = forAccent,
                        onClick = { forAccent = true },
                        label = { Text(stringResource(MR.strings.theme_custom_accent)) },
                    )
                }
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clipToBounds()
                        .pointerInput(image) {
                            detectTapGestures { position ->
                                val view = Size(size.width.toFloat(), size.height.toFloat())
                                moveTo((position - originFor(view)) / scaleFor(view))
                            }
                        }
                        .pointerInput(image) {
                            detectTransformGestures { _, pan, change, _ ->
                                zoom = (zoom * change).coerceIn(1f, 12f)
                                // The cursor moves with the finger without being hidden under it
                                val view = Size(size.width.toFloat(), size.height.toFloat())
                                moveTo(cursor + pan / scaleFor(view))
                            }
                        },
                ) {
                    val scale = scaleFor(size)
                    val origin = originFor(size)
                    drawImage(
                        image = preview,
                        dstOffset = IntOffset(origin.x.roundToInt(), origin.y.roundToInt()),
                        dstSize = IntSize((image.width * scale).roundToInt(), (image.height * scale).roundToInt()),
                        filterQuality = FilterQuality.None,
                    )
                    val point = origin + cursor * scale
                    val ring = 20.dp.toPx()
                    drawCircle(Color.Black, ring, point, style = Stroke(4.dp.toPx()))
                    drawCircle(Color.White, ring, point, style = Stroke(2.dp.toPx()))
                    val arm = 6.dp.toPx()
                    drawLine(Color.White, point - Offset(arm, 0f), point + Offset(arm, 0f), 1.dp.toPx())
                    drawLine(Color.White, point - Offset(0f, arm), point + Offset(0f, arm), 1.dp.toPx())
                    // Big preview bubble, above the cursor unless there is no room
                    val lift = 76.dp.toPx()
                    val bubble = point + Offset(0f, if (point.y > lift + 36.dp.toPx()) -lift else lift)
                    drawCircle(Color(color), 34.dp.toPx(), bubble)
                    drawCircle(Color.White, 34.dp.toPx(), bubble, style = Stroke(3.dp.toPx()))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small)) {
                    swatches.forEach { swatch ->
                        Box(Modifier.size(44.dp).background(Color(swatch), CircleShape).clickable { pick(swatch) })
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
                ) {
                    Box(Modifier.size(36.dp).background(Color(color), CircleShape))
                    Text(text = "#%06X".format(color and 0xFFFFFF), modifier = Modifier.weight(1f))
                    TextButton(onClick = { pick(color) }) {
                        Text(if (indonesian) "Pakai warna" else "Use color")
                    }
                    TextButton(onClick = onDismissRequest) {
                        Text(stringResource(MR.strings.action_ok))
                    }
                }
            }
        }
    }
}

/** The most common colors, skipping ones that look nearly the same. */
private fun dominantColors(image: Bitmap): List<Int> {
    val small = Bitmap.createScaledBitmap(image, 64, 64, true)
    val pixels = IntArray(64 * 64).also { small.getPixels(it, 0, 64, 0, 0, 64, 64) }
    val common = pixels.groupBy { it and 0xF0F0F0 }
        .values
        .sortedByDescending { it.size }
        .map { group -> group.first() or (0xFF shl 24) }
    val picked = mutableListOf<Int>()
    for (color in common) {
        val isNew = picked.all { other ->
            listOf(0, 8, 16).sumOf { abs(((color shr it) and 0xFF) - ((other shr it) and 0xFF)) } > 90
        }
        if (isNew) picked += color
        if (picked.size == 5) break
    }
    return picked
}

@Composable
private fun ColorWheelDialog(
    initial: String,
    title: String,
    onDismissRequest: () -> Unit,
    onPick: (String) -> Unit,
) {
    val start = remember {
        val argb = (0xFF000000L or (initial.toLongOrNull(16) ?: 0x0055FF)).toInt()
        FloatArray(3).also { android.graphics.Color.colorToHSV(argb, it) }
    }
    var hue by remember { mutableFloatStateOf(start[0]) }
    var saturation by remember { mutableFloatStateOf(start[1]) }
    var brightness by remember { mutableFloatStateOf(start[2]) }
    val color = Color.hsv(hue, saturation, brightness)
    val hex = "%06X".format(color.toArgb() and 0xFFFFFF)

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(title) },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Canvas(
                    modifier = Modifier
                        .size(240.dp)
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                val center = Offset(size.width / 2f, size.height / 2f)
                                val ringInner = size.width * 0.36f
                                // Where the finger lands decides what the whole drag changes
                                val onRing = (down.position - center).getDistance() >= ringInner
                                val half = ringInner * 0.68f

                                fun update(position: Offset) {
                                    val delta = position - center
                                    if (onRing) {
                                        val degrees = Math.toDegrees(atan2(delta.y, delta.x).toDouble()).toFloat()
                                        hue = (degrees + 360f) % 360f
                                    } else {
                                        saturation = ((delta.x + half) / (half * 2)).coerceIn(0f, 1f)
                                        brightness = 1f - ((delta.y + half) / (half * 2)).coerceIn(0f, 1f)
                                    }
                                }

                                update(down.position)
                                drag(down.id) {
                                    update(it.position)
                                    it.consume()
                                }
                            }
                        },
                ) {
                    val outer = size.width / 2
                    val inner = size.width * 0.36f
                    val middle = (outer + inner) / 2
                    val hues = (0..360 step 60).map { Color.hsv(it % 360f, 1f, 1f) }
                    drawCircle(Brush.sweepGradient(hues), radius = middle, style = Stroke(outer - inner))

                    val half = inner * 0.68f
                    val topLeft = Offset(center.x - half, center.y - half)
                    val square = Size(half * 2, half * 2)
                    val horizontal = listOf(Color.White, Color.hsv(hue, 1f, 1f))
                    drawRect(Brush.horizontalGradient(horizontal, topLeft.x, topLeft.x + half * 2), topLeft, square)
                    val vertical = listOf(Color.Transparent, Color.Black)
                    drawRect(Brush.verticalGradient(vertical, topLeft.y, topLeft.y + half * 2), topLeft, square)

                    val radians = Math.toRadians(hue.toDouble())
                    val onHue = center + Offset(cos(radians).toFloat(), sin(radians).toFloat()) * middle
                    val onSquare = topLeft + Offset(saturation * square.width, (1f - brightness) * square.height)
                    listOf(onHue, onSquare).forEach {
                        drawCircle(Color.Black, 11.dp.toPx(), it, style = Stroke(4.dp.toPx()))
                        drawCircle(Color.White, 11.dp.toPx(), it, style = Stroke(2.dp.toPx()))
                    }
                }
                Box(Modifier.size(width = 96.dp, height = 32.dp).background(color, CircleShape))
                Text("#$hex")
            }
        },
        confirmButton = {
            TextButton(onClick = { onPick(hex) }) {
                Text(stringResource(MR.strings.action_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(stringResource(MR.strings.action_cancel))
            }
        },
    )
}
