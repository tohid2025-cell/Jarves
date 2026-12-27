package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.AssistantPersona
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.JarvisGlass
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.TextPrimary

private val MayaSwitchRose = Color(0xFFFF8AA6)

/**
 * Large central swipe/tap switch between Jarvis and Maya personas (v2.37).
 */
@Composable
fun PersonaSwipeSwitch(
    activePersona: AssistantPersona,
    jarvisLabel: String,
    mayaLabel: String,
    accessibilityDesc: String,
    onSelectPersona: (AssistantPersona) -> Unit,
    modifier: Modifier = Modifier
) {
    val isMaya = activePersona == AssistantPersona.MAYA
    val accentColor by animateColorAsState(
        targetValue = if (isMaya) MayaSwitchRose else CyanPulse,
        label = "persona_switch_accent"
    )
    var cumulativeDragPx by remember { mutableFloatStateOf(0f) }

    Surface(
        shape = RoundedCornerShape(50),
        color = SurfaceCard.copy(alpha = 0.85f),
        border = BorderStroke(1.5.dp, accentColor.copy(alpha = 0.65f)),
        modifier = modifier
            .height(58.dp)
            .semantics { contentDescription = accessibilityDesc }
            .testTag("persona_switch_row")
            .pointerInput(activePersona) {
                detectHorizontalDragGestures(
                    onDragStart = { cumulativeDragPx = 0f },
                    onHorizontalDrag = { _, dragAmount -> cumulativeDragPx += dragAmount },
                    onDragEnd = {
                        if (cumulativeDragPx > 32f && activePersona != AssistantPersona.MAYA) {
                            onSelectPersona(AssistantPersona.MAYA)
                        } else if (cumulativeDragPx < -32f && activePersona != AssistantPersona.JARVIS) {
                            onSelectPersona(AssistantPersona.JARVIS)
                        }
                        cumulativeDragPx = 0f
                    }
                )
            }
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp)
        ) {
            val halfWidth = maxWidth / 2
            val thumbOffset by animateDpAsState(
                targetValue = if (isMaya) halfWidth else 0.dp,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                ),
                label = "persona_switch_thumb"
            )

            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .width(halfWidth)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(accentColor)
            )

            Row(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .testTag("persona_jarvis")
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelectPersona(AssistantPersona.JARVIS) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = jarvisLabel,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (!isMaya) FontWeight.Bold else FontWeight.Medium,
                        color = if (!isMaya) BgObsidian else TextPrimary,
                        maxLines = 1
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .testTag("persona_maya")
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelectPersona(AssistantPersona.MAYA) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = mayaLabel,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (isMaya) FontWeight.Bold else FontWeight.Medium,
                        color = if (isMaya) BgObsidian else TextPrimary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
