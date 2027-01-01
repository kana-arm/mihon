package eu.kanade.presentation.more.settings.widget

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

private val HexRegex = Regex("[0-9A-Fa-f]{6}")

@Composable
internal fun CustomThemeAddDialog(
    onDismissRequest: () -> Unit,
    onSave: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var main by remember { mutableStateOf("0055FF") }
    var accent by remember { mutableStateOf("FF6430") }
    val cleanName = name.replace("|", "").replace("\n", "").trim()
    val mainHex = main.trim().removePrefix("#")
    val accentHex = accent.trim().removePrefix("#")

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(MR.strings.theme_custom_add)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(MR.strings.name)) },
                    singleLine = true,
                )
                ColorField(main, { main = it }, stringResource(MR.strings.theme_custom_main))
                ColorField(accent, { accent = it }, stringResource(MR.strings.theme_custom_accent))
            }
        },
        confirmButton = {
            TextButton(
                enabled = cleanName.isNotEmpty() && HexRegex.matches(mainHex) && HexRegex.matches(accentHex),
                onClick = { onSave("$cleanName|$mainHex|$accentHex") },
            ) {
                Text(stringResource(MR.strings.action_add))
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
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        prefix = { Text("#") },
        trailingIcon = {
            if (HexRegex.matches(hex)) {
                Box(Modifier.size(24.dp).background(Color(0xFF000000L or hex.toLong(16)), CircleShape))
            }
        },
        singleLine = true,
    )
}

@Composable
internal fun CustomThemeDeleteDialog(
    name: String,
    onDismissRequest: () -> Unit,
    onDelete: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(MR.strings.action_delete)) },
        text = { Text(name) },
        confirmButton = {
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
