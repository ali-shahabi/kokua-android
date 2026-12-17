package com.alishahabi.kokua.ui.components

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.alishahabi.kokua.ui.theme.KokuaColors

/**
 * Telegram-style edge-to-edge screen shell used by the tab screens:
 *  - [content] draws full-screen underneath the chrome; it receives a [PaddingValues] with the
 *    measured header/bottom overlay heights (plus the navigation-bar inset when there is no bottom
 *    overlay) so lists can scroll behind the bars while keeping their first/last items reachable;
 *  - the [header] floats at the top, and an optional [bottom] overlay (the chat composer) floats at
 *    the bottom;
 *  - content behind the header and behind the bottom overlay is blurred (Android 12+) and fades
 *    out towards the middle of the screen, like Telegram's blurred, fading bars. On older releases
 *    the blur is skipped and only the gradient fade is used.
 */
@Composable
fun TelegramChromeLayout(
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit,
    bottom: (@Composable () -> Unit)? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    val c = KokuaColors.current
    val density = LocalDensity.current
    val fxLayer = rememberGraphicsLayer()
    var headerPx by remember { mutableIntStateOf(0) }
    var bottomPx by remember { mutableIntStateOf(0) }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val barContentPadding = PaddingValues(
        top = with(density) { headerPx.toDp() },
        bottom = if (bottom != null) with(density) { bottomPx.toDp() } else navBottom,
    )
    val topFadeExtra = with(density) { 18.dp.toPx() }
    val bottomFadeExtra = with(density) { 12.dp.toPx() }
    val blurRadius = 28.dp
    val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val fade = c.bg
    // Top: opaque palette fade. Bottom: a translucent blurred wrapper (like Telegram's composer
    // area) so content stays visible and frosted behind the input and under the navigation bar;
    // older no-blur devices get a more opaque scrim for legibility.
    val topAlpha = 1f
    val bottomAlpha = if (canBlur) 0.80f else 0.94f

    Box(modifier = modifier.fillMaxSize()) {
        // Scrolling content; recorded every frame so the bars can blur + fade what scrolls beneath.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    fxLayer.record { this@drawWithContent.drawContent() }
                    drawLayer(fxLayer)
                },
        ) {
            content(barContentPadding)
        }

        // Blurred slice of the content behind the top and bottom bars (one blurred layer).
        if (canBlur && (headerPx > 0 || bottomPx > 0)) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .blur(blurRadius, BlurredEdgeTreatment.Rectangle)
                    .drawBehind {
                        val topH = (headerPx + topFadeExtra).coerceAtMost(size.height).coerceAtLeast(0f)
                        val bottomH = if (bottomPx > 0) (bottomPx + bottomFadeExtra).coerceAtMost(size.height).coerceAtLeast(0f) else 0f
                        if (topH > 0f) {
                            clipRect(left = 0f, top = 0f, right = size.width, bottom = topH) { drawLayer(fxLayer) }
                        }
                        if (bottomH > 0f) {
                            clipRect(left = 0f, top = size.height - bottomH, right = size.width, bottom = size.height) {
                                drawLayer(fxLayer)
                            }
                        }
                    },
            )
        }

        // Fading scrims over the blurred slices.
        Box(
            modifier = Modifier
                .matchParentSize()
                .drawBehind {
                    val topH = (headerPx + topFadeExtra).coerceAtMost(size.height).coerceAtLeast(0f)
                    if (topH > 0f) {
                        drawRect(
                            brush = Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0f to fade.copy(alpha = topAlpha),
                                    0.58f to fade.copy(alpha = topAlpha * 0.82f),
                                    1f to fade.copy(alpha = 0f),
                                ),
                                startY = 0f,
                                endY = topH,
                            ),
                            topLeft = Offset.Zero,
                            size = Size(size.width, topH),
                        )
                    }
                    val bottomH = if (bottomPx > 0) (bottomPx + bottomFadeExtra).coerceAtMost(size.height).coerceAtLeast(0f) else 0f
                    if (bottomH > 0f) {
                        val top = size.height - bottomH
                        drawRect(
                            brush = Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0f to fade.copy(alpha = 0f),
                                    0.36f to fade.copy(alpha = bottomAlpha * 0.82f),
                                    1f to fade.copy(alpha = bottomAlpha),
                                ),
                                startY = top,
                                endY = size.height,
                            ),
                            topLeft = Offset(0f, top),
                            size = Size(size.width, bottomH),
                        )
                    }
                },
        )

        // Floating top header (includes its own status-bar padding).
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .onSizeChanged { headerPx = it.height },
        ) {
            header()
        }

        // Floating bottom overlay (chat composer; includes its own nav/IME padding).
        if (bottom != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onSizeChanged { bottomPx = it.height },
            ) {
                bottom()
            }
        }
    }
}
