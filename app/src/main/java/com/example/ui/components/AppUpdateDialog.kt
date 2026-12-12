package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.core.updater.AppUpdateInfo
import com.example.ui.theme.LocalSwarixColors

@Composable
fun AppUpdateDialog(
    updateInfo: AppUpdateInfo,
    isDownloading: Boolean,
    downloadProgress: Float,
    onConfirmUpdate: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalSwarixColors.current
    val isDark = colors.mainBackground.luminance() < 0.5f

    val glassSurfaceGradient = Brush.verticalGradient(
        colors = if (isDark) {
            listOf(
                Color(0xFF1A1F29).copy(alpha = 0.96f),
                Color(0xFF11151D).copy(alpha = 0.98f)
            )
        } else {
            listOf(Color.White, colors.elevatedSurface)
        }
    )

    Dialog(onDismissRequest = { if (!isDownloading) onDismiss() }) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = Color.Transparent,
            border = BorderStroke(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = if (isDark) {
                        listOf(
                            Color.White.copy(alpha = 0.24f),
                            colors.primaryAccent.copy(alpha = 0.18f),
                            Color.White.copy(alpha = 0.06f)
                        )
                    } else {
                        listOf(Color.White, colors.divider)
                    }
                )
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(glassSurfaceGradient)
                    .padding(horizontal = 24.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Default.SystemUpdate,
                    contentDescription = "Update Icon",
                    tint = colors.primaryAccent,
                    modifier = Modifier.size(34.dp)
                )

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "New Update Available!",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        color = colors.primaryText
                    ),
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Swarix v${updateInfo.latestVersion}",
                    style = MaterialTheme.typography.titleSmall.copy(
                        color = colors.primaryAccent,
                        fontWeight = FontWeight.SemiBold
                    ),
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "A new version of Swarix is ready with the latest music features, streaming improvements, and bug fixes.",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = colors.secondaryText,
                        lineHeight = 20.sp,
                        textAlign = TextAlign.Center
                    ),
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(20.dp))

                // Download Progress
                AnimatedVisibility(visible = isDownloading) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val mbDownloaded = String.format("%.1f", downloadProgress * 24.2f)
                            Text(
                                text = "Downloading update ($mbDownloaded MB)...",
                                style = MaterialTheme.typography.bodySmall.copy(color = colors.mutedText)
                            )
                            Text(
                                text = "${(downloadProgress * 100).toInt()}%",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = colors.primaryAccent,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { downloadProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = colors.primaryAccent,
                            trackColor = colors.elevatedSurface
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }

                // Side-by-side Pill Action Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (!isDownloading) {
                        Button(
                            onClick = onDismiss,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isDark) Color(0xFF282E3A) else colors.divider,
                                contentColor = colors.primaryText
                            ),
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                        ) {
                            Text(
                                text = "Later",
                                fontWeight = FontWeight.SemiBold,
                                color = colors.primaryText
                            )
                        }
                    }

                    Button(
                        onClick = onConfirmUpdate,
                        enabled = !isDownloading,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primaryAccent,
                            contentColor = Color(0xFF111317)
                        ),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                    ) {
                        Text(
                            text = if (isDownloading) "Downloading..." else "Update Now",
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF111317)
                        )
                    }
                }
            }
        }
    }
}

