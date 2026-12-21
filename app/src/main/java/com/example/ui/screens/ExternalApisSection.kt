package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.ExternalApiConfig
import com.example.i18n.AppStrings
import com.example.model.AppLanguage
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.JarvisGlass
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceNavy
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.glassPanel

@Composable
fun ExternalApisSectionCard(
    language: AppLanguage,
    apis: List<ExternalApiConfig>,
    keyMasks: Map<String, String>,
    onAddOrUpdateApi: (name: String, purpose: String, baseUrl: String, apiKey: String) -> Unit,
    onToggleApiEnabled: (String, Boolean) -> Unit,
    onDeleteApi: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = AppStrings.forLanguage(language)
    var showAddDialog by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<ExternalApiConfig?>(null) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .glassPanel(shape = RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = AppStrings.get(language, R.string.str_external_apis_section),
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary
        )
        Text(
            text = AppStrings.get(language, R.string.str_external_apis_desc),
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )

        OutlinedButton(
            onClick = { showAddDialog = true },
            modifier = Modifier.testTag("add_external_api_button")
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = CyanPulse)
            Spacer(Modifier.width(4.dp))
            Text(AppStrings.get(language, R.string.str_external_api_add_button), color = TextPrimary)
        }

        if (apis.isEmpty()) {
            Text(
                text = AppStrings.get(language, R.string.str_external_api_empty),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
        } else {
            apis.forEach { api ->
                val mask = keyMasks[api.id].orEmpty()
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SurfaceCard.copy(alpha = 0.55f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, JarvisGlass.BorderLight),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(api.name, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                            if (api.purpose.isNotBlank()) {
                                Text(api.purpose, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            }
                            Text(
                                text = if (mask.isNotBlank()) {
                                    "${AppStrings.get(language, R.string.str_external_api_key_saved)} ($mask)"
                                } else {
                                    AppStrings.get(language, R.string.str_external_api_key_none)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (mask.isNotBlank()) EmeraldOk else TextMuted
                            )
                        }
                        Switch(
                            checked = api.enabled,
                            onCheckedChange = { onToggleApiEnabled(api.id, it) }
                        )
                        IconButton(
                            onClick = { pendingDelete = api },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = strings.delete, tint = RoseAlert)
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var purpose by remember { mutableStateOf("") }
        var baseUrl by remember { mutableStateOf("") }
        var apiKey by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = SurfaceNavy,
            title = { Text(AppStrings.get(language, R.string.str_external_api_add_button), color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(AppStrings.get(language, R.string.str_external_api_name_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = purpose,
                        onValueChange = { purpose = it },
                        label = { Text(AppStrings.get(language, R.string.str_external_api_purpose_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        label = { Text(AppStrings.get(language, R.string.str_external_api_url_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text(AppStrings.get(language, R.string.str_external_api_key_label)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddOrUpdateApi(name, purpose, baseUrl, apiKey)
                        showAddDialog = false
                    },
                    enabled = name.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = CyanPulse, contentColor = BgObsidian)
                ) {
                    Text(strings.save)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text(strings.cancel, color = TextSecondary)
                }
            }
        )
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = SurfaceNavy,
            title = { Text(AppStrings.get(language, R.string.str_list_delete_confirm_title), color = TextPrimary) },
            text = { Text(target.name, color = TextSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteApi(target.id)
                        pendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoseAlert, contentColor = BgObsidian)
                ) {
                    Text(strings.delete)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(strings.cancel, color = TextSecondary)
                }
            }
        )
    }
}
