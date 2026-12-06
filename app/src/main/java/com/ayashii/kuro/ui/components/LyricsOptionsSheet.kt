package com.ayashii.kuro.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.ayashii.kuro.ui.theme.KuroAppTheme
import com.ayashii.kuro.ui.theme.Typography

/** Menu titik tiga di layar lirik: bagikan, terjemahan on/off, bahasa, romaji, sumber lirik. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsOptionsSheet(
    title: String,
    artist: String,
    thumbnailUrl: String?,
    translationOn: Boolean,
    languageName: String,
    hasRomaji: Boolean,
    romajiOn: Boolean,
    sourceName: String?,
    onToggleTranslation: () -> Unit,
    onPickLanguage: () -> Unit,
    onToggleRomaji: () -> Unit,
    onPickSource: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
    showJaBack: Boolean = false,
    jaBackOn: Boolean = false,
    onToggleJaBack: () -> Unit = {}
) {
    val colors = KuroAppTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 10.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.border)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!thumbnailUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = thumbnailUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(52.dp).clip(RoundedCornerShape(10.dp))
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = Typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = artist,
                        style = Typography.bodyMedium,
                        color = colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(colors.border.copy(alpha = 0.5f)))
            Spacer(modifier = Modifier.height(4.dp))

            LyricsOptionRow(Icons.Outlined.Share, "Bagikan", null, null) { onShare(); onDismiss() }
            LyricsOptionRow(
                Icons.Outlined.Translate, "Terjemahan", if (translationOn) "Aktif" else "Mati",
                translationOn
            ) { onToggleTranslation() }
            LyricsOptionRow(
                Icons.Outlined.Language, "Bahasa terjemahan", languageName, null
            ) { onPickLanguage(); onDismiss() }
            if (hasRomaji) {
                LyricsOptionRow(
                    Icons.Outlined.TextFields, "Romaji", if (romajiOn) "Aktif" else "Mati",
                    romajiOn
                ) { onToggleRomaji() }
            }
            if (showJaBack) {
                LyricsOptionRow(
                    Icons.Outlined.Translate, "Terjemah balik ke Jepang",
                    if (jaBackOn) "Jepang + romaji + Indonesia (mesin)" else "Mati",
                    jaBackOn
                ) { onToggleJaBack() }
            }
            LyricsOptionRow(
                Icons.Outlined.Info, "Sumber lirik", sourceName ?: "Otomatis", null
            ) { onPickSource(); onDismiss() }
        }
    }
}

@Composable
private fun LyricsOptionRow(
    icon: ImageVector,
    label: String,
    value: String?,
    switchState: Boolean?,
    onClick: () -> Unit
) {
    val colors = KuroAppTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Icon(icon, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(24.dp))
        Spacer(modifier = Modifier.width(18.dp))
        Text(
            text = label,
            style = Typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
            color = colors.textPrimary,
            modifier = Modifier.weight(1f)
        )
        if (switchState != null) {
            Switch(
                checked = switchState,
                onCheckedChange = { onClick() },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = colors.background,
                    checkedTrackColor = colors.accent,
                    uncheckedThumbColor = colors.textSecondary,
                    uncheckedTrackColor = colors.surface
                )
            )
        } else if (value != null) {
            Text(
                text = value,
                style = Typography.bodyMedium,
                color = colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
