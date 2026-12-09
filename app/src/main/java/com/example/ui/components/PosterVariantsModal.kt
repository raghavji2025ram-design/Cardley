package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.example.R
import com.example.model.PosterSearchResult
import com.example.model.PosterVariant
import com.example.ui.theme.CrispText
import com.example.ui.theme.LocalSectionTheme
import com.example.ui.theme.ObsidianBackground

private val VariantsModalShape = RoundedCornerShape(26.dp)
private val VariantTileShape = RoundedCornerShape(16.dp)

@Composable
fun PosterVariantsModal(
    target: PosterSearchResult?,
    variants: List<PosterVariant>,
    selectedVariantUrl: String,
    isLoading: Boolean,
    isAdded: Boolean,
    isAdding: Boolean,
    isHinglish: Boolean,
    reducedMotion: Boolean,
    onSelectVariant: (String) -> Unit,
    onDismiss: () -> Unit,
    onAddSelectedVariant: () -> Unit
) {
    BackHandler(enabled = target != null) {
        onDismiss()
    }

    val sectionTheme = LocalSectionTheme.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(32f),
        contentAlignment = Alignment.Center
    ) {
        AnimatedVisibility(
            visible = target != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianBackground.copy(alpha = 0.78f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
                    .testTag("variants_backdrop")
            )
        }

        AnimatedVisibility(
            visible = target != null,
            enter = scaleIn(initialScale = 0.94f) + fadeIn(),
            exit = scaleOut(targetScale = 0.94f) + fadeOut()
        ) {
            val activeTarget = target ?: return@AnimatedVisibility
            val promptText = stringResource(
                if (isHinglish) R.string.swipe_watching_prompt_hi else R.string.swipe_watching_prompt
            )
            val addingText = stringResource(R.string.swipe_watching_adding)
            val addedText = stringResource(
                if (isHinglish) R.string.swipe_watching_added_hi else R.string.swipe_watching_added
            )

            Column(
                modifier = Modifier
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 20.dp)
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .fillMaxHeight(0.84f)
                    .clip(VariantsModalShape)
                    .background(sectionTheme.panelBg)
                    .border(
                        width = 1.2.dp,
                        color = sectionTheme.accentTint.copy(alpha = 0.42f),
                        shape = VariantsModalShape
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .testTag("variants_modal_card")
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(
                                if (isHinglish) R.string.variants_sheet_title_hi else R.string.variants_sheet_title
                            ),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = sectionTheme.accentTint
                        )
                        Text(
                            text = activeTarget.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = sectionTheme.primaryText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(
                                    color = sectionTheme.accentTint,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = stringResource(
                                        if (isHinglish) R.string.variants_loading_hi else R.string.variants_loading
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = sectionTheme.secondaryText
                                )
                            } else if (variants.size <= 1) {
                                Text(
                                    text = stringResource(
                                        if (isHinglish) R.string.variants_single_note_hi else R.string.variants_single_note
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = sectionTheme.secondaryText
                                )
                            } else {
                                Text(
                                    text = stringResource(
                                        if (isHinglish) R.string.variants_count_label_hi else R.string.variants_count_label,
                                        variants.size
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = sectionTheme.secondaryText
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(sectionTheme.surfaceElevated)
                            .border(1.dp, sectionTheme.subtleBorder, CircleShape)
                            .testTag("variants_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_close_variants),
                            tint = sectionTheme.primaryText
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // 2-column grid of poster variants
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("variants_grid"),
                    contentPadding = PaddingValues(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(
                        items = variants,
                        key = { _, variant -> "${variant.id}_${variant.posterUrl}" }
                    ) { index, variant ->
                        VariantPosterTile(
                            variant = variant,
                            isSelected = variant.posterUrl == selectedVariantUrl,
                            testTag = "variant_card_$index",
                            onSelect = { onSelectVariant(variant.posterUrl) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                SwipeToWatchingPill(
                    resultId = "${activeTarget.id}_variant_add",
                    cardWidth = 300.dp,
                    isAdded = isAdded,
                    isAdding = isAdding,
                    promptText = promptText,
                    addingText = addingText,
                    addedText = addedText,
                    reducedMotion = reducedMotion,
                    onSwiped = onAddSelectedVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("variants_swipe_to_experience")
                )
            }
        }
    }
}

@Composable
private fun VariantPosterTile(
    variant: PosterVariant,
    isSelected: Boolean,
    testTag: String,
    onSelect: () -> Unit
) {
    val sectionTheme = LocalSectionTheme.current
    val haptic = LocalHapticFeedback.current

    val context = androidx.compose.ui.platform.LocalContext.current
    val posterRequest = remember(variant.posterUrl, context) {
        coil.request.ImageRequest.Builder(context)
            .data(variant.posterUrl)
            .crossfade(120)
            .build()
    }
    val bottomScrim = remember {
        Brush.verticalGradient(
            0f to Color.Transparent,
            0.66f to Color.Transparent,
            1f to ObsidianBackground.copy(alpha = 0.88f)
        )
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(2f / 3f)
            .clip(VariantTileShape)
            .background(ObsidianBackground)
            .border(
                width = if (isSelected) 2.5.dp else 1.dp,
                color = if (isSelected) sectionTheme.accentTint else sectionTheme.subtleBorder,
                shape = VariantTileShape
            )
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onSelect()
            }
            .testTag(testTag)
    ) {
        AsyncImage(
            model = posterRequest,
            contentDescription = variant.label,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(bottomScrim)
        )

        if (isSelected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(sectionTheme.accentFill)
                    .border(1.dp, CrispText.copy(alpha = 0.7f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = sectionTheme.onAccentFill,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 7.dp)
        ) {
            Text(
                text = variant.label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 11.sp
                ),
                color = if (isSelected) sectionTheme.accentTint else CrispText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
