package eu.kanade.presentation.more.settings.widget

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.domain.ui.model.AppTheme
import tachiyomi.presentation.core.util.collectAsState

// Format satu tema: nama|RRGGBB|RRGGBB, satu tema per baris
private val HexRegex = Regex("[0-9A-Fa-f]{6}")

private fun hexColor(hex: String) = Color(0xFF000000L or hex.toLong(16))

@Composable
internal fun CustomThemeWidget(uiPreferences: UiPreferences) {
    val saved by uiPreferences.customThemes.collectAsState()
    val active by uiPreferences.customThemeActive.collectAsState()
    val appTheme by uiPreferences.appTheme.collectAsState()
    val themes = saved.lines().filter { it.split("|").size == 3 }
    var showDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
        themes.forEach { theme ->
            val (name, main, accent) = theme.split("|")
            val select = {
                uiPreferences.customThemeActive.set(theme)
                uiPreferences.appTheme.set(AppTheme.CUSTOM)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = select),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RadioButton(
                    selected = appTheme == AppTheme.CUSTOM && active == theme,
                    onClick = select,
                )
                Box(Modifier.size(20.dp).background(hexColor(main), CircleShape))
                Box(Modifier.size(20.dp).background(hexColor(accent), CircleShape))
                Text(text = name, modifier = Modifier.weight(1f))
                TextButton(
                    onClick = {
                        uiPreferences.customThemes.set((themes - theme).joinToString("\n"))
                        if (active == theme) uiPreferences.appTheme.set(AppTheme.DEFAULT)
                    },
                ) {
                    Text("Hapus")
                }
            }
        }
        TextButton(onClick = { showDialog = true }) {
            Text("+ Tambah tema")
        }
    }

    if (showDialog) {
        var name by remember { mutableStateOf("") }
        var main by remember { mutableStateOf("0055FF") }
        var accent by remember { mutableStateOf("FF6430") }
        val mainHex = main.trim().removePrefix("#")
        val accentHex = accent.trim().removePrefix("#")
        val cleanName = name.replace("|", "").replace("\n", "").trim()

        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text("Tema baru") },
            text = {
                Column {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama") })
                    OutlinedTextField(value = main, onValueChange = { main = it }, label = { Text("Warna utama") })
                    OutlinedTextField(value = accent, onValueChange = { accent = it }, label = { Text("Warna aksen") })
                }
            },
            confirmButton = {
                TextButton(
                    enabled = cleanName.isNotEmpty() &&
                        HexRegex.matches(mainHex) &&
                        HexRegex.matches(accentHex),
                    onClick = {
                        val theme = "$cleanName|$mainHex|$accentHex"
                        uiPreferences.customThemes.set((themes - theme + theme).joinToString("\n"))
                        uiPreferences.customThemeActive.set(theme)
                        uiPreferences.appTheme.set(AppTheme.CUSTOM)
                        showDialog = false
                    },
                ) {
                    Text("Simpan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) {
                    Text("Batal")
                }
            },
        )
    }
}
