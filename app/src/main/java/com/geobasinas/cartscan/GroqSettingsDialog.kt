package com.geobasinas.cartscan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

@Composable
internal fun GroqSettingsDialog(settings: GroqSettings, onDismiss: () -> Unit, onSave: (GroqSettings) -> Unit) {
    var enabled by remember { mutableStateOf(settings.enabled) }
    var apiKey by remember { mutableStateOf(settings.apiKey) }
    var model by remember { mutableStateOf(settings.model) }
    var sendPhoto by remember { mutableStateOf(settings.sendPhoto) }
    var visible by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Settings") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Groq AI Cleanup", Modifier.weight(1f))
                    Switch(
                        checked = enabled,
                        onCheckedChange = { enabled = it },
                        modifier = Modifier.semantics { contentDescription = "Groq AI Cleanup" },
                    )
                }
                Text("When cleanup is on, scans are processed by Groq before they appear in your cart. If Groq can’t respond, the app uses on-device results.")
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Send cropped label photo", Modifier.weight(1f))
                    Switch(
                        checked = sendPhoto,
                        onCheckedChange = { sendPhoto = it },
                        enabled = enabled,
                        modifier = Modifier.semantics { contentDescription = "Send cropped label photo" },
                    )
                }
                Text("With photo sharing on, Groq receives the label inside the camera frame and uses OCR text only as a hint. Otherwise only OCR text is sent.")
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("Groq API key") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = { TextButton(onClick = { visible = !visible }) { Text(if (visible) "Hide" else "Show") } },
                    supportingText = if (enabled && apiKey.isBlank()) ({ Text("Enter a key to turn on cleanup.") }) else null,
                )
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text("Model ID") },
                    placeholder = { Text(DEFAULT_GROQ_MODEL) },
                    modifier = Modifier.fillMaxWidth(),
                    supportingText = { Text("The model must support strict Structured Outputs and, for photos, image input.") },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !enabled || apiKey.isNotBlank(),
                onClick = { onSave(GroqSettings(enabled, apiKey.trim(), model.trim().ifEmpty { DEFAULT_GROQ_MODEL }, sendPhoto)) },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
