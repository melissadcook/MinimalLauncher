package com.example.minimallauncher

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun WeatherHeaderWidget(
    weatherState: WeatherUiState,
    reducedMotion: Boolean,
    entranceTrigger: Int,
    formatTemperature: (Int) -> String,
    onClick: (Rect?) -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val slideOffsetPx = with(density) { 14.dp.toPx() }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var widgetBounds by remember { mutableStateOf<Rect?>(null) }

    val entranceProgress = remember { Animatable(if (entranceTrigger > 0) 0f else 1f) }
    val accentSweep = remember { Animatable(if (entranceTrigger > 0) 0f else 1f) }

    LaunchedEffect(entranceTrigger) {
        if (entranceTrigger == 0) {
            entranceProgress.snapTo(1f)
            accentSweep.snapTo(1f)
        } else {
            entranceProgress.snapTo(0f)
            accentSweep.snapTo(0f)
            launch {
                delay(50L)
                entranceProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 320, easing = ExpoOutEasing)
                )
            }
            launch {
                delay(140L)
                accentSweep.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 380, easing = ExpoOutEasing)
                )
            }
        }
    }

    val badgeScale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "weatherBadgeScale"
    )
    val badgeBgColor by animateColorAsState(
        targetValue = if (isPressed) {
            MaterialTheme.colorScheme.onBackground
        } else {
            MaterialTheme.colorScheme.background
        },
        animationSpec = tween(durationMillis = 140),
        label = "weatherBadgeBg"
    )
    val badgeIconColor by animateColorAsState(
        targetValue = if (isPressed) {
            MaterialTheme.colorScheme.background
        } else {
            MaterialTheme.colorScheme.onBackground
        },
        animationSpec = tween(durationMillis = 140),
        label = "weatherBadgeIcon"
    )

    val snapshot = (weatherState as? WeatherUiState.Ready)?.snapshot
    val isRefreshing = (weatherState as? WeatherUiState.Ready)?.isRefreshing == true ||
        weatherState is WeatherUiState.Loading
    val refreshPulseAlpha = if (isRefreshing && !reducedMotion && entranceTrigger > 0) {
        val pulse = rememberInfiniteTransition(label = "weatherRefreshPulse")
        val animated by pulse.animateFloat(
            initialValue = 1f,
            targetValue = 0.35f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 650, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "weatherPulseAlpha"
        )
        animated
    } else {
        1f
    }
    val tempLabel = snapshot?.let { formatTemperature(it.temperatureC) } ?: "--°"
    val iconRes = snapshot?.conditionType?.iconRes ?: R.drawable.ic_boring_weather
    val subtitle = when (weatherState) {
        is WeatherUiState.Ready -> {
            val city = weatherState.snapshot.locationName
            val cond = weatherState.snapshot.condition
            when {
                city.isNotBlank() && cond.isNotBlank() -> "$city · $cond"
                cond.isNotBlank() -> cond
                city.isNotBlank() -> city
                else -> stringResource(id = R.string.weather_source_label)
            }
        }
        WeatherUiState.Loading -> stringResource(id = R.string.weather_loading)
        WeatherUiState.Unavailable -> stringResource(id = R.string.weather_unavailable)
    }
    val tempStyle = MaterialTheme.typography.displayMedium.copy(
        fontSize = 28.sp,
        lineHeight = 36.sp,
        fontWeight = FontWeight.Normal
    )

    Column(
        horizontalAlignment = Alignment.End,
        modifier = modifier
            .onGloballyPositioned { coords ->
                widgetBounds = coords.boundsInRoot()
            }
            .graphicsLayer {
                alpha = entranceProgress.value
                translationY = (1f - entranceProgress.value) * slideOffsetPx
            }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = { onClick(widgetBounds) },
                onLongClick = onLongClick
            )
    ) {
        Row(
            modifier = Modifier.heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .graphicsLayer {
                        scaleX = badgeScale
                        scaleY = badgeScale
                        alpha = refreshPulseAlpha
                    }
                    .background(badgeBgColor)
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.onBackground,
                        shape = RoundedCornerShape(0.dp)
                    )
                    .padding(5.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = iconRes),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(badgeIconColor),
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (reducedMotion) {
                Text(
                    text = tempLabel,
                    style = tempStyle,
                    color = MaterialTheme.colorScheme.onBackground
                )
            } else {
                AnimatedContent(
                    targetState = tempLabel,
                    transitionSpec = {
                        (slideInVertically(
                            animationSpec = spring(
                                dampingRatio = 0.8f,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        ) { it / 2 } + fadeIn(tween(200)))
                            .togetherWith(
                                slideOutVertically(tween(160)) { -it / 2 } + fadeOut(tween(140))
                            )
                            .using(SizeTransform(clip = true))
                    },
                    label = "weatherTemp"
                ) { temp ->
                    Text(
                        text = temp,
                        style = tempStyle,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(10.dp))

        Box(
            modifier = Modifier
                .width(28.dp)
                .height(1.5.dp)
                .graphicsLayer {
                    scaleX = accentSweep.value
                    transformOrigin = TransformOrigin(1f, 0.5f)
                }
                .background(MaterialTheme.colorScheme.onBackground)
        )
    }
}
