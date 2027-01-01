package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.remember
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.diagnostics.JarvisTerminalLog
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.springPressScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow

/**
 * Full-screen live Terminal accessible directly from the always-visible top-corner button
 * on the Home screen (including during live voice sessions).
 */
@Composable
fun TerminalScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler {
        JarvisTerminalLog.recordUiTap(
            action = "TERMINAL_BACK",
            screen = "Terminal",
            source = "Terminal > System Back"
        )
        onBack()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(BgObsidian)
            .testTag("terminal_screen_root"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val backInteraction = remember { MutableInteractionSource() }
                IconButton(
                    onClick = {
                        JarvisTerminalLog.recordUiTap(
                            action = "TERMINAL_BACK",
                            screen = "Terminal",
                            source = "Terminal > Back Button"
                        )
                        onBack()
                    },
                    interactionSource = backInteraction,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .springPressScale(backInteraction, 0.90f)
                        .testTag("terminal_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = stringResource(R.string.memory_hub_back_home),
                        tint = TextPrimary,
                        modifier = Modifier.size(30.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.terminal_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            TerminalPanel(
                screenName = "Terminal",
                fullScreen = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}
