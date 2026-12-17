package com.alishahabi.kokua.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alishahabi.kokua.data.AppSettings
import com.alishahabi.kokua.di.AppContainer
import com.alishahabi.kokua.ui.isRtlText
import com.alishahabi.kokua.ui.theme.KokuaColors

/**
 * Muse-style profile editor opened from the pencil badge on the avatar: choose an original
 * Kōkua avatar (brushstroke-K mark or a companion character) and edit the assistant's name.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileEditorSheet(container: AppContainer, settings: AppSettings, onDismiss: () -> Unit) {
    val c = KokuaColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember { mutableStateOf(settings.avatarName) }
    var style by remember { mutableStateOf(settings.avatarStyle) }
    val nameRtl = remember(name) { name.isNotEmpty() && isRtlText(name) }
    val selectedOption = avatarOption(style)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = c.card,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        dragHandle = { SheetHandle() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
        ) {
            Text(
                text = "Profile",
                style = MaterialTheme.typography.headlineSmall.copy(fontSize = 25.sp),
                color = c.text,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Pick how Kōkua looks and what it calls itself. This is your assistant's identity on this phone.",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp, lineHeight = 19.sp),
                color = c.textSecondary,
            )
            Spacer(Modifier.height(16.dp))
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                KokuaAvatar(size = 108.dp, style = style, showPresence = true, working = false)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "${selectedOption.name} · ${selectedOption.subtitle}",
                style = MaterialTheme.typography.labelMedium,
                color = c.textSecondary,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            ) {
                KOKUA_AVATARS.forEach { option ->
                    val selected = option.id == style
                    Column(
                        modifier = Modifier
                            .width(74.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { style = option.id }
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(62.dp)
                                .clip(CircleShape)
                                .border(2.dp, if (selected) c.blue else Color.Transparent, CircleShape)
                                .padding(4.dp),
                        ) {
                            KokuaAvatar(size = 54.dp, style = option.id)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = option.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) c.blue else c.textSecondary,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("Name", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
            Spacer(Modifier.height(6.dp))
            CardSurface(color = c.surface, border = false, corner = 20.dp, modifier = Modifier.fillMaxWidth()) {
                CompositionLocalProvider(LocalLayoutDirection provides if (nameRtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp)) {
                        if (name.isEmpty()) {
                            Text("Assistant name", style = MaterialTheme.typography.bodyLarge, color = c.textTertiary, textAlign = TextAlign.Start)
                        }
                        BasicTextField(
                            value = name,
                            onValueChange = { if (it.length <= 24) name = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = c.text,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Start,
                            ),
                            cursorBrush = SolidColor(c.blue),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            PrimaryButton(
                text = "Save profile",
                onClick = {
                    container.settings.setAvatarName(name)
                    container.settings.setAvatarStyle(style)
                    onDismiss()
                },
                enabled = name.trim().isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
