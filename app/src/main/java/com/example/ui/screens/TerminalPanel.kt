package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.diagnostics.JarvisTerminalLog
import com.example.diagnostics.TerminalEvent
import com.example.diagnostics.TerminalFilter
import com.example.diagnostics.TerminalLogFormatter
import com.example.diagnostics.TerminalStatus
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.JarvisGlassPalette
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.refGlassCard
import com.example.ui.theme.refGlassPill
import com.example.ui.theme.springPressScale
import kotlinx.coroutines.launch

@Composable
fun TerminalPanel(
    modifier: Modifier = Modifier,
    screenName: String = "MemoryHub",
    fullScreen: Boolean = false
) {
    val context = LocalContext.current
    val events by JarvisTerminalLog.events.collectAsStateWithLifecycle()
    val currentState by JarvisTerminalLog.currentState.collectAsStateWithLifecycle()
    var selectedFilter by rememberSaveable { mutableStateOf(TerminalFilter.ALL) }

    val filteredEvents = remember(events, selectedFilter) {
        TerminalLogFormatter.filterEvents(events, selectedFilter).asReversed()
    }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val newestEventId = filteredEvents.firstOrNull()?.id ?: -1L
    var lastSeenNewestId by remember { mutableLongStateOf(newestEventId) }
    var showNewEventPill by remember { mutableStateOf(false) }
    var unseenNewCount by remember { mutableIntStateOf(0) }
    val isNearTop by remember {
        derivedStateOf { listState.firstVisibleItemIndex <= 1 }
    }

    LaunchedEffect(newestEventId) {
        if (newestEventId != lastSeenNewestId) {
            val prevId = lastSeenNewestId
            val hadPrevious = prevId != -1L
            lastSeenNewestId = newestEventId
            if (newestEventId != -1L && hadPrevious) {
                if (isNearTop) {
                    listState.animateScrollToItem(0)
                    showNewEventPill = false
                    unseenNewCount = 0
                } else {
                    val added = filteredEvents.count { it.id > prevId }.coerceAtLeast(1)
                    unseenNewCount += added
                    showNewEventPill = true
                }
            }
        }
    }
    LaunchedEffect(isNearTop) {
        if (isNearTop && (showNewEventPill || unseenNewCount > 0)) {
            showNewEventPill = false
            unseenNewCount = 0
        }
    }

    val lastFailure = remember(events) {
        events.lastOrNull {
            it.status == TerminalStatus.FAIL || it.category == com.example.diagnostics.TerminalCategory.CRASH
        }
    }

    val summaryCopiedMsg = stringResource(R.string.terminal_summary_copied)
    val fullLogCopiedMsg = stringResource(R.string.terminal_full_log_copied)
    val errorsCopiedMsg = stringResource(R.string.terminal_errors_copied)
    val refreshedMsg = stringResource(R.string.terminal_refreshed)
    val clearedMsg = stringResource(R.string.terminal_logs_cleared)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .refGlassCard(
                shape = RoundedCornerShape(22.dp),
                borderColor = JarvisGlassPalette.CardBorder,
                elevation = 0.dp
            )
            .testTag("memory_terminal_panel")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.terminal_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = JarvisGlassPalette.CyanGlow,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(JarvisGlassPalette.BadgePillFill)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.terminal_event_count_fmt, events.size),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = JarvisGlassPalette.CyanGlow,
                        maxLines = 1
                    )
                }
            }

            // One-line status: current state + last failure with stage
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x990C161E))
                    .border(
                        BorderStroke(
                            1.dp,
                            if (lastFailure != null) RoseAlert.copy(alpha = 0.55f) else EmeraldOk.copy(alpha = 0.45f)
                        ),
                        RoundedCornerShape(12.dp)
                    )
                    .testTag("terminal_status_line")
            ) {
                val failText = lastFailure?.let { ev ->
                    val stageTag = if (ev.stage.isNotBlank()) "[${ev.stage}] " else ""
                    val detail = ev.reason.ifBlank { ev.message }
                    "${ev.category.label} $stageTag: $detail"
                }
                Text(
                    text = if (failText != null) {
                        stringResource(R.string.terminal_status_with_fail_fmt, currentState, failText)
                    } else {
                        stringResource(R.string.terminal_status_ok_fmt, currentState)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = if (lastFailure != null) RoseAlert else EmeraldOk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }

            // Filter chips: All, Failures only, UI, Music, Voice, Network, Crash, Debug
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val chips = listOf(
                    TerminalFilter.ALL to stringResource(R.string.terminal_filter_all),
                    TerminalFilter.FAILURES to stringResource(R.string.terminal_filter_failures),
                    TerminalFilter.UI to stringResource(R.string.terminal_filter_ui),
                    TerminalFilter.MUSIC to stringResource(R.string.terminal_filter_music),
                    TerminalFilter.VOICE to stringResource(R.string.terminal_filter_voice),
                    TerminalFilter.NETWORK to stringResource(R.string.terminal_filter_network),
                    TerminalFilter.CRASH to stringResource(R.string.terminal_filter_crash),
                    TerminalFilter.DEBUG to stringResource(R.string.terminal_filter_debug)
                )
                chips.forEach { (filter, label) ->
                    val selected = selectedFilter == filter
                    val chipInteraction = remember { MutableInteractionSource() }
                    FilterChip(
                        selected = selected,
                        onClick = {
                            JarvisTerminalLog.recordUiTap(
                                action = "TERMINAL_FILTER_TAP",
                                screen = screenName,
                                source = "$screenName > Filter ${filter.name}",
                                detail = "filter=${filter.name}"
                            )
                            selectedFilter = filter
                        },
                        interactionSource = chipInteraction,
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(
                            1.dp,
                            if (selected) JarvisGlassPalette.ActiveCyanBorder else JarvisGlassPalette.CardBorderSoft
                        ),
                        label = { Text(label, maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color(0x66162630),
                            labelColor = TextPrimary.copy(alpha = 0.88f),
                            selectedContainerColor = JarvisGlassPalette.ActiveCyanFill,
                            selectedLabelColor = JarvisGlassPalette.CyanGlow
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .springPressScale(chipInteraction, 0.94f)
                            .testTag("terminal_filter_${filter.name.lowercase()}")
                    )
                }
            }

            // Live scrollable monospace log viewport (deep obsidian glass box)
            val viewportMod = if (fullScreen) {
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .heightIn(min = 160.dp)
            } else {
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 104.dp, max = 216.dp)
            }
            Box(
                modifier = viewportMod
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xE6080E14))
                    .border(BorderStroke(1.dp, JarvisGlassPalette.CardBorderSoft), RoundedCornerShape(14.dp))
            ) {
                if (filteredEvents.isEmpty()) {
                    Text(
                        text = stringResource(R.string.terminal_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        modifier = Modifier.padding(12.dp)
                    )
                } else {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .testTag("terminal_events_list"),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(filteredEvents, key = { it.id }) { event ->
                                TerminalLogRow(event = event)
                            }
                        }
                        if (showNewEventPill && !isNearTop) {
                            Surface(
                                onClick = {
                                    showNewEventPill = false
                                    unseenNewCount = 0
                                    coroutineScope.launch {
                                        listState.animateScrollToItem(0)
                                    }
                                },
                                shape = RoundedCornerShape(999.dp),
                                color = CyanPulse,
                                shadowElevation = 4.dp,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 8.dp)
                                    .minimumInteractiveComponentSize()
                                    .testTag("terminal_new_event_pill")
                            ) {
                                val label = if (unseenNewCount > 0) {
                                    "↑ ${stringResource(R.string.terminal_new_events)} ($unseenNewCount)"
                                } else {
                                    "↑ ${stringResource(R.string.terminal_new_events)}"
                                }
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = BgObsidian,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Action pills: Copy Summary, Copy Full Log, Refresh, Copy Errors, Clear Logs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val copySummaryInteraction = remember { MutableInteractionSource() }
                Surface(
                    onClick = {
                        JarvisTerminalLog.recordUiTap(
                            action = "TERMINAL_COPY_SUMMARY",
                            screen = screenName,
                            source = "$screenName > Copy Summary"
                        )
                        copyText(context, "Jarvis Terminal Summary", JarvisTerminalLog.buildSummary())
                        Toast.makeText(context, summaryCopiedMsg, Toast.LENGTH_SHORT).show()
                    },
                    interactionSource = copySummaryInteraction,
                    shape = RoundedCornerShape(999.dp),
                    color = Color.Transparent,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .springPressScale(copySummaryInteraction, 0.94f)
                        .refGlassPill(
                            shape = RoundedCornerShape(999.dp),
                            borderColor = JarvisGlassPalette.PillBorder,
                            elevation = 0.dp
                        )
                        .testTag("terminal_copy_summary_button")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.terminal_copy_summary),
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary,
                            maxLines = 1
                        )
                    }
                }

                val copyFullInteraction = remember { MutableInteractionSource() }
                Surface(
                    onClick = {
                        JarvisTerminalLog.recordUiTap(
                            action = "TERMINAL_COPY_FULL",
                            screen = screenName,
                            source = "$screenName > Copy Full Log"
                        )
                        copyText(context, "Jarvis Terminal Log", JarvisTerminalLog.buildFullLog())
                        Toast.makeText(context, fullLogCopiedMsg, Toast.LENGTH_SHORT).show()
                    },
                    interactionSource = copyFullInteraction,
                    shape = RoundedCornerShape(999.dp),
                    color = Color.Transparent,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .springPressScale(copyFullInteraction, 0.94f)
                        .refGlassPill(
                            shape = RoundedCornerShape(999.dp),
                            borderColor = JarvisGlassPalette.ActiveCyanBorder,
                            elevation = 0.dp
                        )
                        .testTag("terminal_copy_full_button")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.terminal_copy_full),
                            style = MaterialTheme.typography.labelLarge,
                            color = JarvisGlassPalette.CyanGlow,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }

                val refreshInteraction = remember { MutableInteractionSource() }
                Surface(
                    onClick = {
                        JarvisTerminalLog.recordUiTap(
                            action = "TERMINAL_REFRESH",
                            screen = screenName,
                            source = "$screenName > Refresh"
                        )
                        showNewEventPill = false
                        unseenNewCount = 0
                        coroutineScope.launch {
                            listState.animateScrollToItem(0)
                        }
                        Toast.makeText(context, refreshedMsg, Toast.LENGTH_SHORT).show()
                    },
                    interactionSource = refreshInteraction,
                    shape = RoundedCornerShape(999.dp),
                    color = Color.Transparent,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 48.dp)
                        .springPressScale(refreshInteraction, 0.92f)
                        .refGlassPill(
                            shape = RoundedCornerShape(999.dp),
                            borderColor = JarvisGlassPalette.PillBorder,
                            elevation = 0.dp
                        )
                        .testTag("terminal_refresh_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.terminal_refresh),
                            tint = JarvisGlassPalette.CyanGlow,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.terminal_refresh),
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary,
                            maxLines = 1
                        )
                    }
                }

                val copyErrorsInteraction = remember { MutableInteractionSource() }
                Surface(
                    onClick = {
                        JarvisTerminalLog.recordUiTap(
                            action = "TERMINAL_COPY_ERRORS",
                            screen = screenName,
                            source = "$screenName > Copy Errors"
                        )
                        copyText(context, "Jarvis Errors", JarvisTerminalLog.buildErrorsSummary())
                        Toast.makeText(context, errorsCopiedMsg, Toast.LENGTH_SHORT).show()
                    },
                    interactionSource = copyErrorsInteraction,
                    shape = RoundedCornerShape(999.dp),
                    color = Color.Transparent,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .springPressScale(copyErrorsInteraction, 0.94f)
                        .refGlassPill(
                            shape = RoundedCornerShape(999.dp),
                            borderColor = AmberWarn.copy(alpha = 0.55f),
                            elevation = 0.dp
                        )
                        .testTag("terminal_copy_errors_button")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.terminal_copy_errors),
                            style = MaterialTheme.typography.labelLarge,
                            color = AmberWarn,
                            maxLines = 1
                        )
                    }
                }

                val clearInteraction = remember { MutableInteractionSource() }
                Surface(
                    onClick = {
                        JarvisTerminalLog.clear()
                        JarvisTerminalLog.recordUiTap(
                            action = "TERMINAL_CLEAR_LOGS",
                            screen = screenName,
                            source = "$screenName > Clear Logs"
                        )
                        Toast.makeText(context, clearedMsg, Toast.LENGTH_SHORT).show()
                    },
                    interactionSource = clearInteraction,
                    shape = RoundedCornerShape(999.dp),
                    color = Color.Transparent,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .springPressScale(clearInteraction, 0.94f)
                        .refGlassPill(
                            shape = RoundedCornerShape(999.dp),
                            borderColor = RoseAlert.copy(alpha = 0.50f),
                            elevation = 0.dp
                        )
                        .testTag("terminal_clear_button")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.terminal_clear_logs),
                            style = MaterialTheme.typography.labelLarge,
                            color = RoseAlert,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TerminalLogRow(event: TerminalEvent) {
    val badgeColor = when (event.status) {
        TerminalStatus.OK -> EmeraldOk
        TerminalStatus.WARN -> AmberWarn
        TerminalStatus.FAIL -> RoseAlert
        TerminalStatus.DEBUG -> TextSecondary
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = TerminalLogFormatter.formatTime(event.timestampMillis),
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                color = TextMuted
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = event.category.label,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                color = CyanPulse
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = event.status.label,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = badgeColor
            )
            if (event.stage.isNotBlank()) {
                Spacer(Modifier.width(5.dp))
                Text(
                    text = event.stage,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                    color = AmberWarn,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        val body = buildString {
            append(event.message)
            if (event.screen.isNotBlank() && !event.message.contains(event.screen)) {
                append(" [${event.screen}]")
            }
            event.retryNumber?.let { append(" [retry=$it]") }
            event.httpStatusOrCloseCode?.let { append(" [code=$it]") }
            if (event.status == TerminalStatus.FAIL) {
                if (event.exceptionClass.isNotBlank()) append(" (${event.exceptionClass})")
                if (event.reason.isNotBlank() && !event.message.contains(event.reason, ignoreCase = true)) {
                    append(": ${event.reason}")
                }
                if (event.appFrames.isNotBlank()) {
                    append(" @ ${event.appFrames}")
                }
            }
        }
        Text(
            text = body,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontFamily = FontFamily.Monospace,
            color = when {
                event.status == TerminalStatus.FAIL -> RoseAlert
                event.status == TerminalStatus.DEBUG -> TextSecondary
                else -> TextPrimary
            },
            maxLines = 4,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
    }
}

private fun copyText(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
