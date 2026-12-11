package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.BuildConfig
import com.example.R
import com.example.model.AppLanguage
import com.example.model.AppThemeMode
import com.example.model.PosterSettings
import com.example.model.RotationSpeed
import com.example.model.WatchingCardSize
import com.example.ui.theme.CrispText
import com.example.ui.theme.LocalSectionTheme
import com.example.ui.theme.ObsidianBackground
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val SheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
internal const val CREATOR_INSTAGRAM_URL = "https://www.instagram.com/raghav15rg?evlk=MWpleDNmNW4zZ2w3Zw=="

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
    onThemeModeChange: (AppThemeMode) -> Unit = {},
    onAutoRotateChange: (Boolean) -> Unit,
    onRotationSpeedChange: (RotationSpeed) -> Unit,
    onSideCardsBlurChange: (Boolean) -> Unit,
    onGlowRotationChange: (Boolean) -> Unit,
    onSoundEffectsChange: (Boolean) -> Unit = {},
    onWatchingCardSizeChange: (WatchingCardSize) -> Unit,
    onExportCards: () -> Unit,
    onImportCards: () -> Unit
) {
    BackHandler(enabled = isOpen) {
        onDismiss()
    }

    val sectionTheme = LocalSectionTheme.current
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
                    .background(ObsidianBackground.copy(alpha = sectionTheme.backdropScrimAlpha))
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
            val sectionTheme = LocalSectionTheme.current
            val topRimTintState = rememberUpdatedState(sectionTheme.accentTint)
            val density = LocalDensity.current
            val scope = rememberCoroutineScope()
            val scrollState = rememberScrollState()
            var sheetOffsetY by remember { mutableFloatStateOf(0f) }
            var settleJob by remember { mutableStateOf<Job?>(null) }
            var isHandleDragging by remember { mutableStateOf(false) }
            val latestOnDismiss by rememberUpdatedState(onDismiss)
            val dismissThresholdPx = with(density) { 100.dp.toPx() }
            val dismissVelocityPx = with(density) { 750.dp.toPx() }

            LaunchedEffect(isOpen) {
                if (isOpen) {
                    settleJob?.cancel()
                    sheetOffsetY = 0f
                    isHandleDragging = false
                }
            }

            fun settleSheet(velocityY: Float) {
                isHandleDragging = false
                if (sheetOffsetY >= dismissThresholdPx ||
                    (sheetOffsetY > 24f && velocityY >= dismissVelocityPx)
                ) {
                    settleJob?.cancel()
                    latestOnDismiss()
                } else if (sheetOffsetY > 0f) {
                    settleJob?.cancel()
                    settleJob = scope.launch {
                        animate(
                            initialValue = sheetOffsetY,
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        ) { value, _ ->
                            sheetOffsetY = value
                        }
                    }
                }
            }

            val nestedScrollConnection = remember(dismissThresholdPx, dismissVelocityPx) {
                object : NestedScrollConnection {
                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        if (sheetOffsetY > 0f && source == NestedScrollSource.UserInput) {
                            settleJob?.cancel()
                            val next = (sheetOffsetY + available.y).coerceAtLeast(0f)
                            val consumedY = next - sheetOffsetY
                            sheetOffsetY = next
                            isHandleDragging = next > 0f
                            return Offset(0f, consumedY)
                        }
                        return Offset.Zero
                    }

                    override fun onPostScroll(
                        consumed: Offset,
                        available: Offset,
                        source: NestedScrollSource
                    ): Offset {
                        if (available.y > 0f && source == NestedScrollSource.UserInput) {
                            settleJob?.cancel()
                            isHandleDragging = true
                            sheetOffsetY = (sheetOffsetY + available.y).coerceAtLeast(0f)
                            return Offset(0f, available.y)
                        }
                        return Offset.Zero
                    }

                    override suspend fun onPreFling(available: Velocity): Velocity {
                        if (sheetOffsetY > 0f) {
                            settleSheet(available.y)
                            return available
                        }
                        return Velocity.Zero
                    }

                    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                        if (sheetOffsetY > 0f) {
                            settleSheet(available.y)
                        }
                        return Velocity.Zero
                    }
                }
            }

            Column(
                modifier = Modifier
                    .widthIn(max = 440.dp)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .graphicsLayer {
                        translationY = sheetOffsetY
                    }
                    .clip(SheetShape)
                    .background(sectionTheme.panelBg)
                    .drawWithCache {
                        val cornerRadius = 28.dp.toPx().coerceAtMost(minOf(size.width, size.height) * 0.5f)
                        val strokePx = 1.dp.toPx()
                        val halfStroke = strokePx * 0.5f
                        val topRimPath = Path().apply {
                            arcTo(
                                rect = Rect(
                                    left = halfStroke,
                                    top = halfStroke,
                                    right = cornerRadius * 2f - halfStroke,
                                    bottom = cornerRadius * 2f - halfStroke
                                ),
                                startAngleDegrees = 180f,
                                sweepAngleDegrees = 90f,
                                forceMoveTo = true
                            )
                            lineTo(size.width - cornerRadius, halfStroke)
                            arcTo(
                                rect = Rect(
                                    left = size.width - cornerRadius * 2f + halfStroke,
                                    top = halfStroke,
                                    right = size.width - halfStroke,
                                    bottom = cornerRadius * 2f - halfStroke
                                ),
                                startAngleDegrees = 270f,
                                sweepAngleDegrees = 90f,
                                forceMoveTo = false
                            )
                        }
                        val topRimBrush = Brush.verticalGradient(
                            0f to topRimTintState.value.copy(alpha = 0.35f),
                            0.72f to topRimTintState.value.copy(alpha = 0.14f),
                            1f to Color.Transparent,
                            startY = 0f,
                            endY = cornerRadius
                        )
                        onDrawWithContent {
                            drawContent()
                            drawPath(
                                path = topRimPath,
                                brush = topRimBrush,
                                style = Stroke(width = strokePx)
                            )
                        }
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .nestedScroll(nestedScrollConnection)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
            ) {
                // Pinned top drag handle + title bar: swiping down anywhere here closes the sheet
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(dismissThresholdPx, dismissVelocityPx) {
                            val tracker = VelocityTracker()
                            var cumulativeDragY = 0f
                            detectVerticalDragGestures(
                                onDragStart = {
                                    settleJob?.cancel()
                                    isHandleDragging = true
                                    cumulativeDragY = sheetOffsetY
                                    tracker.resetTracking()
                                },
                                onDragEnd = {
                                    val velocityY = tracker.calculateVelocity().y
                                    settleSheet(velocityY)
                                },
                                onDragCancel = {
                                    settleSheet(0f)
                                },
                                onVerticalDrag = { change, dragAmount ->
                                    change.consume()
                                    cumulativeDragY += dragAmount
                                    tracker.addPosition(change.uptimeMillis, Offset(0f, cumulativeDragY))
                                    sheetOffsetY = (sheetOffsetY + dragAmount).coerceAtLeast(0f)
                                }
                            )
                        }
                        .padding(top = 12.dp, bottom = 10.dp)
                        .testTag("settings_drag_handle_area")
                ) {
                    // Drag handle pill (centered inside generous touch target)
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .size(width = if (isHandleDragging) 52.dp else 44.dp, height = 5.dp)
                            .clip(CircleShape)
                            .background(
                                if (isHandleDragging) sectionTheme.accentTint.copy(alpha = 0.85f)
                                else sectionTheme.secondaryText.copy(alpha = 0.45f)
                            )
                            .testTag("settings_drag_handle")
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
                            color = sectionTheme.primaryText
                        )
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(sectionTheme.surfaceElevated)
                                .testTag("settings_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.settings_close_cd),
                                tint = sectionTheme.primaryText
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(scrollState)
                        .padding(top = 4.dp, bottom = 16.dp)
                ) {

                val isHinglish = settings.language == AppLanguage.HINGLISH

                // 1. Language (English / Hinglish)
                Text(
                    text = stringResource(
                        if (isHinglish) R.string.settings_language_hi else R.string.settings_language
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    color = sectionTheme.secondaryText,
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

                // 2. Theme (Dark / White)
                Text(
                    text = stringResource(
                        if (isHinglish) R.string.settings_theme_hi else R.string.settings_theme
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    color = sectionTheme.secondaryText,
                    modifier = Modifier.padding(top = 12.dp, bottom = 8.dp)
                )
                SegmentedOptionRow(
                    options = listOf(
                        AppThemeMode.DARK to stringResource(R.string.theme_dark),
                        AppThemeMode.LIGHT to stringResource(R.string.theme_white)
                    ),
                    selected = settings.themeMode,
                    testTagPrefix = "theme_mode",
                    onSelect = onThemeModeChange
                )

                HorizontalDivider(
                    color = sectionTheme.secondaryText.copy(alpha = 0.2f),
                    modifier = Modifier.padding(vertical = 14.dp)
                )

                // 3. Favorites auto-rotate
                SettingsSwitchRow(
                    label = stringResource(R.string.settings_auto_rotate),
                    checked = settings.favoritesAutoRotate,
                    testTag = "switch_auto_rotate",
                    onCheckedChange = onAutoRotateChange
                )

                // 4. Rotation speed
                Text(
                    text = stringResource(R.string.settings_rotation_speed),
                    style = MaterialTheme.typography.titleSmall,
                    color = sectionTheme.secondaryText,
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
                    color = sectionTheme.secondaryText.copy(alpha = 0.2f),
                    modifier = Modifier.padding(vertical = 14.dp)
                )

                // 5. Side cards blur
                SettingsSwitchRow(
                    label = stringResource(R.string.settings_side_blur),
                    checked = settings.sideCardsBlur,
                    testTag = "switch_side_blur",
                    onCheckedChange = onSideCardsBlurChange
                )

                // 6. Background glow rotation
                SettingsSwitchRow(
                    label = stringResource(R.string.settings_glow_rotation),
                    checked = settings.glowRotation,
                    testTag = "switch_glow_rotation",
                    onCheckedChange = onGlowRotationChange
                )

                // 7. Card sound effects
                val isHinglishForSound = settings.language == AppLanguage.HINGLISH
                SettingsSwitchRow(
                    label = stringResource(
                        if (isHinglishForSound) R.string.settings_sound_effects_hi else R.string.settings_sound_effects
                    ),
                    checked = settings.soundEffects,
                    testTag = "switch_sound_effects",
                    onCheckedChange = onSoundEffectsChange
                )

                // 8. Watching card size
                Text(
                    text = stringResource(R.string.settings_watching_size),
                    style = MaterialTheme.typography.titleSmall,
                    color = sectionTheme.secondaryText,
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
                    color = sectionTheme.secondaryText.copy(alpha = 0.2f),
                    modifier = Modifier.padding(vertical = 14.dp)
                )

                // 7. Backup & Restore (Export / Import all cards)
                BackupRestoreSection(
                    isHinglish = isHinglish,
                    onExportCards = onExportCards,
                    onImportCards = onImportCards
                )

                HorizontalDivider(
                    color = sectionTheme.secondaryText.copy(alpha = 0.2f),
                    modifier = Modifier.padding(vertical = 14.dp)
                )

                // 8. About section with creator Raghav & Instagram link
                AboutCreatorSection(isHinglish = isHinglish)

                Spacer(modifier = Modifier.height(8.dp))
                }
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
    val sectionTheme = LocalSectionTheme.current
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
            color = sectionTheme.primaryText,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
            colors = SwitchDefaults.colors(
                checkedThumbColor = sectionTheme.switchCheckedThumb,
                checkedTrackColor = sectionTheme.switchCheckedTrack,
                checkedBorderColor = sectionTheme.switchCheckedBorder,
                uncheckedThumbColor = sectionTheme.secondaryText,
                uncheckedTrackColor = sectionTheme.switchUncheckedTrack,
                uncheckedBorderColor = sectionTheme.secondaryText.copy(alpha = 0.45f)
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
    val sectionTheme = LocalSectionTheme.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(sectionTheme.segmentedTrack)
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
                    .background(if (isSelected) sectionTheme.accentFill else Color.Transparent)
                    .then(
                        if (isSelected && sectionTheme.accentFillBorder.alpha > 0f) {
                            Modifier.border(
                                1.dp,
                                sectionTheme.accentFillBorder,
                                RoundedCornerShape(12.dp)
                            )
                        } else {
                            Modifier
                        }
                    )
                    .clickable { onSelect(value) }
                    .testTag("${testTagPrefix}_$index"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (isSelected) sectionTheme.onAccentFill else sectionTheme.primaryText,
                    maxLines = 1
                )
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
    val sectionTheme = LocalSectionTheme.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(sectionTheme.surfaceElevated)
            .padding(14.dp)
    ) {
        Text(
            text = stringResource(R.string.settings_backup_title),
            style = MaterialTheme.typography.bodyMedium,
            color = sectionTheme.primaryText
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(
                if (isHinglish) R.string.settings_backup_subtitle_hi else R.string.settings_backup_subtitle
            ),
            style = MaterialTheme.typography.bodySmall,
            color = sectionTheme.secondaryText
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
                    .background(sectionTheme.accentFill)
                    .then(
                        if (sectionTheme.accentFillBorder.alpha > 0f) {
                            Modifier.border(1.dp, sectionTheme.accentFillBorder, CircleShape)
                        } else {
                            Modifier
                        }
                    )
                    .clickable(onClick = onExportCards)
                    .padding(horizontal = 12.dp)
                    .testTag("export_cards_button"),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_upload_file),
                    contentDescription = null,
                    tint = sectionTheme.onAccentFill,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(
                        if (isHinglish) R.string.action_export_cards_hi else R.string.action_export_cards
                    ),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = sectionTheme.onAccentFill,
                    maxLines = 1
                )
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(CircleShape)
                    .background(
                        if (sectionTheme.isLight) sectionTheme.deepContainer
                        else sectionTheme.deepContainer.copy(alpha = 0.48f)
                    )
                    .border(1.dp, sectionTheme.accentTint.copy(alpha = 0.5f), CircleShape)
                    .clickable(onClick = onImportCards)
                    .padding(horizontal = 12.dp)
                    .testTag("import_cards_button"),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_download),
                    contentDescription = null,
                    tint = sectionTheme.accentTint,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(
                        if (isHinglish) R.string.action_import_cards_hi else R.string.action_import_cards
                    ),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = sectionTheme.onDeepContainer,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun AboutCreatorSection(
    isHinglish: Boolean
) {
    val sectionTheme = LocalSectionTheme.current
    val context = LocalContext.current
    val instagramBrush = remember {
        Brush.linearGradient(
            colors = listOf(
                Color(0xFFF58529),
                Color(0xFFDD2A7B),
                Color(0xFF8134AF)
            )
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(sectionTheme.surfaceElevated)
            .padding(14.dp)
            .testTag("settings_about_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(
                    if (isHinglish) R.string.settings_about_title_hi else R.string.settings_about_title
                ),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = sectionTheme.secondaryText
            )
            Text(
                text = "v${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.labelSmall,
                color = sectionTheme.secondaryText
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_about_creator_name),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = sectionTheme.primaryText,
                    modifier = Modifier.testTag("about_creator_name")
                )
                Text(
                    text = stringResource(R.string.settings_about_creator_label),
                    style = MaterialTheme.typography.bodySmall,
                    color = sectionTheme.secondaryText
                )
            }

            Row(
                modifier = Modifier
                    .height(48.dp)
                    .clip(CircleShape)
                    .background(
                        if (sectionTheme.isLight) sectionTheme.deepContainer
                        else sectionTheme.deepContainer.copy(alpha = 0.55f)
                    )
                    .border(1.dp, sectionTheme.accentTint.copy(alpha = 0.5f), CircleShape)
                    .clickable {
                        runCatching {
                            val intent = Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse(CREATOR_INSTAGRAM_URL)
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(intent)
                        }
                    }
                    .padding(start = 8.dp, end = 14.dp)
                    .testTag("about_instagram_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(instagramBrush),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_instagram),
                        contentDescription = stringResource(R.string.cd_instagram_follow),
                        tint = CrispText,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.settings_about_instagram_follow),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = sectionTheme.onDeepContainer,
                    maxLines = 1
                )
            }
        }
    }
}
