package com.ayashii.kuro.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ayashii.kuro.BuildConfig
import com.ayashii.kuro.R
import com.ayashii.kuro.data.update.UpdateInfo
import com.ayashii.kuro.data.update.UpdateManager
import com.ayashii.kuro.ui.theme.KuroAppTheme
import com.ayashii.kuro.ui.theme.Typography
import kotlinx.coroutines.launch

private const val URL_WHATSAPP = "https://whatsapp.com/channel/0029VaXWuEkDDmFdnN7UJh3y"
private const val URL_KURO = "https://github.com/ayashiiiyo/kuro"
private const val URL_NEWPIPE = "https://github.com/TeamNewPipe/NewPipeExtractor"
private const val URL_GPL = "https://www.gnu.org/licenses/gpl-3.0.html"

private fun openLink(context: Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

@Composable
fun AboutDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val colors = KuroAppTheme.colors
    val scope = rememberCoroutineScope()
    var isChecking by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var foundUpdate by remember { mutableStateOf<UpdateInfo?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = colors.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.about_title),
                        style = Typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(colors.card)
                            .border(1.dp, colors.border.copy(alpha = 0.6f), CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.action_close),
                            tint = colors.textPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 28.dp)
                ) {
                    AboutSectionHeader(stringResource(R.string.settings_update))
                    AboutCard {
                        AboutRow(
                            icon = Icons.Outlined.Info,
                            title = "Sailys",
                            subtitle = statusMessage ?: "v${BuildConfig.VERSION_NAME}",
                            onClick = {
                                if (!isChecking) {
                                    scope.launch {
                                        isChecking = true
                                        statusMessage = context.getString(R.string.settings_update_checking)
                                        val update = UpdateManager.getInstance(context).checkForUpdate(force = true)
                                        isChecking = false
                                        if (update != null) {
                                            foundUpdate = update
                                            statusMessage = context.getString(
                                                R.string.settings_update_found,
                                                update.versionName
                                            )
                                        } else {
                                            statusMessage = context.getString(R.string.settings_update_latest)
                                        }
                                    }
                                }
                            },
                            trailing = {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(colors.surface)
                                        .border(1.dp, colors.border, RoundedCornerShape(50))
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = if (isChecking) "…" else stringResource(R.string.settings_update_check),
                                        style = Typography.labelSmall,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.textPrimary
                                    )
                                }
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    AboutSectionHeader(stringResource(R.string.about_section_social))
                    AboutCard {
                        AboutRow(
                            icon = Icons.Outlined.Language,
                            title = stringResource(R.string.about_whatsapp_title),
                            subtitle = stringResource(R.string.about_whatsapp_desc),
                            onClick = { openLink(context, URL_WHATSAPP) }
                        )
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    AboutSectionHeader(stringResource(R.string.about_section_credits))
                    AboutCard {
                        AboutRow(
                            icon = Icons.Outlined.Code,
                            title = "Kuro",
                            subtitle = stringResource(R.string.about_credit_kuro),
                            onClick = { openLink(context, URL_KURO) }
                        )
                        AboutDivider()
                        AboutRow(
                            icon = Icons.Outlined.Code,
                            title = "NewPipe Extractor",
                            subtitle = stringResource(R.string.about_credit_newpipe),
                            onClick = { openLink(context, URL_NEWPIPE) }
                        )
                        AboutDivider()
                        AboutRow(
                            icon = Icons.Outlined.Description,
                            title = "GNU GPL-3.0",
                            subtitle = stringResource(R.string.about_license_desc),
                            onClick = { openLink(context, URL_GPL) }
                        )
                    }

                    Spacer(modifier = Modifier.height(28.dp))

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Thanks for using my aplikasi",
                            style = Typography.labelSmall,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            color = colors.textSecondary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "btw Katou Megumi bini admin",
                            style = Typography.labelSmall,
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center,
                            color = colors.textMuted
                        )
                    }
                }
            }
        }
    }

    val pending = foundUpdate
    if (pending != null) {
        UpdateDialog(
            updateInfo = pending,
            onDownloadClick = {
                UpdateManager.getInstance(context).startDownloadAndInstall(pending)
                foundUpdate = null
            },
            onDismiss = { foundUpdate = null }
        )
    }
}

@Composable
private fun AboutSectionHeader(text: String) {
    val colors = KuroAppTheme.colors
    Text(
        text = text.uppercase(),
        style = Typography.labelSmall,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.1.sp,
        color = colors.textMuted,
        modifier = Modifier.padding(start = 8.dp, bottom = 8.dp)
    )
}

@Composable
private fun AboutCard(content: @Composable ColumnScope.() -> Unit) {
    val colors = KuroAppTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.card)
            .border(1.dp, colors.border.copy(alpha = 0.6f), RoundedCornerShape(20.dp)),
        content = content
    )
}

@Composable
private fun AboutDivider() {
    val colors = KuroAppTheme.colors
    HorizontalDivider(
        color = colors.border.copy(alpha = 0.5f),
        thickness = 0.5.dp,
        modifier = Modifier.padding(start = 62.dp)
    )
}

@Composable
private fun AboutRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null
) {
    val colors = KuroAppTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surface),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = colors.textPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = Typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary
                )
                Text(
                    text = subtitle,
                    style = Typography.bodySmall,
                    color = colors.textMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        if (trailing != null) {
            trailing()
        } else {
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = colors.textMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
