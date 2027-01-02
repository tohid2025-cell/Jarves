package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.BuildConfig
import com.example.R
import com.example.diagnostics.IssueReportBuilder
import com.example.diagnostics.JarvisTerminalLog
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

/**
 * Preview-first, user-consented "Report an issue" dialog.
 * Shows the exact text that will be shared and opens Intent.ACTION_SEND ONLY after Confirm.
 */
@Composable
fun IssueReportDialog(
    onDismiss: () -> Unit,
    onMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    var description by remember { mutableStateOf("") }
    val eventsSnapshot = remember { JarvisTerminalLog.events.value }
    val preview = remember(description, eventsSnapshot) {
        IssueReportBuilder.buildPreview(
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            events = eventsSnapshot,
            userDescription = description
        )
    }
    val sentToast = stringResource(R.string.report_issue_sent_toast)
    val reportTitle = stringResource(R.string.report_issue_title)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = SurfaceCard,
            tonalElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .border(1.dp, CyanPulse.copy(alpha = 0.35f), RoundedCornerShape(24.dp))
                .testTag("issue_report_dialog")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = reportTitle,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.report_issue_desc_hint),
                            color = TextSecondary.copy(alpha = 0.7f)
                        )
                    },
                    minLines = 2,
                    maxLines = 4,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyanPulse,
                        unfocusedBorderColor = CyanPulse.copy(alpha = 0.3f),
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        cursorColor = CyanPulse
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("issue_report_desc_input")
                )

                Text(
                    text = stringResource(R.string.report_issue_preview_title),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = CyanPulse
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SurfaceElevated, RoundedCornerShape(14.dp))
                        .border(1.dp, CyanPulse.copy(alpha = 0.18f), RoundedCornerShape(14.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        text = preview.toShareText(),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = TextPrimary,
                        modifier = Modifier.testTag("issue_report_preview_text")
                    )
                }

                Text(
                    text = stringResource(R.string.report_issue_privacy_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                Spacer(Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("issue_report_cancel_button")
                    ) {
                        Text(
                            text = stringResource(R.string.report_issue_cancel),
                            color = TextSecondary
                        )
                    }
                    Button(
                        onClick = {
                            IssueReportBuilder.logReportConfirmed(
                                errorBucketCount = preview.errorSummaryLines.size,
                                hasUserDescription = preview.userDescription.isNotBlank()
                            )
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, reportTitle)
                                putExtra(Intent.EXTRA_TEXT, preview.toShareText())
                            }
                            try {
                                val chooser = Intent.createChooser(shareIntent, reportTitle).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(chooser)
                                onMessage(sentToast)
                            } catch (_: Exception) {
                            }
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanPulse,
                            contentColor = BgObsidian
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("issue_report_confirm_button")
                    ) {
                        Text(
                            text = stringResource(R.string.report_issue_confirm_send),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}
