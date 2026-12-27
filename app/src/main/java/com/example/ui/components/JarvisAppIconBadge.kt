package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AppIconChoice
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.CyanDeep
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.JarvisIcons
import com.example.ui.theme.SkyAccent
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.VioletAccent

/**
 * Renders the selectable Jarvis header app icon across 4 clean styles.
 */
@Composable
fun JarvisAppIconBadge(
    choice: AppIconChoice,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp
) {
    when (choice) {
        AppIconChoice.CLASSIC -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(Brush.radialGradient(listOf(CyanPulse, CyanDeep, SurfaceCard)))
                    .border(1.5.dp, CyanPulse.copy(alpha = 0.85f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = JarvisIcons.AutoAwesome,
                    contentDescription = contentDescription,
                    tint = BgObsidian,
                    modifier = Modifier.size(size * 0.54f)
                )
            }
        }

        AppIconChoice.HOLOGRAM -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(RoundedCornerShape(size * 0.30f))
                    .border(1.5.dp, CyanPulse.copy(alpha = 0.80f), RoundedCornerShape(size * 0.30f)),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_jarvis_icon),
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        AppIconChoice.ORBIT -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(VioletAccent.copy(alpha = 0.85f), CyanDeep, BgObsidian)
                        )
                    )
                    .border(1.5.dp, SkyAccent.copy(alpha = 0.85f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val r = this.size.minDimension / 2f
                    val c = Offset(this.size.width / 2f, this.size.height / 2f)
                    drawCircle(
                        color = CyanPulse.copy(alpha = 0.9f),
                        radius = r * 0.56f,
                        center = c,
                        style = Stroke(width = 2.dp.toPx())
                    )
                    drawCircle(
                        color = Color.White,
                        radius = r * 0.22f,
                        center = c
                    )
                    drawCircle(
                        color = VioletAccent,
                        radius = r * 0.13f,
                        center = Offset(c.x + r * 0.50f, c.y - r * 0.25f)
                    )
                }
            }
        }

        AppIconChoice.MINIMAL -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(RoundedCornerShape(size * 0.28f))
                    .background(SurfaceElevated)
                    .border(1.5.dp, CyanPulse.copy(alpha = 0.72f), RoundedCornerShape(size * 0.28f)),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = this.size.width
                    val h = this.size.height
                    val path = Path().apply {
                        moveTo(w * 0.5f, h * 0.20f)
                        lineTo(w * 0.80f, h * 0.5f)
                        lineTo(w * 0.5f, h * 0.80f)
                        lineTo(w * 0.20f, h * 0.5f)
                        close()
                    }
                    drawPath(
                        path = path,
                        brush = Brush.linearGradient(listOf(CyanPulse, SkyAccent))
                    )
                    drawCircle(
                        color = BgObsidian,
                        radius = w * 0.11f,
                        center = Offset(w * 0.5f, h * 0.5f)
                    )
                }
            }
        }
    }
}
