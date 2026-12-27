package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import com.example.ui.theme.JarvisIcons
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.i18n.AppStrings
import com.example.ui.JarvisUiState
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.JarvisGlass
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.glassPanel
import kotlinx.coroutines.launch

private data class GuideStep(
    val title: String,
    val description: String,
    val imageRes: Int,
    val imageDescription: String
)

@Composable
fun GuideScreen(
    uiState: JarvisUiState,
    onOpenSettings: () -> Unit,
    onOpenTalk: () -> Unit,
    onBack: () -> Unit = onOpenTalk,
    modifier: Modifier = Modifier
) {
    val strings = AppStrings.forLanguage(uiState.language)
    val steps = listOf(
        GuideStep(
            title = strings.step1Title,
            description = strings.step1Desc,
            imageRes = R.drawable.img_guide_api_key,
            imageDescription = strings.step1Title
        ),
        GuideStep(
            title = strings.step2Title,
            description = strings.step2Desc,
            imageRes = R.drawable.img_guide_voice_mic,
            imageDescription = strings.step2Title
        ),
        GuideStep(
            title = strings.step3Title,
            description = strings.step3Desc,
            imageRes = R.drawable.img_guide_memory_sync,
            imageDescription = strings.step3Title
        )
    )

    val pagerState = rememberPagerState(pageCount = { steps.size })
    val scope = rememberCoroutineScope()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(BgObsidian),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 700.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("guide_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = androidx.compose.ui.res.stringResource(R.string.memory_hub_back_home),
                        tint = TextPrimary
                    )
                }
                Text(
                    text = strings.guideTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = strings.guideSubtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )

            Spacer(Modifier.height(14.dp))

            // Quick step selector pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                steps.forEachIndexed { index, _ ->
                    val selected = pagerState.currentPage == index
                    Surface(
                        onClick = {
                            scope.launch { pagerState.animateScrollToPage(index) }
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) CyanPulse else SurfaceCard,
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            if (selected) CyanPulse else BorderSubtle
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("guide_step_tab_$index")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "${index + 1} / 3",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) BgObsidian else TextPrimary
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            HorizontalPager(
                state = pagerState,
                pageSpacing = 12.dp,
                modifier = Modifier.fillMaxWidth()
            ) { page ->
                val step = steps[page]
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                    border = null,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanel(
                            shape = RoundedCornerShape(22.dp),
                            borderColor = JarvisGlass.BorderLight,
                            tint = SurfaceCard.copy(alpha = 0.25f),
                            elevation = 10.dp
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.74f)
                                .aspectRatio(3f / 4f)
                                .clip(RoundedCornerShape(18.dp))
                                .background(SurfaceElevated)
                                .border(1.dp, CyanPulse.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                        ) {
                            Image(
                                painter = painterResource(id = step.imageRes),
                                contentDescription = step.imageDescription,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        Spacer(Modifier.height(16.dp))

                        Text(
                            text = step.title,
                            style = MaterialTheme.typography.titleLarge,
                            color = CyanPulse,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = step.description,
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextPrimary,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Page indicator dots
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(steps.size) { idx ->
                    val active = pagerState.currentPage == idx
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .size(if (active) 10.dp else 8.dp)
                            .clip(CircleShape)
                            .background(if (active) CyanPulse else BorderSubtle)
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            // Big CTA Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onOpenSettings,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyanPulse,
                        contentColor = BgObsidian
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .testTag("guide_open_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(strings.openSettings)
                }

                OutlinedButton(
                    onClick = onOpenTalk,
                    border = androidx.compose.foundation.BorderStroke(1.dp, CyanPulse),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .testTag("guide_start_talking_button")
                ) {
                    Icon(
                        imageVector = JarvisIcons.Mic,
                        contentDescription = null,
                        tint = CyanPulse,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(strings.navTalk, color = TextPrimary)
                }
            }

            Spacer(Modifier.height(20.dp))

            val currentFeatures = listOf(
                strings.featureCurrent1,
                strings.featureCurrent2,
                strings.featureCurrent3,
                strings.featureCurrent4,
                strings.featureCurrent5,
                strings.featureCurrent6,
                strings.featureCurrent7,
                strings.featureCurrent8,
                strings.featureCurrent9,
                strings.featureCurrent10
            )
            val plannedFeatures = listOf(
                strings.featurePlanned1,
                strings.featurePlanned2,
                strings.featurePlanned3,
                strings.featurePlanned4
            )

            Card(
                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                border = null,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .glassPanel(
                        shape = RoundedCornerShape(20.dp),
                        borderColor = CyanPulse.copy(alpha = 0.42f),
                        tint = CyanPulse.copy(alpha = 0.08f),
                        elevation = 10.dp
                    )
                    .testTag("current_features_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = strings.featuresCurrentTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = CyanPulse
                    )
                    Text(
                        text = strings.featuresCurrentSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    currentFeatures.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = JarvisIcons.AutoAwesome,
                                contentDescription = null,
                                tint = CyanPulse,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(18.dp)
                            )
                            Text(
                                text = item,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Card(
                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                border = null,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .glassPanel(
                        shape = RoundedCornerShape(20.dp),
                        borderColor = JarvisGlass.BorderLight,
                        tint = SurfaceCard.copy(alpha = 0.22f),
                        elevation = 8.dp
                    )
                    .testTag("planned_features_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.featuresPlannedTitle,
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = SurfaceElevated,
                            border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle)
                        ) {
                            Text(
                                text = strings.featuresPlannedBadge,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    plannedFeatures.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = JarvisIcons.ChevronRight,
                                contentDescription = null,
                                tint = TextSecondary,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(18.dp)
                            )
                            Text(
                                text = item,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}
