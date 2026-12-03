package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.example.R
import com.example.model.AppLanguage
import com.example.model.PosterSettings
import com.example.model.RotationSpeed
import com.example.model.WatchingCardSize
import com.example.ui.theme.AccentGreen
import com.example.ui.theme.CrispText
import com.example.ui.theme.DeepGreen
import com.example.ui.theme.GlassPanel
import com.example.ui.theme.MutedGrey
import com.example.ui.theme.ObsidianBackground
import java.io.File

/**
 * Reusable Settings bottom sheet over a dark backdrop.
 * Tap outside or press X / system back to close.
 */
@Composable
fun SettingsSheet(
    isOpen: Boolean,
    settings: PosterSettings,
    onDismiss: () -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onAutoRotateChange: (Boolean) -> Unit,
    onRotationSpeedChange: (RotationSpeed) -> Unit,
    onSideCardsBlurChange: (Boolean) -> Unit,
    onGlowRotationChange: (Boolean) -> Unit,
    onWatchingCardSizeChange: (WatchingCardSize) -> Unit,
    onPickFavoritesBg: () -> Unit,
    onRemoveFavoritesBg: () -> Unit,
    onPickWatchingBg: () -> Unit,
    onRemoveWatchingBg: () -> Unit,
    onExportCards: () -> Unit,
    onImportCards: () -> Unit
) {
    BackHandler(enabled = isOpen) {
        onDismiss()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(20f),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedVisibility(
            visible = isOpen,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianBackground.copy(alpha = 0.76f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
                    .testTag("settings_backdrop")
            )
        }

        AnimatedVisibility(
            visible = isOpen,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut()
        ) {
            val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            Column(
                modifier = Modifier
                    .widthIn(max = 440.dp)
                    .fillMaxWidth()
                    .clip(sheetShape)
                    .background(GlassPanel)
                    .border(
                        width = 1.dp,
                        color = AccentGreen.copy(alpha = 0.35f),
                        shape = sheetShape
                    )
                    // Consume clicks on the sheet surface so they don't close the backdrop
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                // Drag handle
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .size(width = 40.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(MutedGrey.copy(alpha = 0.45f))
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Title row + X close button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = CrispText
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(ObsidianBackground.copy(alpha = 0.5f))
                            .testTag("settings_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.settings_close_cd),
                            tint = CrispText
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                val isHinglish = settings.language == AppLanguage.HINGLISH
                val uploadLabel = stringResource(
                    if (isHinglish) R.string.action_upload_photo_hi else R.string.action_upload_photo
                )
                val removeLabel = stringResource(
                    if (isHinglish) R.string.action_remove_bg_hi else R.string.action_remove_bg
                )

                // 0. Language (English / Hinglish)
                Text(
                    text = stringResource(
                        if (isHinglish) R.string.settings_language_hi else R.string.settings_language
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    color = MutedGrey,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                SegmentedOptionRow(
                    options = listOf(
                        AppLanguage.ENGLISH to stringResource(R.string.language_english),
                        AppLanguage.HINGLISH to stringResource(R.string.language_hinglish)
                    ),
                    selected = settings.language,
                    testTagPrefix = "language",
                    onSelect = onLanguageChange
                )

                HorizontalDivider(
                    color = MutedGrey.copy(alpha = 0.2f),
                    modifier = Modifier.padding(vertical = 14.dp)
                )

                // 1. Favorites auto-rotate
                SettingsSwitchRow(
                    label = stringResource(R.string.settings_auto_rotate),
                    checked = settings.favoritesAutoRotate,
                    testTag = "switch_auto_rotate",
                    onCheckedChange = onAutoRotateChange
                )

                // 2. Rotation speed
                Text(
                    text = stringResource(R.string.settings_rotation_speed),
                    style = MaterialTheme.typography.titleSmall,
                    color = MutedGrey,
                    modifier = Modifier.padding(top = 10.dp, bottom = 8.dp)
                )
                SegmentedOptionRow(
                    options = listOf(
                        RotationSpeed.SLOW to stringResource(R.string.speed_slow),
                        RotationSpeed.NORMAL to stringResource(R.string.speed_normal),
                        RotationSpeed.FAST to stringResource(R.string.speed_fast)
                    ),
                    selected = settings.rotationSpeed,
                    testTagPrefix = "speed",
                    onSelect = onRotationSpeedChange
                )

                HorizontalDivider(
                    color = MutedGrey.copy(alpha = 0.2f),
                    modifier = Modifier.padding(vertical = 14.dp)
                )

                // 3. Side cards blur
                SettingsSwitchRow(
                    label = stringResource(R.string.settings_side_blur),
                    checked = settings.sideCardsBlur,
                    testTag = "switch_side_blur",
                    onCheckedChange = onSideCardsBlurChange
                )

                // 4. Background glow rotation
                SettingsSwitchRow(
                    label = stringResource(R.string.settings_glow_rotation),
                    checked = settings.glowRotation,
                    testTag = "switch_glow_rotation",
                    onCheckedChange = onGlowRotationChange
                )

                // 5. Watching card size
                Text(
                    text = stringResource(R.string.settings_watching_size),
                    style = MaterialTheme.typography.titleSmall,
                    color = MutedGrey,
                    modifier = Modifier.padding(top = 10.dp, bottom = 8.dp)
                )
                SegmentedOptionRow(
                    options = listOf(
                        WatchingCardSize.SMALL to stringResource(R.string.size_small),
                        WatchingCardSize.MEDIUM to stringResource(R.string.size_medium),
                        WatchingCardSize.LARGE to stringResource(R.string.size_large)
                    ),
                    selected = settings.watchingCardSize,
                    testTagPrefix = "watching_size",
                    onSelect = onWatchingCardSizeChange
                )

                HorizontalDivider(
                    color = MutedGrey.copy(alpha = 0.2f),
                    modifier = Modifier.padding(vertical = 14.dp)
                )

                // 6. Favorites card background
                BackgroundPickerRow(
                    title = stringResource(R.string.settings_favorites_bg),
                    imagePath = settings.favoritesBgPath,
                    uploadLabel = uploadLabel,
                    removeLabel = removeLabel,
                    uploadTag = "upload_favorites_bg",
                    removeTag = "remove_favorites_bg",
                    onPick = onPickFavoritesBg,
                    onRemove = onRemoveFavoritesBg
                )

                Spacer(modifier = Modifier.height(12.dp))

                // 7. Watching card background
                BackgroundPickerRow(
                    title = stringResource(R.string.settings_watching_bg),
                    imagePath = settings.watchingBgPath,
                    uploadLabel = uploadLabel,
                    removeLabel = removeLabel,
                    uploadTag = "upload_watching_bg",
                    removeTag = "remove_watching_bg",
                    onPick = onPickWatchingBg,
                    onRemove = onRemoveWatchingBg
                )

                HorizontalDivider(
                    color = MutedGrey.copy(alpha = 0.2f),
                    modifier = Modifier.padding(vertical = 14.dp)
                )

                // 8. Backup & Restore (Export / Import all cards)
                BackupRestoreSection(
                    isHinglish = isHinglish,
                    onExportCards = onExportCards,
                    onImportCards = onImportCards
                )

                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    label: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = CrispText,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
            colors = SwitchDefaults.colors(
                checkedThumbColor = ObsidianBackground,
                checkedTrackColor = AccentGreen,
                uncheckedThumbColor = MutedGrey,
                uncheckedTrackColor = ObsidianBackground,
                uncheckedBorderColor = MutedGrey.copy(alpha = 0.5f)
            )
        )
    }
}

@Composable
private fun <T> SegmentedOptionRow(
    options: List<Pair<T, String>>,
    selected: T,
    testTagPrefix: String,
    onSelect: (T) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ObsidianBackground)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEachIndexed { index, (value, label) ->
            val isSelected = value == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isSelected) AccentGreen else Color.Transparent)
                    .clickable { onSelect(value) }
                    .testTag("${testTagPrefix}_$index"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (isSelected) ObsidianBackground else CrispText,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun BackgroundPickerRow(
    title: String,
    imagePath: String?,
    uploadLabel: String,
    removeLabel: String,
    uploadTag: String,
    removeTag: String,
    onPick: () -> Unit,
    onRemove: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ObsidianBackground.copy(alpha = 0.7f))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 2:3 thumbnail preview
        val thumbShape = RoundedCornerShape(8.dp)
        Box(
            modifier = Modifier
                .size(width = 36.dp, height = 54.dp)
                .clip(thumbShape)
                .background(GlassPanel)
                .border(1.dp, AccentGreen.copy(alpha = 0.45f), thumbShape),
            contentAlignment = Alignment.Center
        ) {
            if (imagePath != null) {
                AsyncImage(
                    model = File(imagePath),
                    contentDescription = stringResource(R.string.cd_bg_preview),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.PhotoLibrary,
                    contentDescription = null,
                    tint = MutedGrey,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = CrispText
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(CircleShape)
                        .background(AccentGreen)
                        .clickable(onClick = onPick)
                        .padding(horizontal = 14.dp)
                        .testTag(uploadTag),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = uploadLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = ObsidianBackground
                    )
                }

                if (imagePath != null) {
                    Box(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(CircleShape)
                            .background(DeepGreen.copy(alpha = 0.45f))
                            .border(1.dp, AccentGreen.copy(alpha = 0.4f), CircleShape)
                            .clickable(onClick = onRemove)
                            .padding(horizontal = 14.dp)
                            .testTag(removeTag),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = removeLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = CrispText
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BackupRestoreSection(
    isHinglish: Boolean,
    onExportCards: () -> Unit,
    onImportCards: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ObsidianBackground.copy(alpha = 0.7f))
            .padding(14.dp)
    ) {
        Text(
            text = stringResource(R.string.settings_backup_title),
            style = MaterialTheme.typography.bodyMedium,
            color = CrispText
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(
                if (isHinglish) R.string.settings_backup_subtitle_hi else R.string.settings_backup_subtitle
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MutedGrey
        )
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(CircleShape)
                    .background(AccentGreen)
                    .clickable(onClick = onExportCards)
                    .padding(horizontal = 12.dp)
                    .testTag("export_cards_button"),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.UploadFile,
                    contentDescription = null,
                    tint = ObsidianBackground,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(
                        if (isHinglish) R.string.action_export_cards_hi else R.string.action_export_cards
                    ),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = ObsidianBackground,
                    maxLines = 1
                )
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(CircleShape)
                    .background(DeepGreen.copy(alpha = 0.4f))
                    .border(1.dp, AccentGreen.copy(alpha = 0.5f), CircleShape)
                    .clickable(onClick = onImportCards)
                    .padding(horizontal = 12.dp)
                    .testTag("import_cards_button"),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = null,
                    tint = AccentGreen,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(
                        if (isHinglish) R.string.action_import_cards_hi else R.string.action_import_cards
                    ),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = CrispText,
                    maxLines = 1
                )
            }
        }
    }
}
