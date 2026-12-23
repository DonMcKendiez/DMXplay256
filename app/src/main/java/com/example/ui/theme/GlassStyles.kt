package com.example.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

const val APP_SLOGAN = "Your Ultimate Entertainment Portal"
const val BRAND_OWNER_NAME = "KendiesData Technologies Inc."
const val BRAND_OWNER_STATEMENT = "DMXplay is an official brand of KendiesData Technologies Inc."
const val OFFICIAL_WEBSITE_URL = "https://www.dmxplay.site/"
const val OFFICIAL_GITHUB_URL = "https://github.com/DonMcKendiez/DMXplay256"
const val OFFICIAL_WHATSAPP_NUMBER = "+256707756855"
const val OFFICIAL_WHATSAPP_URL = "https://wa.me/256707756855"
const val OFFICIAL_WHATSAPP_CHANNEL_URL = "https://whatsapp.com/channel/0029VbBiSUsCnA7n30eNn51i"

/**
 * Shared dark obsidian frosted-glass surface modifier with subtle glowing specular borders.
 */
fun Modifier.obsidianGlassSurface(
    shape: Shape = RoundedCornerShape(22.dp),
    alpha: Float = 0.78f,
    borderWidth: Dp = 1.dp,
    glowAccent: Color = RoyalBlueGlow
): Modifier = this
    .clip(shape)
    .background(
        brush = Brush.linearGradient(
            colors = listOf(
                Color(0xFF142442).copy(alpha = alpha),
                ObsidianCard.copy(alpha = (alpha + 0.08f).coerceAtMost(0.94f)),
                Color(0xFF070F1E).copy(alpha = (alpha + 0.06f).coerceAtMost(0.92f))
            ),
            start = Offset(0f, 0f),
            end = Offset(900f, 900f)
        ),
        shape = shape
    )
    .border(
        width = borderWidth,
        brush = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.20f),
                glowAccent.copy(alpha = 0.36f),
                CyanAccent.copy(alpha = 0.14f),
                Color.White.copy(alpha = 0.06f)
            ),
            start = Offset(0f, 0f),
            end = Offset(800f, 800f)
        ),
        shape = shape
    )

fun glassGlowingBorder(
    accent: Color = RoyalBlueGlow,
    width: Dp = 1.dp,
    topAlpha: Float = 0.22f
): BorderStroke = BorderStroke(
    width = width,
    brush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = topAlpha),
            accent.copy(alpha = 0.42f),
            CyanAccent.copy(alpha = 0.18f),
            Color.White.copy(alpha = 0.05f)
        )
    )
)

@Composable
fun ObsidianGlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    glowAccent: Color = RoyalBlueGlow,
    alpha: Float = 0.80f,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .obsidianGlassSurface(shape = shape, alpha = alpha, glowAccent = glowAccent),
        shape = shape,
        color = Color.Transparent,
        tonalElevation = 0.dp
    ) {
        Column(content = content)
    }
}

@Composable
fun ObsidianGlassPill(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(50),
    glowAccent: Color = CyanAccent,
    alpha: Float = 0.72f,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier.obsidianGlassSurface(
            shape = shape,
            alpha = alpha,
            borderWidth = 1.dp,
            glowAccent = glowAccent
        ),
        content = content
    )
}
