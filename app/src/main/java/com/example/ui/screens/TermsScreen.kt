package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.JarvisPreferencesSnapshot
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

private const val TERMS_PREFS = "jarvis_terms_contact_prefs"
private const val KEY_CONTACT_PLACEHOLDER = "contact_placeholder"

/**
 * Bilingual Terms & Conditions screen with honest statements:
 * - What the app does
 * - What permissions are needed and why
 * - What stays on phone vs what leaves (Gemini only on user speech/chat)
 * - API key protection (Android Keystore AES-GCM)
 * - Honest device risk disclaimer (no zero-risk guarantee)
 * - Open-source license & GitHub repository link
 * - Editable contact placeholder (NO hardcoded phone number)
 */
@Composable
fun TermsScreen(
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences(TERMS_PREFS, Context.MODE_PRIVATE)
    }
    var contactInput by remember {
        mutableStateOf(prefs.getString(KEY_CONTACT_PLACEHOLDER, "").orEmpty())
    }
    val savedToast = stringResource(R.string.terms_contact_saved_toast)
    val repoUrl = remember {
        val raw = JarvisPreferencesSnapshot.DEFAULT_GITHUB_REPO.trim()
        if (raw.startsWith("http://") || raw.startsWith("https://")) raw
        else "https://github.com/$raw"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgObsidian)
            .statusBarsPadding()
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 700.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("terms_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.settings_back_to_hub),
                        tint = TextPrimary
                    )
                }
                Text(
                    text = stringResource(R.string.terms_title),
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary,
                    modifier = Modifier.testTag("terms_screen_title")
                )
            }

            TermsSectionCard(
                title = stringResource(R.string.terms_what_app_does_title),
                body = stringResource(R.string.terms_what_app_does_body)
            )
            TermsSectionCard(
                title = stringResource(R.string.terms_permissions_title),
                body = stringResource(R.string.terms_permissions_body)
            )
            TermsSectionCard(
                title = stringResource(R.string.terms_data_privacy_title),
                body = stringResource(R.string.terms_data_privacy_body)
            )
            TermsSectionCard(
                title = stringResource(R.string.terms_api_key_storage_title),
                body = stringResource(R.string.terms_api_key_storage_body)
            )
            TermsSectionCard(
                title = stringResource(R.string.terms_risk_disclaimer_title),
                body = stringResource(R.string.terms_risk_disclaimer_body)
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceCard, RoundedCornerShape(20.dp))
                    .border(1.dp, CyanPulse.copy(alpha = 0.2f), RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.terms_license_github_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = CyanPulse
                )
                Text(
                    text = stringResource(R.string.terms_license_github_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                OutlinedButton(
                    onClick = {
                        try {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(repoUrl)).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                            )
                        } catch (_: Exception) {
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("terms_open_github_button")
                ) {
                    Text(
                        text = stringResource(R.string.terms_open_github_button),
                        color = TextPrimary
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceCard, RoundedCornerShape(20.dp))
                    .border(1.dp, CyanPulse.copy(alpha = 0.2f), RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.terms_contact_placeholder_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = CyanPulse
                )
                Text(
                    text = stringResource(R.string.terms_contact_placeholder_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                OutlinedTextField(
                    value = contactInput,
                    onValueChange = { contactInput = it },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.terms_contact_placeholder_hint),
                            color = TextSecondary.copy(alpha = 0.65f)
                        )
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyanPulse,
                        unfocusedBorderColor = CyanPulse.copy(alpha = 0.3f),
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        cursorColor = CyanPulse
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("terms_contact_placeholder_input")
                )
                Button(
                    onClick = {
                        prefs.edit().putString(KEY_CONTACT_PLACEHOLDER, contactInput.trim()).apply()
                        onShowMessage(savedToast)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyanPulse,
                        contentColor = BgObsidian
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("terms_contact_save_button")
                ) {
                    Text(
                        text = stringResource(R.string.terms_contact_save_button),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun TermsSectionCard(
    title: String,
    body: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceCard, RoundedCornerShape(20.dp))
            .border(1.dp, CyanPulse.copy(alpha = 0.16f), RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = TextPrimary
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary
        )
    }
}
