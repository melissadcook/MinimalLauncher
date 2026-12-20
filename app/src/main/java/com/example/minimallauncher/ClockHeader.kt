package com.example.minimallauncher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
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
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal val ExpoOutEasing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

internal data class SystemClockState(
    val timeMillis: Long,
    val is24HourFormat: Boolean
)

internal data class ClockDisplay(
    val timeText: String,
    val amPmText: String?,
    val dateText: String
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ClockHeader(
    timeText: String,
    dateText: String,
    amPmText: String?,
    clockSize: ClockSizePreference,
    animateColon: Boolean,
    reducedMotion: Boolean,
    entranceTrigger: Int,
    modifier: Modifier = Modifier,
    onClick: ((Rect?) -> Unit)? = null,
    onLongClick: (() -> Unit)? = null
) {
    val density = LocalDensity.current
    val slideOffsetPx = with(density) { 14.dp.toPx() }
    val entranceProgress = remember { Animatable(if (entranceTrigger > 0) 0f else 1f) }
    val accentSweep = remember { Animatable(if (entranceTrigger > 0) 0f else 1f) }
    var headerBounds by remember { mutableStateOf<Rect?>(null) }

    LaunchedEffect(entranceTrigger) {
        if (entranceTrigger == 0) {
            entranceProgress.snapTo(1f)
            accentSweep.snapTo(1f)
        } else {
            entranceProgress.snapTo(0f)
            accentSweep.snapTo(0f)
            launch {
                entranceProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 320, easing = ExpoOutEasing)
                )
            }
            launch {
                delay(90L)
                accentSweep.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 380, easing = ExpoOutEasing)
                )
            }
        }
    }

    val baseModifier = modifier
        .onGloballyPositioned { coords -> headerBounds = coords.boundsInRoot() }
        .graphicsLayer {
            alpha = entranceProgress.value
            translationY = (1f - entranceProgress.value) * slideOffsetPx
        }
    val headerModifier = if (onClick != null || onLongClick != null) {
        baseModifier.combinedClickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = { onClick?.invoke(headerBounds) },
            onLongClick = onLongClick
        )
    } else {
        baseModifier
    }

    Column(modifier = headerModifier) {
        Row(
            modifier = Modifier.heightIn(min = 52.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            RollingClockText(
                timeText = timeText,
                clockSize = clockSize,
                animateColon = animateColon,
                reducedMotion = reducedMotion
            )
            if (!amPmText.isNullOrBlank()) {
                Text(
                    text = amPmText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }
        }
        if (dateText.isNotBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = dateText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .width(28.dp)
                .height(1.5.dp)
                .graphicsLayer {
                    scaleX = accentSweep.value
                    transformOrigin = TransformOrigin(0f, 0.5f)
                }
                .background(MaterialTheme.colorScheme.onBackground)
        )
    }
}

@Composable
private fun RollingClockText(
    timeText: String,
    clockSize: ClockSizePreference,
    animateColon: Boolean,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val baseDisplayStyle = MaterialTheme.typography.displayMedium
    val hasSeconds = timeText.count { it == ':' } >= 2
    val effectiveScale = clockSize.scale * if (hasSeconds) 0.78f else 1f
    val clockStyle = baseDisplayStyle.copy(
        fontSize = (baseDisplayStyle.fontSize.value * effectiveScale).sp,
        lineHeight = (baseDisplayStyle.lineHeight.value * effectiveScale).sp
    )
    val colonAlpha = if (animateColon && !reducedMotion) {
        val infiniteTransition = rememberInfiniteTransition(label = "clockColon")
        val animated by infiniteTransition.animateFloat(
            initialValue = 1f,
            targetValue = 0.28f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1400, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "colonAlpha"
        )
        animated
    } else {
        1f
    }

    Row(
        modifier = modifier.clearAndSetSemantics {
            text = AnnotatedString(timeText)
        },
        verticalAlignment = Alignment.CenterVertically
    ) {
        timeText.forEachIndexed { index, ch ->
            // Key from the right so 9:59 -> 10:00 keeps the colon and minutes aligned.
            val slotFromEnd = timeText.length - index
            key(slotFromEnd) {
                if (ch == ':') {
                    Text(
                        text = ":",
                        style = clockStyle,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.graphicsLayer { alpha = colonAlpha }
                    )
                } else if (reducedMotion) {
                    Text(
                        text = ch.toString(),
                        style = clockStyle,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                } else {
                    AnimatedContent(
                        targetState = ch,
                        transitionSpec = {
                            (slideInVertically(
                                animationSpec = spring(
                                    dampingRatio = 0.78f,
                                    stiffness = Spring.StiffnessMediumLow
                                )
                            ) { fullHeight -> fullHeight / 2 } + fadeIn(tween(200)))
                                .togetherWith(
                                    slideOutVertically(
                                        animationSpec = tween(180, easing = FastOutSlowInEasing)
                                    ) { fullHeight -> -fullHeight / 2 } + fadeOut(tween(140))
                                )
                                .using(SizeTransform(clip = true))
                        },
                        label = "clockDigit_$slotFromEnd"
                    ) { digit ->
                        Text(
                            text = digit.toString(),
                            style = clockStyle,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun rememberSystemClockState(showSeconds: Boolean): SystemClockState {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var clockState by remember(context) {
        mutableStateOf(
            SystemClockState(
                timeMillis = System.currentTimeMillis(),
                is24HourFormat = DateFormat.is24HourFormat(context)
            )
        )
    }

    DisposableEffect(context, lifecycleOwner) {
        fun refreshNow(includeFormatCheck: Boolean) {
            clockState = SystemClockState(
                timeMillis = System.currentTimeMillis(),
                is24HourFormat = if (includeFormatCheck) {
                    DateFormat.is24HourFormat(context)
                } else {
                    clockState.is24HourFormat
                }
            )
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val action = intent?.action
                val formatMayHaveChanged =
                    action == Intent.ACTION_TIME_CHANGED || action == Intent.ACTION_TIMEZONE_CHANGED
                refreshNow(includeFormatCheck = formatMayHaveChanged)
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshNow(includeFormatCheck = true)
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            try {
                context.unregisterReceiver(receiver)
            } catch (_: IllegalArgumentException) {
                // Receiver already unregistered.
            }
        }
    }

    LaunchedEffect(lifecycleOwner, showSeconds) {
        if (showSeconds) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    val now = System.currentTimeMillis()
                    clockState = clockState.copy(timeMillis = now)
                    val remainder = now % 1000L
                    delay((1000L - remainder).coerceAtLeast(50L))
                }
            }
        }
    }

    return clockState
}

internal fun formatClockDisplay(
    timeMillis: Long,
    use24Hour: Boolean,
    showSeconds: Boolean,
    showAmPm: Boolean,
    dateStyle: DateStylePreference,
    locale: Locale = Locale.getDefault()
): ClockDisplay {
    val date = Date(timeMillis)
    val timePattern = when {
        use24Hour && showSeconds -> "HH:mm:ss"
        use24Hour -> "HH:mm"
        showSeconds -> "h:mm:ss"
        else -> "h:mm"
    }
    val timeText = SimpleDateFormat(timePattern, locale).format(date)
    val amPmText = if (!use24Hour && showAmPm) {
        SimpleDateFormat("a", locale).format(date).uppercase(locale)
    } else {
        null
    }
    val dateText = when (dateStyle) {
        DateStylePreference.SHORT -> SimpleDateFormat("EEE, MMM d", locale).format(date)
        DateStylePreference.NUMERIC -> SimpleDateFormat("yyyy-MM-dd", locale).format(date)
        DateStylePreference.HIDDEN -> ""
    }
    return ClockDisplay(
        timeText = timeText,
        amPmText = amPmText,
        dateText = dateText
    )
}
