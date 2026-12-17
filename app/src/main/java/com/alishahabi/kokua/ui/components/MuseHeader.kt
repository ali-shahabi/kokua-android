package com.alishahabi.kokua.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alishahabi.kokua.ui.theme.KokuaColors

/** Two-line menu glyph used by Muse (long top line, short bottom line). */
@Composable
fun MenuGlyph(tint: Color = KokuaColors.current.text) {
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = Alignment.Start,
        modifier = Modifier.width(19.dp),
    ) {
        Box(Modifier.width(19.dp).height(2.dp).clip(RoundedCornerShape(50)).background(tint))
        Box(Modifier.width(12.dp).height(2.dp).clip(RoundedCornerShape(50)).background(tint))
    }
}

/** Single header chrome height/diameter shared by the menu button, action button and name pill. */
val HeaderChromeSize = 52.dp

/** Shared surface colour for the round header buttons and the name/status pill. */
@Composable
internal fun headerChromeColor(): Color {
    val c = KokuaColors.current
    return if (c.dark) Color(0xFF1C1C1E) else Color.White
}

/** Shared elevation for the round header buttons and the name/status pill. */
@Composable
internal fun headerChromeElevation(): Dp {
    val c = KokuaColors.current
    return if (c.dark) 0.dp else 1.dp
}

@Composable
fun MuseCircleButton(
    icon: ImageVector? = null,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp,
    showDot: Boolean = false,
    content: (@Composable () -> Unit)? = null,
) {
    val c = KokuaColors.current
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = headerChromeColor(),
        border = BorderStroke(1.dp, c.border),
        shadowElevation = headerChromeElevation(),
        modifier = modifier.size(size),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (content != null) {
                content()
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = c.text,
                    modifier = Modifier.size(22.dp),
                )
            }
            if (showDot) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 8.dp, end = 8.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(c.blue)
                )
            }
        }
    }
}

@Composable
fun avatarBackdrop(background: String): Color {
    val c = KokuaColors.current
    return when (background) {
        "light" -> Color(0xFFF2F2F4)
        "dark" -> Color(0xFF1C1C1E)
        else -> if (c.dark) Color(0xFF161618) else Color(0xFFF2F2F4)
    }
}

/**
 * Telegram-style channel header: a circular menu button on the left, a rounded pill holding
 * the assistant avatar on the left with the assistant [name] and the agent status underneath it
 * on the right, and an optional circular action button on the right. Sits inside the status bar
 * and floats over the blurred, fading content.
 *
 * [working] tints the status blue and adds a small blue dot (e.g. "Thinking…", "Searching the
 * web…"); when idle the status reads "Online" (or any other [status] passed by the caller).
 */
@Composable
fun MuseTopBar(
    name: String,
    avatarStyle: String,
    avatarBackground: String,
    modifier: Modifier = Modifier,
    onMenu: (() -> Unit)? = null,
    showUnseenDot: Boolean = false,
    status: String = "Online",
    working: Boolean = false,
    onAvatarClick: (() -> Unit)? = null,
    right: (@Composable () -> Unit)? = null,
) {
    val c = KokuaColors.current
    val avatarDp = 34
    val backdrop = avatarBackdrop(avatarBackground)
    Row(
        modifier = modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onMenu != null) {
            MuseCircleButton(
                contentDescription = "Menu",
                onClick = onMenu,
                showDot = showUnseenDot,
                size = HeaderChromeSize,
            ) { MenuGlyph() }
            Spacer(Modifier.width(8.dp))
        }
        Surface(
            shape = RoundedCornerShape(50),
            color = headerChromeColor(),
            border = BorderStroke(1.dp, c.border),
            shadowElevation = headerChromeElevation(),
            modifier = Modifier.weight(1f).height(HeaderChromeSize),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 6.dp, end = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size((avatarDp + 6).dp)
                        .clip(CircleShape)
                        .background(backdrop)
                        .then(if (onAvatarClick != null) Modifier.clickable(onClick = onAvatarClick) else Modifier),
                ) {
                    KokuaAvatar(size = avatarDp.dp, style = avatarStyle)
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    AutoDirectionText(
                        text = name,
                        style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold),
                        color = c.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 16.dp)) {
                        if (working) {
                            Box(Modifier.size(6.dp).clip(CircleShape).background(c.blue))
                            Spacer(Modifier.width(5.dp))
                        }
                        AutoDirectionText(
                            text = status,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                            color = if (working) c.blue else c.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        if (right != null) {
            Spacer(Modifier.width(8.dp))
            Box(contentAlignment = Alignment.Center) { right() }
        }
    }
}
