package eu.kanade.presentation.theme

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import java.io.File

private const val FONT_DIR = "fonts"

fun customTypography(context: Context, fileName: String): Typography? {
    if (fileName.isEmpty()) return null
    val file = File(context.filesDir, "$FONT_DIR/$fileName")
    if (!isValidFont(file)) return null
    val family = FontFamily(Font(file))
    return Typography().run {
        copy(
            displayLarge = displayLarge.copy(fontFamily = family),
            displayMedium = displayMedium.copy(fontFamily = family),
            displaySmall = displaySmall.copy(fontFamily = family),
            headlineLarge = headlineLarge.copy(fontFamily = family),
            headlineMedium = headlineMedium.copy(fontFamily = family),
            headlineSmall = headlineSmall.copy(fontFamily = family),
            titleLarge = titleLarge.copy(fontFamily = family),
            titleMedium = titleMedium.copy(fontFamily = family),
            titleSmall = titleSmall.copy(fontFamily = family),
            bodyLarge = bodyLarge.copy(fontFamily = family),
            bodyMedium = bodyMedium.copy(fontFamily = family),
            bodySmall = bodySmall.copy(fontFamily = family),
            labelLarge = labelLarge.copy(fontFamily = family),
            labelMedium = labelMedium.copy(fontFamily = family),
            labelSmall = labelSmall.copy(fontFamily = family),
        )
    }
}

/** Menyalin font ke penyimpanan app. Mengembalikan (nama file, nama tampilan), atau null jika tidak valid. */
fun importCustomFont(context: Context, uri: Uri): Pair<String, String>? {
    val name = context.contentResolver
        .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }
        ?: return null
    val extension = name.substringAfterLast('.', "").lowercase()
    if (extension != "ttf" && extension != "otf") return null

    val dir = File(context.filesDir, FONT_DIR).apply { mkdirs() }
    // Nama unik supaya tema langsung diperbarui saat font diganti
    // Nama asli ikut disimpan di nama file supaya tiap font bisa dikenali di daftar
    val savedName = name.substringBeforeLast('.').replace('/', '_').take(60) + ".$extension"
    val target = File(dir, "${System.currentTimeMillis()}__$savedName")
    val copied = runCatching {
        context.contentResolver.openInputStream(uri)!!.use { input ->
            target.outputStream().use { input.copyTo(it) }
        }
    }.isSuccess
    if (!copied || !isValidFont(target)) {
        target.delete()
        return null
    }
    // Hanya salinan lama dari font yang sama yang dihapus
    dir.listFiles()?.filter { it != target && it.name.endsWith("__$savedName") }?.forEach { it.delete() }
    return target.name to name
}

fun deleteCustomFont(context: Context) {
    File(context.filesDir, FONT_DIR).deleteRecursively()
}

private fun isValidFont(file: File): Boolean =
    file.isFile && runCatching { Typeface.Builder(file).build() }.getOrNull() != null
