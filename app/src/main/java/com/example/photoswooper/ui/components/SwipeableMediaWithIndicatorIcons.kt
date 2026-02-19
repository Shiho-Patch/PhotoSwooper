/*
 * SPDX-FileCopyrightText: 2025 Loowiz <loowiz@envs.net>
 *
 *  SPDX-License-Identifier: AGPL-3.0-only
 */

package com.example.photoswooper.ui.components

import android.content.res.Resources
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.snapTo
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.example.photoswooper.R
import com.example.photoswooper.data.BooleanPreference
import com.example.photoswooper.data.models.Media
import com.example.photoswooper.data.models.MediaStatus
import com.example.photoswooper.data.models.MediaType
import com.example.photoswooper.dataStore
import com.example.photoswooper.player
import com.example.photoswooper.ui.viewmodels.MainViewModel
import com.example.photoswooper.ui.viewmodels.defaultEntryAnimationSpec
import com.example.photoswooper.utils.DataStoreInterface
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

/** Shrinking multiplier to apply to the media whilst it is being dragged/swiped  */
const val imageScaleWhileDragging = 0.8f

/**
 * Composable function containing a swipeable & zoomable image, with icons behind it showing what each swipe does
 *
 * @param media The [Media] to be displayed.
 * @param anchoredDraggableState The [AnchoredDraggableState] object for handling swipe gestures.
 */
@Composable
fun SwipeableMediaWithIndicatorIcons(
    media: Media,
    viewModel: MainViewModel,
    imageLoader: ImageLoader,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val reduceAnimations by DataStoreInterface(LocalContext.current.dataStore)
        .getBooleanSettingValue(BooleanPreference.REDUCE_ANIMATIONS.setting).collectAsState(false)
    val uiState by viewModel.uiState.collectAsState()
    val currentMediaItem =
        try {
            uiState.mediaItems[uiState.currentIndex]
        } catch (_: IndexOutOfBoundsException) {
            null
        }

    /** The id of the most recently loaded image
     *
     * Used to ensure the image that is loaded is actually a new one crazy haptic feedback on configuration change */
    var cachedMediaId by rememberSaveable { mutableLongStateOf(0) }
    /** Alpha used to give the illusion of a photo swiping away and disappearing*/
    var alphaValue by remember { mutableFloatStateOf(1f) }
    var indicatorIconsAlpha by remember { mutableFloatStateOf(0f) }

    /** Whether to display a hint to "release to delete" */
    var displayDeleteHint by remember { mutableStateOf(false) }
    /** Whether to display a hint to "release to keep" */
    var displayKeepHint by remember { mutableStateOf(false) }

    // Variables used for zooming
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var zoomOffset by remember { mutableStateOf(Offset.Zero) }
    val animatedOffset = animateOffsetAsState(zoomOffset)
    val animatedScale = animateFloatAsState(targetValue = zoomScale)
    val swipingEnabled = zoomScale == 1f
    var currentlySwiping by remember { mutableStateOf(false) }

    // Show "reset zoom" button if currently zooming
    val resetZoomButtonScale: Float by animateFloatAsState(
        if (zoomScale != 1f) 1f else 0f,
        animationSpec = defaultEntryAnimationSpec
    )

    // Perform haptic feedback based on whether a new media item has been loaded (i.e. not a reload from config change)
    LaunchedEffect(uiState.mediaReady) {
        if (uiState.mediaReady) {
            coroutineScope.launch {
                if (cachedMediaId != media.id) {
                    cachedMediaId = media.id
                    view.performHapticFeedback(
                        HapticFeedbackConstants.CLOCK_TICK
                    )
                }
            }
        }
    }

    val draggableInteractionSource = remember { MutableInteractionSource() }
    /* State of media's dragged position (dragging photo/video left/right) */
    val horizontalAnchoredDraggableState = remember {
        AnchoredDraggableState(
            initialValue = HorizontalDragAnchors.Center,
            anchors = DraggableAnchors {
                HorizontalDragAnchors.Left at HorizontalDragAnchors.Left.offset
                HorizontalDragAnchors.Center at HorizontalDragAnchors.Center.offset
                HorizontalDragAnchors.Right at HorizontalDragAnchors.Right.offset
            },
        )
    }
    /* State of media's vertically dragged position */
    val verticalAnchoredDraggableState = remember {
        AnchoredDraggableState(
            initialValue = VerticalDragAnchors.Center,
            anchors = DraggableAnchors {
                VerticalDragAnchors.Top at VerticalDragAnchors.Top.offset
                VerticalDragAnchors.Center at VerticalDragAnchors.Center.offset
                VerticalDragAnchors.Bottom at VerticalDragAnchors.Bottom.offset
            },
        )
    }

    /* When user drags to one of the anchors, without releasing yet */
    LaunchedEffect(horizontalAnchoredDraggableState) {
        snapshotFlow { horizontalAnchoredDraggableState.targetValue }
            .collectLatest { position ->
                // Only perform haptic feedback if media is visible
                if (viewModel.animatedMediaScale.value != 0f) {
                    onHorizontalTargetAnchorChange(
                        position,
                        horizontalAnchoredDraggableState,
                        view,
                        { displayDeleteHint = it },
                        { displayKeepHint = it }
                    )
                }
            }
    }

    /* When user releases drag motion */
    LaunchedEffect(horizontalAnchoredDraggableState) {
        snapshotFlow { horizontalAnchoredDraggableState.settledValue }
            .collectLatest { position ->
                when (position) {
                    HorizontalDragAnchors.Left -> {
                        viewModel.markItem(MediaStatus.DELETE)
                        viewModel.animatedMediaScale.snapTo(0f)
                        viewModel.next()
                        horizontalAnchoredDraggableState.snapTo(
                            HorizontalDragAnchors.Center,
                        )
                    }

                    HorizontalDragAnchors.Right -> {
                        viewModel.markItem(MediaStatus.KEEP)
                        viewModel.animatedMediaScale.snapTo(0f)
                        viewModel.next()
                        horizontalAnchoredDraggableState.snapTo(
                            HorizontalDragAnchors.Center
                        )
                    }

                    else -> { /* Maybe add a markPhotoUnset() function if necessary? */
                    }
                }
                verticalAnchoredDraggableState.animateTo(
                    VerticalDragAnchors.Center,
                )
            }
    }
    
    /* Animate image size & alpha depending on how far the user has swiped */
    LaunchedEffect(horizontalAnchoredDraggableState.requireOffset()) {
        if (!reduceAnimations && currentlySwiping) {
            if (uiState.mediaReady) // This prevents interference with entry animation
                coroutineScope.launch {
                    viewModel.animatedMediaScale.animateTo(
                        ((1 - (horizontalAnchoredDraggableState.requireOffset().absoluteValue) / HorizontalDragAnchors.Right.offset.div(2)))
                            .coerceIn(0.5f, imageScaleWhileDragging),
                        animationSpec = defaultEntryAnimationSpec
                    )
                }
            alphaValue =
                3 * (1f - horizontalAnchoredDraggableState.requireOffset().absoluteValue / HorizontalDragAnchors.Right.offset)
                .coerceIn(0f, 1f)
        }
        indicatorIconsAlpha =
            2 * (horizontalAnchoredDraggableState.requireOffset().absoluteValue / HorizontalDragAnchors.Right.offset)
            .coerceIn(0f, 1f)
    }

    Box(contentAlignment = Alignment.Center) {
        if (!uiState.mediaReady)
            CircularProgressIndicator()
        /* Swipeable box containing video or image */
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .fillMaxSize() // Expands bounds of swiping outside actual media
                .alpha(alphaValue)
                // Allow panning to be visible outside original bounds
                .clipToBounds()
                // Detect zoom & pan using transformable
                .pointerInput(Unit) {
                    detectTransformGestures(
                        onGesture = { centroid, pan, gestureZoom, _ ->
                            val oldScale = zoomScale
                            val newScale = (zoomScale * gestureZoom).coerceIn(1f, 5f)
                            zoomOffset += (pan + centroid * (oldScale - newScale))
                            zoomScale = newScale
                        },
                    )
                }
                // Apply zoom on double tap
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = { clickOffset ->
                            if (zoomScale == 1f) {
                                zoomScale = 2f
                                zoomOffset = clickOffset / zoomScale
                            } else {
                                zoomScale = 1f
                            }
                        },
                    )
                }
                // Double-tap to toggle zoom
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = { clickOffset ->
                            if (zoomScale > 1f) {
                                zoomScale = 1f
                            } else {
                                zoomScale = 2f
                                zoomOffset = clickOffset.copy(
                                    x = -clickOffset.x - Resources.getSystem().displayMetrics.widthPixels.toFloat() / 25,
                                    y = -clickOffset.y + (media.resolution?.substringAfterLast("×")?.toFloat()
                                        ?: 0f) / 25,
                                )
                            }
                        },
                        onTap = { viewModel.toggleInfoAndFloatingActionsRow() }
                    )
                }
                // Apply effects of zoom
                .graphicsLayer {
                    scaleX = animatedScale.value
                    scaleY = animatedScale.value
                    translationX = animatedOffset.value.x + horizontalAnchoredDraggableState.requireOffset()
                    translationY = animatedOffset.value.y + verticalAnchoredDraggableState.requireOffset()
                    transformOrigin = TransformOrigin(0f, 0f)
                }
                .then(
                    // Only enable swiping when not zoomed
                    // TODO: Use horizontal anchored draggable first, then switch to manual drag when they hold on "keep", animating the media to the user's pointer input and allowing them to drag the media into an album
                    if (swipingEnabled) {
                        zoomOffset = Offset.Zero
                        Modifier
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDragStart = {
                                        coroutineScope.launch {
                                            viewModel.animatedMediaScale.animateTo(
                                                imageScaleWhileDragging,
                                                animationSpec = defaultEntryAnimationSpec
                                            )
                                        }
                                        currentlySwiping = true
                                    },
                                    onDrag = { change, dragAmount ->
                                        horizontalAnchoredDraggableState.dispatchRawDelta(dragAmount.x)
                                        verticalAnchoredDraggableState.dispatchRawDelta(dragAmount.y)
                                    },
                                    onDragEnd = {
                                        coroutineScope.launch { horizontalAnchoredDraggableState.settle(tween(100)) }
                                        coroutineScope.launch { verticalAnchoredDraggableState.settle(tween(100)) }
                                        coroutineScope.launch {
                                            viewModel.animatedMediaScale.animateTo(
                                                1f,
                                                animationSpec = defaultEntryAnimationSpec
                                            )
                                        }
                                        currentlySwiping = false
                                    },
                                    onDragCancel = {
                                        coroutineScope.launch { horizontalAnchoredDraggableState.settle(tween(100)) }
                                        coroutineScope.launch { verticalAnchoredDraggableState.settle(tween(100)) }
                                        coroutineScope.launch {
                                            viewModel.animatedMediaScale.animateTo(
                                                1f,
                                                animationSpec = defaultEntryAnimationSpec
                                            )
                                        }
                                        currentlySwiping = false
                                    },
                                )
                            }
                    } else {
                        Modifier
                    }
                )

        ) {
            // Container setting scale of either the photo or video
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .scale(viewModel.animatedMediaScale.value)
                    .clip(
                        RoundedCornerShape(
                            animateDpAsState(
                                if (currentlySwiping)
                                    12.dp
                                else
                                    0.dp
                            ).value
                        )
                    )
                    .wrapContentSize()
            ) {
                    if (currentMediaItem?.decodingError == null) {
                        when (media.type) {
                            MediaType.PHOTO -> {
                                AsyncImage(
                                    model = media.uri,
                                    imageLoader = imageLoader,
                                    contentDescription = null,
                                    onSuccess = {
                                        /* TODO("Adjust animation when undoing - enter from side they were swiped to") */
                                        viewModel.onMediaLoaded(
                                            it.result.image.width / it.result.image.height.toFloat() // FIXME: This will not work after undoing a swipe
                                        )
                                    },
                                    onError = { error ->
                                        viewModel.onMediaError(
                                            error.result.throwable.localizedMessage
                                                ?: error.result.throwable.message
                                        )
                                    },
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth() // TODO: test for images with long height aspect ratio
                                )
                            }

                            MediaType.VIDEO -> {
                                PlayerSurface(
                                    player = player,
                                    surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
                                    modifier = Modifier
                                        .aspectRatio(uiState.mediaAspectRatio)
//                                        .fillMaxSize()
                                        .fillMaxWidth() // TODO: test for images with long height aspect ratio
                                )
                            }
                        }
                        // If swiping, show delete/keep indicator above media
                        AnimatedVisibility(
                            currentlySwiping,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier
                                .alpha(0.8f) // TODO: Remove mediaAlpha variable?
                                .matchParentSize()
                        ) {
                            StatusIndicatorOverlay(
                                horizontalAnchoredDraggableState.targetValue,
                                displayKeepHint = displayKeepHint,
                                displayDeleteHint = displayDeleteHint,
                            )
                        }
                    }
                    // If there is an error loading the media, display the error message
                    else {
                        Column(
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Text(
                                text = buildAnnotatedString {
                                    append("PhotoSwooper was unable to load this file with error:\n")
                                    pushStyle(SpanStyle(fontFamily = FontFamily.Monospace))
                                    append(currentMediaItem.decodingError)
                                    pop()
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center,
                            )
                            if (viewModel.getCurrentMedia()?.size == 0L)
                                Text(
                                    text = "This was likely because the file is empty",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(top = dimensionResource(R.dimen.padding_large))
                                )
                        }
                    }
                }
        }
        // If zooming, show reset zoom button (shown/hidden by the scale modifier)
            FloatingActionButton(
                onClick = { zoomScale = 1f },
                modifier = Modifier
                    .scale(resetZoomButtonScale)
                    .padding(dimensionResource(R.dimen.padding_medium))
                    .align(Alignment.BottomEnd)
            ) {
                Icon(
                    painterResource(R.drawable.magnifying_glass_minus),
                    contentDescription = if (!swipingEnabled) stringResource(R.string.reset_zoom) else null,
                )
        }
    }
}

private suspend fun onHorizontalTargetAnchorChange(
    targetValue: HorizontalDragAnchors,
    anchoredDraggableState: AnchoredDraggableState<HorizontalDragAnchors>,
    view: View,
    setDisplayDeleteHint: (Boolean) -> Unit,
    setDisplayKeepHint: (Boolean) -> Unit
) {
    when (targetValue) {
        HorizontalDragAnchors.Left -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
                view.performHapticFeedback(HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE)
            delay(1000)
            setDisplayDeleteHint(true)
        }

        HorizontalDragAnchors.Center -> {
            if (
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                && anchoredDraggableState.settledValue == HorizontalDragAnchors.Center
            )
                view.performHapticFeedback(HapticFeedbackConstants.GESTURE_THRESHOLD_DEACTIVATE)
            setDisplayKeepHint(false)
            setDisplayDeleteHint(false)
        }

        HorizontalDragAnchors.Right -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
                view.performHapticFeedback(HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE)
            delay(1000)
            setDisplayKeepHint(true)
        }
    }
}

// TODO: Update docs for status overlay
/** Row of two icons intended to be shown behind the photo/video.
 * These icons show the user if they are marking the item as "delete" or "keep"
 *
 * @param targetAnchor The anchor the user is currently dragging to (left to delete, right to keep)
 */
@Composable
private fun StatusIndicatorOverlay(
    targetAnchor: HorizontalDragAnchors,
    displayKeepHint: Boolean,
    displayDeleteHint: Boolean,
    modifier: Modifier = Modifier
) {
    val targetStatus = when (targetAnchor) {
        HorizontalDragAnchors.Right -> MediaStatus.KEEP
        HorizontalDragAnchors.Left -> MediaStatus.DELETE
        else -> MediaStatus.UNSET
    }
    val targetColor = when (targetAnchor) {
        HorizontalDragAnchors.Right -> MaterialTheme.colorScheme.primary
        HorizontalDragAnchors.Left -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

//    AnimatedContent(
//        targetStatus,
//        transitionSpec = { fadeIn().togetherWith(fadeOut(tween(500))) },
//        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
//    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                painter = painterResource(targetStatus.iconDrawableId),
                contentDescription = null,
                tint = animateColorAsState(
                    targetColor,
                    label = "indicatorIconColor"
                ).value,
                modifier = Modifier
                    .size(dimensionResource(R.dimen.large_icon))
                    .animateContentSize()
            )
            Text(
                text = when (targetStatus) {
                    MediaStatus.KEEP -> "Keep"
                    MediaStatus.DELETE -> "Delete"
                    else -> "Cancel"
                },
                style = MaterialTheme.typography.titleMedium,
                color = targetColor,
                textAlign = TextAlign.Center,
            )
        }
//    }
}

enum class HorizontalDragAnchors(val offset: Float) {
    Left(-Resources.getSystem().displayMetrics.widthPixels.toFloat() / 2),
    Center(0f),
    Right(Resources.getSystem().displayMetrics.widthPixels.toFloat() / 2)
}

enum class VerticalDragAnchors(val offset: Float) {
    Top(-Resources.getSystem().displayMetrics.heightPixels.toFloat() / 2),
    Center(0f),
    Bottom(Resources.getSystem().displayMetrics.heightPixels.toFloat() / 2)
}