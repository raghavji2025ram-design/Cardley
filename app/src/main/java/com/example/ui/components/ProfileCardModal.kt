package com.example.ui.components

import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.widget.ImageView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.model.FavoriteBannerOption
import com.example.model.MediaCategory
import com.example.model.UserProfile
import com.example.ui.theme.CrispText
import com.example.ui.theme.GlassPanel
import com.example.ui.theme.LocalSectionTheme
import com.example.ui.theme.ObsidianBackground
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val ProfileCardOuterShape = RoundedCornerShape(28.dp)
private val ProfileBannerShape = RoundedCornerShape(20.dp)
private val BannerPickerThumbShape = RoundedCornerShape(14.dp)

@Composable
fun ProfileCardModal(
    isOpen: Boolean,
    userProfile: UserProfile,
    totalCardsCount: Int,
    favoriteBannerOptions: List<FavoriteBannerOption>,
    isSavingCard: Boolean,
    isHinglish: Boolean,
    reducedMotion: Boolean,
    onSelectBanner: (cardId: String, imagePath: String) -> Unit,
    onClearBanner: () -> Unit,
    onEditProfile: () -> Unit,
    onSwipeSaveAndShare: () -> Unit,
    onDismiss: () -> Unit
) {
    var isBannerPickerOpen by remember(isOpen) { mutableStateOf(false) }

    BackHandler(enabled = isOpen) {
        if (isBannerPickerOpen) {
            isBannerPickerOpen = false
        } else {
            onDismiss()
        }
    }

    val sectionTheme = LocalSectionTheme.current
    val resolvedBannerPath = remember(userProfile.bannerCardId, userProfile.bannerImagePath, favoriteBannerOptions) {
        val fromFavorites = userProfile.bannerCardId?.let { id ->
            favoriteBannerOptions.firstOrNull { it.card.id == id }?.imagePath
        }
        val candidate = fromFavorites ?: userProfile.bannerImagePath
        candidate?.takeIf { File(it).exists() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(33f),
        contentAlignment = Alignment.Center
    ) {
        AnimatedVisibility(
            visible = isOpen,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianBackground.copy(alpha = sectionTheme.backdropScrimAlpha.coerceAtLeast(0.76f)))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            if (isBannerPickerOpen) {
                                isBannerPickerOpen = false
                            } else {
                                onDismiss()
                            }
                        }
                    )
                    .testTag("profile_card_backdrop")
            )
        }

        AnimatedVisibility(
            visible = isOpen,
            enter = if (reducedMotion) fadeIn() else scaleIn(initialScale = 0.94f) + fadeIn(),
            exit = if (reducedMotion) fadeOut() else scaleOut(targetScale = 0.94f) + fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 16.dp)
                    .widthIn(max = 396.dp)
                    .fillMaxWidth()
                    .clip(ProfileCardOuterShape)
                    .background(sectionTheme.panelBg)
                    .border(1.2.dp, sectionTheme.subtleBorder, ProfileCardOuterShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .padding(16.dp)
                    .testTag("profile_card_modal")
            ) {
                if (isBannerPickerOpen) {
                    FavoriteBannerPickerContent(
                        options = favoriteBannerOptions,
                        selectedCardId = userProfile.bannerCardId,
                        hasActiveBanner = resolvedBannerPath != null,
                        isHinglish = isHinglish,
                        onSelectOption = { option ->
                            onSelectBanner(option.card.id, option.imagePath)
                            isBannerPickerOpen = false
                        },
                        onClearBanner = {
                            onClearBanner()
                            isBannerPickerOpen = false
                        },
                        onClose = { isBannerPickerOpen = false }
                    )
                } else {
                    ProfileCardMainContent(
                        isOpen = isOpen,
                        userProfile = userProfile,
                        resolvedBannerPath = resolvedBannerPath,
                        totalCardsCount = totalCardsCount,
                        isSavingCard = isSavingCard,
                        isHinglish = isHinglish,
                        reducedMotion = reducedMotion,
                        onBannerClick = { isBannerPickerOpen = true },
                        onEditProfile = onEditProfile,
                        onSwipeSaveAndShare = onSwipeSaveAndShare,
                        onDismiss = onDismiss
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileCardMainContent(
    isOpen: Boolean,
    userProfile: UserProfile,
    resolvedBannerPath: String?,
    totalCardsCount: Int,
    isSavingCard: Boolean,
    isHinglish: Boolean,
    reducedMotion: Boolean,
    onBannerClick: () -> Unit,
    onEditProfile: () -> Unit,
    onSwipeSaveAndShare: () -> Unit,
    onDismiss: () -> Unit
) {
    val sectionTheme = LocalSectionTheme.current
    val context = LocalContext.current
    val bannerHeight = 148.dp
    val avatarSize = 88.dp

    Column(
        modifier = Modifier.fillMaxWidth()
    ) {
        // Banner (Red circle) + Overlapping 1:1 PP (Yellow circle)
        Box(
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(bannerHeight)
                    .clip(ProfileBannerShape)
                    .background(ObsidianBackground)
                    .border(1.dp, sectionTheme.subtleBorder, ProfileBannerShape)
                    .clickable(onClick = onBannerClick)
                    .testTag("profile_card_banner"),
                contentAlignment = Alignment.Center
            ) {
                if (resolvedBannerPath != null) {
                    val bannerRequest = remember(resolvedBannerPath, context) {
                        ImageRequest.Builder(context)
                            .data(File(resolvedBannerPath))
                            .crossfade(false)
                            .build()
                    }
                    AsyncImage(
                        model = bannerRequest,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    // Subtle bottom scrim so overlapping avatar rim stays crisp
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color.Transparent,
                                    0.58f to Color.Transparent,
                                    1.0f to ObsidianBackground.copy(alpha = 0.42f)
                                )
                            )
                    )
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(10.dp)
                            .height(28.dp)
                            .clip(CircleShape)
                            .background(ObsidianBackground.copy(alpha = 0.72f))
                            .border(1.dp, CrispText.copy(alpha = 0.25f), CircleShape)
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_photo),
                            contentDescription = null,
                            tint = CrispText,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = stringResource(
                                if (isHinglish) R.string.profile_banner_change_hi else R.string.profile_banner_change
                            ),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp
                            ),
                            color = CrispText
                        )
                    }
                } else {
                    DefaultBannerGif(
                        reducedMotion = reducedMotion,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color.Transparent,
                                    0.60f to Color.Transparent,
                                    1.0f to ObsidianBackground.copy(alpha = 0.45f)
                                )
                            )
                    )
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(ObsidianBackground.copy(alpha = 0.68f))
                            .border(1.dp, CrispText.copy(alpha = 0.30f), CircleShape)
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                            .testTag("profile_card_add_banner_chip"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = CrispText,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(
                                if (isHinglish) R.string.profile_banner_add_hi else R.string.profile_banner_add
                            ),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = CrispText,
                            maxLines = 1
                        )
                    }
                }

                // Close button at top-right of banner (48dp touch target)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDismiss)
                        .testTag("profile_card_close_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(ObsidianBackground.copy(alpha = 0.56f))
                            .border(1.dp, CrispText.copy(alpha = 0.26f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_close_profile_card),
                            tint = CrispText,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Overlapping 1:1 Circle Profile Picture (Yellow circle)
            val avatarFile = userProfile.avatarPath?.let(::File)?.takeIf { it.exists() }
            Box(
                modifier = Modifier
                    .padding(top = bannerHeight - (avatarSize / 2), start = 14.dp)
                    .size(avatarSize)
                    .aspectRatio(1f)
                    .clip(CircleShape)
                    .background(sectionTheme.panelBg)
                    .padding(4.dp)
                    .clip(CircleShape)
                    .background(sectionTheme.surfaceElevated)
                    .border(1.2.dp, sectionTheme.accentTint.copy(alpha = 0.48f), CircleShape)
                    .testTag("profile_card_avatar"),
                contentAlignment = Alignment.Center
            ) {
                if (avatarFile != null) {
                    val avatarRequest = remember(avatarFile.absolutePath, context) {
                        ImageRequest.Builder(context)
                            .data(avatarFile)
                            .crossfade(false)
                            .build()
                    }
                    AsyncImage(
                        model = avatarRequest,
                        contentDescription = stringResource(R.string.cd_user_profile_avatar),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (userProfile.fullName.isNotBlank()) {
                    Text(
                        text = userProfile.initials,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = sectionTheme.accentTint
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Person,
                        contentDescription = stringResource(R.string.cd_user_profile_avatar),
                        tint = sectionTheme.accentTint,
                        modifier = Modifier.size(36.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Name & Handle (Blue circle) on left + Total Cards pill & Edit button (Black circle) on right
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = userProfile.fullName.ifBlank { stringResource(R.string.app_name) },
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp
                    ),
                    color = sectionTheme.primaryText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("profile_card_name")
                )
                Text(
                    text = userProfile.handle,
                    style = MaterialTheme.typography.bodySmall,
                    color = sectionTheme.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("profile_card_handle")
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val countPillBg = if (sectionTheme.isLight) sectionTheme.primaryText else sectionTheme.accentFill
                val countPillText = if (sectionTheme.isLight) sectionTheme.panelBg else sectionTheme.onAccentFill
                val cardsCountLabel = if (totalCardsCount == 1) {
                    stringResource(R.string.profile_cards_single)
                } else {
                    stringResource(R.string.profile_cards_plural, totalCardsCount)
                }
                Box(
                    modifier = Modifier
                        .height(38.dp)
                        .clip(CircleShape)
                        .background(countPillBg)
                        .padding(horizontal = 15.dp)
                        .testTag("profile_card_count_badge"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = cardsCountLabel,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = countPillText,
                        maxLines = 1
                    )
                }

                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onEditProfile)
                        .testTag("profile_card_edit_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(sectionTheme.surfaceElevated)
                            .border(1.dp, sectionTheme.subtleBorder, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = stringResource(R.string.cd_edit_profile),
                            tint = sectionTheme.primaryText,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Pink stats area intentionally omitted as requested by user

        Spacer(modifier = Modifier.height(16.dp))

        HorizontalDivider(
            color = sectionTheme.subtleBorder.copy(alpha = 0.6f),
            thickness = 1.dp
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Bottom Swipe to Save & Share pill (Cyan circle)
        SwipeToSaveSharePill(
            resetKey = isOpen,
            isSaving = isSavingCard,
            promptText = stringResource(
                if (isHinglish) R.string.swipe_save_share_prompt_hi else R.string.swipe_save_share_prompt
            ),
            doneText = stringResource(
                if (isHinglish) R.string.swipe_save_share_done_hi else R.string.swipe_save_share_done
            ),
            reducedMotion = reducedMotion,
            onSwiped = onSwipeSaveAndShare,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun FavoriteBannerPickerContent(
    options: List<FavoriteBannerOption>,
    selectedCardId: String?,
    hasActiveBanner: Boolean,
    isHinglish: Boolean,
    onSelectOption: (FavoriteBannerOption) -> Unit,
    onClearBanner: () -> Unit,
    onClose: () -> Unit
) {
    val sectionTheme = LocalSectionTheme.current
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 240.dp, max = 460.dp)
            .testTag("favorite_banner_picker")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(
                    if (isHinglish) R.string.profile_banner_picker_title_hi else R.string.profile_banner_picker_title
                ),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = sectionTheme.primaryText,
                modifier = Modifier.weight(1f)
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (hasActiveBanner) {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onClearBanner)
                            .testTag("banner_picker_clear_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .height(34.dp)
                                .clip(CircleShape)
                                .background(sectionTheme.surfaceElevated)
                                .border(1.dp, sectionTheme.subtleBorder, CircleShape)
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(
                                    if (isHinglish) R.string.profile_banner_clear_hi else R.string.profile_banner_clear
                                ),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = sectionTheme.secondaryText
                            )
                        }
                    }
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(sectionTheme.surfaceElevated)
                        .testTag("banner_picker_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cd_close_profile_card),
                        tint = sectionTheme.primaryText
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (options.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 28.dp, horizontal = 14.dp)
                    .testTag("banner_picker_empty"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = null,
                    tint = sectionTheme.accentTint,
                    modifier = Modifier.size(34.dp)
                )
                Text(
                    text = stringResource(
                        if (isHinglish) R.string.profile_banner_picker_empty_hi else R.string.profile_banner_picker_empty
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = sectionTheme.secondaryText,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(
                    items = options,
                    key = { "${it.category.name}_${it.card.id}" }
                ) { option ->
                    val isSelected = option.card.id == selectedCardId
                    val categoryLabel = stringResource(
                        when (option.category) {
                            MediaCategory.ANIME -> R.string.category_anime
                            MediaCategory.SERIES -> R.string.category_series
                            MediaCategory.MOVIE -> R.string.category_movie
                            MediaCategory.ANIMATED -> R.string.category_animated
                        }
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(BannerPickerThumbShape)
                            .background(sectionTheme.surfaceElevated)
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) sectionTheme.accentTint else sectionTheme.subtleBorder,
                                shape = BannerPickerThumbShape
                            )
                            .clickable { onSelectOption(option) }
                            .padding(6.dp)
                            .testTag("banner_option_${option.card.id}"),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1.55f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(ObsidianBackground)
                        ) {
                            val req = remember(option.imagePath, context) {
                                ImageRequest.Builder(context)
                                    .data(File(option.imagePath))
                                    .crossfade(false)
                                    .build()
                            }
                            AsyncImage(
                                model = req,
                                contentDescription = option.card.title.ifBlank { categoryLabel },
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            if (isSelected) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(6.dp)
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(sectionTheme.accentFill),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = sectionTheme.onAccentFill,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = option.card.title.ifBlank { categoryLabel },
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = sectionTheme.primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = categoryLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = sectionTheme.secondaryText,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DefaultBannerGif(
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val decodedDrawable by produceState<Drawable?>(initialValue = null, context) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val source = ImageDecoder.createSource(context.resources, R.raw.default_profile_banner)
                    ImageDecoder.decodeDrawable(source)
                }.getOrNull()
            }
        }
        val activeDrawable = decodedDrawable
        if (activeDrawable != null) {
            DisposableEffect(activeDrawable, reducedMotion) {
                val anim = activeDrawable as? AnimatedImageDrawable
                if (anim != null) {
                    anim.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                    if (reducedMotion) anim.stop() else anim.start()
                }
                onDispose {
                    anim?.stop()
                }
            }
            AndroidView(
                factory = { ctx ->
                    ImageView(ctx).apply {
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        isClickable = false
                        isFocusable = false
                        setBackgroundColor(android.graphics.Color.parseColor("#06070A"))
                        setImageDrawable(activeDrawable)
                    }
                },
                update = { view ->
                    if (view.drawable !== activeDrawable) {
                        view.setImageDrawable(activeDrawable)
                    }
                    val anim = activeDrawable as? AnimatedImageDrawable
                    if (anim != null) {
                        if (reducedMotion) {
                            anim.stop()
                        } else if (!anim.isRunning) {
                            anim.start()
                        }
                    }
                },
                modifier = modifier.background(Color(0xFF06070A))
            )
            return
        }
    }

    val fallbackBitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(initialValue = null, context) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                context.resources.openRawResource(R.raw.default_profile_banner).use { stream ->
                    BitmapFactory.decodeStream(stream)?.asImageBitmap()
                }
            }.getOrNull()
        }
    }
    val bmp = fallbackBitmap
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.background(Color(0xFF06070A))
        )
    } else {
        Box(modifier = modifier.background(Color(0xFF06070A)))
    }
}

@Composable
private fun SwipeToSaveSharePill(
    resetKey: Boolean,
    isSaving: Boolean,
    promptText: String,
    doneText: String,
    reducedMotion: Boolean,
    onSwiped: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val latestOnSwiped by rememberUpdatedState(onSwiped)
    val latestReducedMotion by rememberUpdatedState(reducedMotion)

    val pillHeight = 54.dp
    val knobPadding = 4.dp
    val knobSize = pillHeight - (knobPadding * 2)
    val knobSizePx = with(density) { knobSize.toPx() }
    val knobPaddingPx = with(density) { knobPadding.toPx() }

    var pillWidthPx by remember(resetKey) { mutableIntStateOf(0) }
    var isCompleted by remember(resetKey) { mutableStateOf(false) }
    var isActivelyDragging by remember(resetKey) { mutableStateOf(false) }
    var dragKnobOffsetPx by remember(resetKey) { mutableFloatStateOf(0f) }
    val animKnobOffsetPx = remember(resetKey) { Animatable(0f) }

    LaunchedEffect(resetKey) {
        isCompleted = false
        isActivelyDragging = false
        dragKnobOffsetPx = 0f
        animKnobOffsetPx.snapTo(0f)
    }

    // Return knob smoothly to 0f BEFORE swapping label back to promptText so text & knob never overlap
    LaunchedEffect(isCompleted, isSaving) {
        if (isCompleted && !isSaving) {
            delay(1400L)
            dragKnobOffsetPx = 0f
            if (latestReducedMotion) {
                animKnobOffsetPx.snapTo(0f)
            } else {
                animKnobOffsetPx.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            }
            isCompleted = false
        }
    }

    val sectionTheme = LocalSectionTheme.current
    val pillBgColor by animateColorAsState(
        targetValue = if (isCompleted) sectionTheme.accentFill else Color.Transparent,
        animationSpec = if (reducedMotion) snap() else tween(220),
        label = "save_share_pill_bg"
    )

    val trackBrush = remember {
        Brush.horizontalGradient(
            colors = listOf(ObsidianBackground, GlassPanel)
        )
    }

    val borderColor = if (isCompleted) {
        sectionTheme.accentTint
    } else {
        sectionTheme.subtleBorder.copy(alpha = 0.7f)
    }

    val maxTravelPx = (pillWidthPx - knobSizePx - (knobPaddingPx * 2f)).coerceAtLeast(1f)
    val currentKnobOffset = if (isActivelyDragging) dragKnobOffsetPx else animKnobOffsetPx.value
    val dragProgress = (currentKnobOffset / maxTravelPx).coerceIn(0f, 1f)
    val promptAlpha = if (isCompleted) 1f else (1f - dragProgress * 1.45f).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .height(pillHeight)
            .onSizeChanged { pillWidthPx = it.width }
            .pointerInput(resetKey, knobSize) {
                val knobHalfPx = knobSizePx * 0.5f
                val dragSlopPx = with(density) { 6.dp.toPx() }
                val catchUpDistancePx = with(density) { 26.dp.toPx() }

                awaitEachGesture {
                    val down = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Main
                    )
                    if (isCompleted || isSaving) return@awaitEachGesture

                    val travelPx = (size.width - knobSizePx - (knobPaddingPx * 2f)).coerceAtLeast(1f)
                    val startX = down.position.x
                    val startedOnKnob = startX <= (knobSizePx + knobPaddingPx * 3f)
                    var totalDragX = 0f
                    var totalAbsY = 0f
                    var axisLocked: Boolean? = null
                    var completedDuringGesture = false

                    scope.launch { animKnobOffsetPx.stop() }

                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break

                        val dx = change.position.x - change.previousPosition.x
                        val dy = change.position.y - change.previousPosition.y
                        totalDragX = (totalDragX + dx).coerceAtLeast(0f)
                        totalAbsY += abs(dy)

                        if (axisLocked == null) {
                            val absX = abs(change.position.x - startX)
                            if (absX > dragSlopPx || totalAbsY > dragSlopPx) {
                                axisLocked = (change.position.x - startX) > dragSlopPx && absX >= totalAbsY
                                if (axisLocked == true) {
                                    isActivelyDragging = true
                                }
                            }
                        }

                        if (axisLocked == false) {
                            break
                        }

                        if (axisLocked == true && !completedDuringGesture) {
                            change.consume()
                            val rawDragOffset = totalDragX.coerceIn(0f, travelPx)
                            val nextOffset = if (startedOnKnob) {
                                rawDragOffset
                            } else {
                                val pointerTarget = (change.position.x - knobHalfPx).coerceIn(0f, travelPx)
                                val blend = (totalDragX / catchUpDistancePx).coerceIn(0f, 1f)
                                maxOf(rawDragOffset, pointerTarget * blend)
                            }
                            dragKnobOffsetPx = nextOffset

                            if (nextOffset >= travelPx * 0.82f) {
                                completedDuringGesture = true
                                isCompleted = true
                                isActivelyDragging = false
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                scope.launch {
                                    animKnobOffsetPx.snapTo(nextOffset)
                                    if (latestReducedMotion) {
                                        animKnobOffsetPx.snapTo(travelPx)
                                    } else {
                                        animKnobOffsetPx.animateTo(
                                            targetValue = travelPx,
                                            animationSpec = tween(140)
                                        )
                                    }
                                }
                                latestOnSwiped()
                            }
                        }
                    }

                    if (!completedDuringGesture && !isCompleted) {
                        val releaseOffset = if (isActivelyDragging) dragKnobOffsetPx else animKnobOffsetPx.value
                        isActivelyDragging = false
                        dragKnobOffsetPx = 0f
                        scope.launch {
                            animKnobOffsetPx.snapTo(releaseOffset)
                            if (latestReducedMotion) {
                                animKnobOffsetPx.snapTo(0f)
                            } else {
                                animKnobOffsetPx.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                )
                            }
                        }
                    }
                }
            }
            .clip(CircleShape)
            .background(brush = trackBrush)
            .background(pillBgColor)
            .border(width = 1.dp, color = borderColor, shape = CircleShape)
            .testTag("profile_card_swipe_save_share"),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text = if (isCompleted) doneText else promptText,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.25.sp,
                fontSize = 11.5.sp
            ),
            color = if (isCompleted) sectionTheme.onAccentFill else CrispText.copy(alpha = 0.94f),
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center)
                .padding(horizontal = knobSize + 10.dp)
                .graphicsLayer { alpha = promptAlpha }
        )

        Box(
            modifier = Modifier
                .padding(start = knobPadding)
                .size(knobSize)
                .graphicsLayer {
                    translationX = currentKnobOffset
                }
                .clip(CircleShape)
                .background(if (isCompleted) sectionTheme.onAccentFill else CrispText),
            contentAlignment = Alignment.Center
        ) {
            if (isSaving) {
                CircularProgressIndicator(
                    color = sectionTheme.onAccentCircleIcon,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(20.dp)
                )
            } else {
                Icon(
                    imageVector = if (isCompleted) {
                        Icons.Rounded.Check
                    } else {
                        Icons.AutoMirrored.Rounded.ArrowForward
                    },
                    contentDescription = null,
                    tint = if (isCompleted) sectionTheme.onAccentCircleIcon else ObsidianBackground,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}
