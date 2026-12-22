package com.example.minimallauncher

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun WeatherHeaderWidget(
    weatherState: WeatherUiState,
    reducedMotion: Boolean,
    animatePulse: Boolean,
    entranceProgressProvider: () -> Float,
    formatTemperature: (Int) -> String,
    onClick: (Rect?) -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val slideOffsetPx = with(density) { 6.dp.toPx() }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val widgetBounds = remember { BoundsRef() }

    val pressState = animateFloatAsState(
        targetValue = if (isPressed) 1f else 0f,
        animationSpec = if (reducedMotion) {
            tween(durationMillis = 0)
        } else {
            tween(durationMillis = 110, easing = FastOutSlowInEasing)
        },
        label = "weatherPress"
    )

    val bgColor = MaterialTheme.colorScheme.background
    val fgColor = MaterialTheme.colorScheme.onBackground
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant

    val snapshot = (weatherState as? WeatherUiState.Ready)?.snapshot
    val isRefreshing = (weatherState as? WeatherUiState.Ready)?.isRefreshing == true ||
        weatherState is WeatherUiState.Loading
    val pulseAlphaState = if (isRefreshing && !reducedMotion && animatePulse) {
        val pulse = rememberInfiniteTransition(label = "weatherRefreshPulse")
        pulse.animateFloat(
            initialValue = 1f,
            targetValue = 0.35f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 650, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "weatherPulseAlpha"
        )
    } else {
        null
    }
    val tempLabel = snapshot?.let { formatTemperature(it.temperatureC) } ?: "--°"
    val iconRes = snapshot?.conditionType?.iconRes ?: R.drawable.ic_boring_weather

    val primaryLine: String
    val secondaryLine: String?
    when (weatherState) {
        is WeatherUiState.Ready -> {
            val cond = weatherState.snapshot.condition.trim()
            val city = weatherState.snapshot.locationName.trim()
            when {
                cond.isNotBlank() && city.isNotBlank() -> {
                    primaryLine = cond
                    secondaryLine = city
                }
                cond.isNotBlank() -> {
                    primaryLine = cond
                    secondaryLine = null
                }
                city.isNotBlank() -> {
                    primaryLine = city
                    secondaryLine = null
                }
                else -> {
                    primaryLine = stringResource(id = R.string.weather_source_label)
                    secondaryLine = null
                }
            }
        }
        WeatherUiState.Loading -> {
            primaryLine = stringResource(id = R.string.weather_loading)
            secondaryLine = null
        }
        WeatherUiState.Unavailable -> {
            primaryLine = stringResource(id = R.string.weather_unavailable)
            secondaryLine = null
        }
    }

    val baseDisplayStyle = MaterialTheme.typography.displayMedium
    val tempStyle = remember(baseDisplayStyle) {
        baseDisplayStyle.copy(
            fontSize = 26.sp,
            lineHeight = 34.sp,
            fontWeight = FontWeight.Normal,
            fontFeatureSettings = "tnum"
        )
    }

    Column(
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .widthIn(max = 176.dp)
            .onGloballyPositioned { coords ->
                widgetBounds.value = coords.boundsInRoot()
            }
            .graphicsLayer {
                val p = entranceProgressProvider()
                alpha = 0.85f + 0.15f * p
                translationY = (1f - p) * slideOffsetPx
            }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = { onClick(widgetBounds.value) },
                onLongClick = onLongClick
            )
    ) {
        Row(
            modifier = Modifier.heightIn(min = 58.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if ((snapshot?.activeAlertCount ?: 0) > 0) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 18.dp, minHeight = 18.dp)
                        .background(fgColor)
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "!",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = bgColor,
                        maxLines = 1
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(30.dp)
                    .graphicsLayer {
                        val s = 1f - 0.08f * pressState.value
                        scaleX = s
                        scaleY = s
                        alpha = pulseAlphaState?.value ?: 1f
                    }
                    .drawBehind {
                        drawRect(color = lerp(bgColor, fgColor, pressState.value))
                    }
                    .border(
                        width = 1.dp,
                        color = fgColor,
                        shape = RoundedCornerShape(0.dp)
                    )
                    .padding(5.dp),
                contentAlignment = Alignment.Center
            ) {
                WeatherIconImage(
                    iconRes = iconRes,
                    fgColor = fgColor,
                    bgColor = bgColor,
                    pressState = pressState
                )
            }

            if (reducedMotion) {
                Text(
                    text = tempLabel,
                    style = tempStyle,
                    color = fgColor,
                    maxLines = 1,
                    softWrap = false
                )
            } else {
                AnimatedContent(
                    targetState = tempLabel,
                    transitionSpec = {
                        (slideInVertically(
                            animationSpec = spring(
                                dampingRatio = 0.82f,
                                stiffness = Spring.StiffnessMedium
                            )
                        ) { it / 2 } + fadeIn(tween(150)))
                            .togetherWith(
                                slideOutVertically(tween(130)) { -it / 2 } + fadeOut(tween(110))
                            )
                            .using(SizeTransform(clip = true))
                    },
                    label = "weatherTemp"
                ) { temp ->
                    Text(
                        text = temp,
                        style = tempStyle,
                        color = fgColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        Column(horizontalAlignment = Alignment.End) {
            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = primaryLine,
                style = MaterialTheme.typography.bodySmall,
                color = mutedColor,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (!secondaryLine.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = secondaryLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = mutedColor.copy(alpha = 0.72f),
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Box(
                modifier = Modifier
                    .width(28.dp)
                    .height(1.5.dp)
                    .graphicsLayer {
                        scaleX = 0.2f + 0.8f * entranceProgressProvider()
                        transformOrigin = TransformOrigin(1f, 0.5f)
                    }
                    .background(fgColor)
            )
        }
    }
}

@Composable
private fun WeatherIconImage(
    iconRes: Int,
    fgColor: androidx.compose.ui.graphics.Color,
    bgColor: androidx.compose.ui.graphics.Color,
    pressState: State<Float>
) {
    Image(
        painter = painterResource(id = iconRes),
        contentDescription = null,
        colorFilter = ColorFilter.tint(lerp(fgColor, bgColor, pressState.value)),
        modifier = Modifier.fillMaxSize()
    )
}
