package com.alishahabi.kokua.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alishahabi.kokua.R
import com.alishahabi.kokua.ui.theme.KokuaColors

data class AvatarOption(
    val id: String,
    val name: String,
    val subtitle: String,
    /** Null for the brushstroke-K mark; an emoji glyph for the companion avatars. */
    val emoji: String? = null,
)

val KOKUA_AVATARS = listOf(
    AvatarOption("mark", "Kōkua K", "Blue brushstroke mark"),
    AvatarOption("manu", "Manu", "Friendly bird", "🦜"),
    AvatarOption("pua", "Pua", "Hibiscus flower", "🌺"),
    AvatarOption("nalu", "Nalu", "Ocean wave", "🌊"),
    AvatarOption("sun", "Lā", "Morning sun", "☀️"),
)

fun avatarOption(id: String): AvatarOption = KOKUA_AVATARS.firstOrNull { it.id == id } ?: KOKUA_AVATARS.first()

/** Original Kōkua avatar: brushstroke "k" mark or one of the original companion characters. */
@Composable
fun KokuaAvatar(
    size: Dp = 64.dp,
    modifier: Modifier = Modifier,
    showPresence: Boolean = false,
    working: Boolean = false,
    style: String = "mark",
) {
    val c = KokuaColors.current
    val option = avatarOption(style)
    val gradient = when (option.id) {
        "manu" -> if (c.dark) listOf(Color(0xFF3D2A16), Color(0xFF2A1D10)) else listOf(Color(0xFFFFE7C2), Color(0xFFFFD0A0))
        "pua" -> if (c.dark) listOf(Color(0xFF3A1E2E), Color(0xFF271A34)) else listOf(Color(0xFFFFE0EC), Color(0xFFF1D8FF))
        "nalu" -> if (c.dark) listOf(Color(0xFF13283D), Color(0xFF0F1E31)) else listOf(Color(0xFFDCEEFF), Color(0xFFC5E1FF))
        "sun" -> if (c.dark) listOf(Color(0xFF3A2E15), Color(0xFF2B2110)) else listOf(Color(0xFFFFF1BF), Color(0xFFFFE0A8))
        else -> c.avatarGradient
    }
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(Brush.linearGradient(gradient))
                .border(1.dp, c.avatarBorder, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (option.id == "mark") {
                Image(
                    painter = painterResource(R.drawable.ic_kokua_mark),
                    contentDescription = "Kōkua",
                    modifier = Modifier.fillMaxSize(0.74f),
                )
            } else {
                // Original companion characters drawn with Canvas (crisp at any size).
                KokuaAvatarArt(style = option.id, modifier = Modifier.fillMaxSize(0.88f))
            }
        }
        if (showPresence) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(size * 0.02f)
                    .size(size * 0.24f)
                    .clip(CircleShape)
                    .background(c.onAvatarDotRing)
                    .padding(size * 0.04f)
                    .clip(CircleShape)
                    .background(if (working) c.blue else c.green)
            )
        }
    }
}

/** Pill segmented control (raised pill on a light track), like the reference design. */
@Composable
fun PillSegmented(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 44.dp,
) {
    val c = KokuaColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(50))
            .background(c.track)
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { index, option ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(height - 8.dp)
                    .then(
                        if (selected) Modifier
                            .shadow(2.dp, RoundedCornerShape(50), clip = false)
                            .clip(RoundedCornerShape(50))
                            .background(c.card)
                        else Modifier.clip(RoundedCornerShape(50))
                    )
                    .clickable { onSelect(index) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = option,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (selected) c.text else c.textSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    height: Dp = 54.dp,
) {
    val c = KokuaColors.current
    val active = enabled && !loading
    Surface(
        onClick = onClick,
        enabled = active,
        shape = RoundedCornerShape(50),
        color = if (active) c.blue else c.blue.copy(alpha = 0.35f),
        modifier = modifier.height(height),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (loading) {
                CircularProgressIndicator(
                    color = c.onBlue,
                    strokeWidth = 2.2.dp,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(10.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.titleMedium,
                color = c.onBlue,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 54.dp,
    contentColor: Color = KokuaColors.current.text,
) {
    val c = KokuaColors.current
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(50),
        color = c.surface,
        modifier = modifier.height(height),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.titleMedium,
                color = if (enabled) contentColor else contentColor.copy(alpha = 0.4f),
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
fun IconCircleButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    background: Color = KokuaColors.current.surface,
    tint: Color = KokuaColors.current.text,
    enabled: Boolean = true,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = background,
        modifier = modifier.size(size),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) tint else tint.copy(alpha = 0.35f),
                modifier = Modifier.size(size * 0.48f),
            )
        }
    }
}

/** Rounded-square icon tile used in the activity/memory lists. */
@Composable
fun IconTile(
    icon: ImageVector,
    tint: Color = KokuaColors.current.textSecondary,
    background: Color = KokuaColors.current.card,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.3f))
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(size * 0.48f),
        )
    }
}

@Composable
fun SheetHandle(modifier: Modifier = Modifier) {
    val c = KokuaColors.current
    Box(
        modifier = modifier
            .padding(top = 10.dp, bottom = 6.dp)
            .width(40.dp)
            .height(4.dp)
            .clip(RoundedCornerShape(50))
            .background(c.textTertiary.copy(alpha = 0.5f))
    )
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    val c = KokuaColors.current
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = c.textSecondary,
        letterSpacing = 0.8.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier.padding(horizontal = 4.dp, vertical = 8.dp),
    )
}

@Composable
fun CardSurface(
    modifier: Modifier = Modifier,
    color: Color = KokuaColors.current.card,
    border: Boolean = true,
    corner: Dp = 24.dp,
    content: @Composable () -> Unit,
) {
    val c = KokuaColors.current
    Surface(
        shape = RoundedCornerShape(corner),
        color = color,
        border = if (border) BorderStroke(1.dp, c.border) else null,
        modifier = modifier,
    ) {
        content()
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
) {
    val c = KokuaColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(c.surface),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, color = c.text, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, textAlign = TextAlign.Center)
    }
}

@Composable
fun ExpandingReveal(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(visible = visible) { content() }
}

@Composable
fun StatusPill(text: String, active: Boolean, modifier: Modifier = Modifier, neutral: Boolean = false) {
    val c = KokuaColors.current
    val bg = when {
        neutral -> c.blueSoft
        active -> c.greenSoft
        else -> c.redSoft
    }
    val fg = when {
        neutral -> c.blue
        active -> c.green
        else -> c.red
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(fg)
        )
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = fg)
    }
}

@Composable
fun SoftDivider(modifier: Modifier = Modifier, color: Color = KokuaColors.current.divider) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(color)
    )
}
