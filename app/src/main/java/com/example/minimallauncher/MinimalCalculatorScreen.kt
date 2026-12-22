package com.example.minimallauncher

import android.content.ClipData
import android.content.ClipboardManager
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.minimallauncher.ui.theme.MinimalLauncherTheme
import com.example.minimallauncher.ui.theme.OpenDyslexicFontFamily
import kotlinx.coroutines.delay

private enum class CalcKeyStyle {
    DIGIT,
    UTILITY,
    OPERATOR,
    EQUALS
}

@Composable
fun MinimalCalculatorScreen(
    state: CalculatorState,
    onStateChange: (CalculatorState) -> Unit,
    hapticFeedback: Boolean,
    reducedMotion: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onTransformState: (((CalculatorState) -> CalculatorState) -> Unit)? = null
) {
    val context = LocalContext.current
    val view = LocalView.current
    var showHistory by rememberSaveable { mutableStateOf(false) }
    var copiedNoticeVisible by remember { mutableStateOf(false) }
    var copiedNoticeNonce by remember { mutableIntStateOf(0) }

    val currentState by rememberUpdatedState(state)
    val currentOnStateChange by rememberUpdatedState(onStateChange)
    val currentOnTransformState by rememberUpdatedState(onTransformState)

    val applyTransform: ((CalculatorState) -> CalculatorState) -> Unit = remember {
        { transform ->
            val updater = currentOnTransformState
            if (updater != null) {
                updater(transform)
            } else {
                currentOnStateChange(transform(currentState))
            }
        }
    }

    val triggerHaptic: (Int) -> Unit = remember(view, hapticFeedback) {
        { constant ->
            if (hapticFeedback) {
                runCatching { view.performHapticFeedback(constant) }
            }
        }
    }

    LaunchedEffect(copiedNoticeNonce) {
        if (copiedNoticeVisible) {
            delay(1400L)
            copiedNoticeVisible = false
        }
    }

    val isScreenActive = LocalScreenActive.current
    BackHandler(enabled = isScreenActive) {
        triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
        if (showHistory) {
            showHistory = false
        } else {
            onClose()
        }
    }

    val copyResult: () -> Unit = remember(context, triggerHaptic) {
        {
            val value = currentState.copyableValue
            if (value.isNotEmpty()) {
                val copied = runCatching {
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    if (clipboard != null) {
                        clipboard.setPrimaryClip(ClipData.newPlainText("Calculator", value))
                        true
                    } else {
                        false
                    }
                }.getOrDefault(false)
                if (copied) {
                    triggerHaptic(HapticFeedbackConstants.CLOCK_TICK)
                    copiedNoticeVisible = true
                    copiedNoticeNonce += 1
                }
            }
        }
    }

    // Stable keypad callbacks so digit presses never recompose all 20 CalculatorKeys
    // and rapid same-frame / multi-touch taps never drop digits.
    val onDigitClick: (Char) -> Unit = remember(triggerHaptic) {
        { digit ->
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            applyTransform { CalculatorEngine.inputDigit(it, digit) }
        }
    }
    val onDecimalClick: () -> Unit = remember(triggerHaptic) {
        {
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            applyTransform { CalculatorEngine.inputDecimal(it) }
        }
    }
    val onOperatorClick: (CalcOperator) -> Unit = remember(triggerHaptic) {
        { op ->
            triggerHaptic(HapticFeedbackConstants.CLOCK_TICK)
            applyTransform { CalculatorEngine.inputOperator(it, op) }
        }
    }
    val onToggleSignClick: () -> Unit = remember(triggerHaptic) {
        {
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            applyTransform { CalculatorEngine.toggleSign(it) }
        }
    }
    val onPercentClick: () -> Unit = remember(triggerHaptic) {
        {
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            applyTransform { CalculatorEngine.applyPercent(it) }
        }
    }
    val onBackspaceClick: () -> Unit = remember(triggerHaptic) {
        {
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            applyTransform { CalculatorEngine.backspace(it) }
        }
    }
    val onClearClick: () -> Unit = remember(triggerHaptic) {
        {
            triggerHaptic(HapticFeedbackConstants.CLOCK_TICK)
            applyTransform { CalculatorEngine.clear(it) }
        }
    }
    val onEqualsClick: () -> Unit = remember(triggerHaptic) {
        {
            triggerHaptic(HapticFeedbackConstants.CLOCK_TICK)
            applyTransform { CalculatorEngine.evaluate(it) }
        }
    }

    CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                // Block touches/swipes from leaking to the launcher underneath.
                .pointerInput(Unit) {},
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 520.dp)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(top = 10.dp, bottom = 16.dp)
            ) {
                CalculatorTopBar(
                    showHistory = showHistory,
                    historyCount = state.history.size,
                    onBack = {
                        triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                        onClose()
                    },
                    onToggleHistory = {
                        triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                        showHistory = !showHistory
                    }
                )

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)

                CalculatorDisplay(
                    state = state,
                    copiedNoticeVisible = copiedNoticeVisible,
                    reducedMotion = reducedMotion,
                    onCopyClick = copyResult,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.35f)
                )

                HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.onBackground)
                Spacer(modifier = Modifier.height(14.dp))

                AnimatedContent(
                    targetState = showHistory,
                    transitionSpec = {
                        MotionTokens.sheetRise(
                            entering = targetState,
                            reducedMotion = reducedMotion
                        )
                    },
                    label = "CalculatorBodyTransition",
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.65f)
                ) { historyOpen ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .blockInputWhenInactive(historyOpen == showHistory)
                    ) {
                        if (historyOpen) {
                            CalculatorHistoryPanel(
                                history = state.history,
                                onRecall = { entry ->
                                    triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                                    applyTransform { CalculatorEngine.recallFromHistory(it, entry) }
                                    showHistory = false
                                },
                                onClearHistory = {
                                    triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                                    applyTransform { CalculatorEngine.clearHistory(it) }
                                }
                            )
                        } else {
                            CalculatorKeypad(
                                activeOperator = state.activeOperator,
                                reducedMotion = reducedMotion,
                                onDigit = onDigitClick,
                                onDecimal = onDecimalClick,
                                onOperator = onOperatorClick,
                                onToggleSign = onToggleSignClick,
                                onPercent = onPercentClick,
                                onBackspace = onBackspaceClick,
                                onClear = onClearClick,
                                onEquals = onEqualsClick
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalculatorTopBar(
    showHistory: Boolean,
    historyCount: Int,
    onBack: () -> Unit,
    onToggleHistory: () -> Unit
) {
    val backLabel = stringResource(id = R.string.calc_back)
    val reducedMotion = LocalReducedMotion.current
    val backInteraction = remember { MutableInteractionSource() }
    val historyInteraction = remember { MutableInteractionSource() }
    val historyLabel = if (showHistory) {
        stringResource(id = R.string.calc_keypad)
    } else if (historyCount > 0) {
        stringResource(id = R.string.calc_history_count, historyCount)
    } else {
        stringResource(id = R.string.calc_history)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .tactilePressScale(backInteraction, reducedMotion)
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.onBackground,
                        shape = RoundedCornerShape(0.dp)
                    )
                    .semantics { contentDescription = backLabel }
                    .clickable(
                        interactionSource = backInteraction,
                        indication = LocalIndication.current,
                        role = Role.Button,
                        onClick = onBack
                    ),
                contentAlignment = Alignment.Center
            ) {
                BackArrowGlyph(
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(18.dp)
                )
            }

            Text(
                text = stringResource(id = R.string.app_calculator),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Box(
            modifier = Modifier
                .heightIn(min = 44.dp)
                .tactilePressScale(historyInteraction, reducedMotion)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.onBackground,
                    shape = RoundedCornerShape(0.dp)
                )
                .background(
                    if (showHistory) MaterialTheme.colorScheme.onBackground else Color.Transparent
                )
                .clickable(
                    interactionSource = historyInteraction,
                    indication = LocalIndication.current,
                    role = Role.Button,
                    onClick = onToggleHistory
                )
                .padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = historyLabel,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = if (showHistory) {
                    MaterialTheme.colorScheme.background
                } else {
                    MaterialTheme.colorScheme.onBackground
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CalculatorDisplay(
    state: CalculatorState,
    copiedNoticeVisible: Boolean,
    reducedMotion: Boolean,
    onCopyClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val displayText = when (state.error) {
        CalculatorError.DIVIDE_BY_ZERO -> stringResource(id = R.string.calc_error_divide_zero)
        CalculatorError.OVERFLOW -> stringResource(id = R.string.calc_error_overflow)
        null -> state.expressionDisplay
    }
    val previewText = remember(state) { state.previewDisplay }
    val canCopy = remember(state) { state.error == null && state.copyableValue.isNotEmpty() }
    val scrollState = rememberScrollState()
    val density = LocalDensity.current

    // Damped horizontal recoil micro-shake on a new divide-by-zero / overflow error
    // (skips initial composition so reopening Calculator on an existing error does not re-shake).
    val errorShakePx = remember { Animatable(0f) }
    var lastObservedError by remember { mutableStateOf(state.error) }
    LaunchedEffect(state.error, reducedMotion) {
        val prevError = lastObservedError
        lastObservedError = state.error
        if (state.error != null && state.error != prevError && !reducedMotion) {
            val stepsDp = floatArrayOf(-10f, 8f, -5f, 2f, 0f)
            for (dpVal in stepsDp) {
                errorShakePx.animateTo(
                    targetValue = with(density) { dpVal.dp.toPx() },
                    animationSpec = tween(durationMillis = 48)
                )
            }
        } else {
            errorShakePx.snapTo(0f)
        }
    }

    // Weighted upward settle follow-through when '=' evaluates a new result
    // (skips initial composition so reopening Calculator on an existing result stays still).
    val evalSettleY = remember { Animatable(0f) }
    var hasObservedInitialEval by remember { mutableStateOf(false) }
    LaunchedEffect(state.justEvaluated, state.expressionDisplay, state.completedExpression, reducedMotion) {
        if (!hasObservedInitialEval) {
            hasObservedInitialEval = true
            evalSettleY.snapTo(0f)
            return@LaunchedEffect
        }
        if (state.justEvaluated && state.error == null && !reducedMotion) {
            evalSettleY.snapTo(with(density) { 6.dp.toPx() })
            evalSettleY.animateTo(0f, animationSpec = MotionTokens.TactileSpring)
        } else {
            evalSettleY.snapTo(0f)
        }
    }

    LaunchedEffect(displayText, scrollState.maxValue) {
        scrollState.scrollTo(scrollState.maxValue)
    }

    val mainFontSize = when {
        state.error != null -> 26.sp
        displayText.length <= 8 -> 48.sp
        displayText.length <= 11 -> 39.sp
        displayText.length <= 15 -> 31.sp
        else -> 25.sp
    }
    val mainLineHeight = when {
        state.error != null -> 34.sp
        displayText.length <= 8 -> 58.sp
        displayText.length <= 11 -> 48.sp
        displayText.length <= 15 -> 40.sp
        else -> 34.sp
    }

    val copyDescription = stringResource(id = R.string.calc_copy_result)

    Column(
        modifier = modifier
            .clickable(
                enabled = canCopy,
                onClickLabel = copyDescription,
                role = Role.Button,
                onClick = onCopyClick
            )
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.Bottom,
        horizontalAlignment = Alignment.End
    ) {
        // Top metadata row: copied feedback or completed expression
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 24.dp),
            contentAlignment = Alignment.CenterEnd
        ) {
            if (copiedNoticeVisible) {
                Text(
                    text = stringResource(id = R.string.calc_copied),
                    style = TextStyle(
                        fontFamily = OpenDyslexicFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    ),
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.onBackground)
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
            } else if (state.completedExpression.isNotEmpty()) {
                Text(
                    text = state.completedExpression,
                    style = TextStyle(
                        fontFamily = OpenDyslexicFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 15.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Main OpenDyslexic readout
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    translationX = errorShakePx.value
                    translationY = evalSettleY.value
                }
                .horizontalScroll(scrollState),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = displayText,
                style = TextStyle(
                    fontFamily = OpenDyslexicFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = mainFontSize,
                    lineHeight = mainLineHeight,
                    fontFeatureSettings = "tnum"
                ),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.End
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Live preview row (fixed min height so display stays rock-steady)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 28.dp),
            contentAlignment = Alignment.CenterEnd
        ) {
            if (previewText.isNotEmpty()) {
                Text(
                    text = "= $previewText",
                    style = TextStyle(
                        fontFamily = OpenDyslexicFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 20.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End
                )
            }
        }
    }
}

@Composable
private fun CalculatorKeypad(
    activeOperator: CalcOperator?,
    reducedMotion: Boolean,
    onDigit: (Char) -> Unit,
    onDecimal: () -> Unit,
    onOperator: (CalcOperator) -> Unit,
    onToggleSign: () -> Unit,
    onPercent: () -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onEquals: () -> Unit
) {
    val descClear = stringResource(id = R.string.calc_key_clear)
    val descSign = stringResource(id = R.string.calc_key_sign)
    val descPercent = stringResource(id = R.string.calc_key_percent)
    val descDivide = stringResource(id = R.string.calc_key_divide)
    val descMultiply = stringResource(id = R.string.calc_key_multiply)
    val descSubtract = stringResource(id = R.string.calc_key_subtract)
    val descAdd = stringResource(id = R.string.calc_key_add)
    val descDecimal = stringResource(id = R.string.calc_key_decimal)
    val descBackspace = stringResource(id = R.string.calc_key_backspace)
    val descEquals = stringResource(id = R.string.calc_key_equals)

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Row 1: AC, ±, %, ÷
        KeypadRow(modifier = Modifier.weight(1f)) {
            CalculatorKey(
                label = "AC",
                contentDesc = descClear,
                style = CalcKeyStyle.UTILITY,
                reducedMotion = reducedMotion,
                onClick = onClear,
                modifier = Modifier.weight(1f)
            )
            CalculatorKey(
                label = "",
                contentDesc = descSign,
                style = CalcKeyStyle.UTILITY,
                reducedMotion = reducedMotion,
                onClick = onToggleSign,
                modifier = Modifier.weight(1f),
                customContent = { tint ->
                    PlusMinusGlyph(color = tint, modifier = Modifier.size(20.dp))
                }
            )
            CalculatorKey(
                label = "%",
                contentDesc = descPercent,
                style = CalcKeyStyle.UTILITY,
                reducedMotion = reducedMotion,
                onClick = onPercent,
                modifier = Modifier.weight(1f)
            )
            CalculatorKey(
                label = "",
                contentDesc = descDivide,
                style = CalcKeyStyle.OPERATOR,
                isActive = activeOperator == CalcOperator.DIVIDE,
                reducedMotion = reducedMotion,
                onClick = { onOperator(CalcOperator.DIVIDE) },
                modifier = Modifier.weight(1f),
                customContent = { tint ->
                    DivideGlyph(color = tint, modifier = Modifier.size(22.dp))
                }
            )
        }

        // Row 2: 7, 8, 9, ×
        KeypadRow(modifier = Modifier.weight(1f)) {
            CalculatorKey(
                label = "7",
                contentDesc = "7",
                style = CalcKeyStyle.DIGIT,
                reducedMotion = reducedMotion,
                onClick = { onDigit('7') },
                modifier = Modifier.weight(1f)
            )
            CalculatorKey(
                label = "8",
                contentDesc = "8",
                style = CalcKeyStyle.DIGIT,
                reducedMotion = reducedMotion,
                onClick = { onDigit('8') },
                modifier = Modifier.weight(1f)
            )
            CalculatorKey(
                label = "9",
                contentDesc = "9",
                style = CalcKeyStyle.DIGIT,
                reducedMotion = reducedMotion,
                onClick = { onDigit('9') },
                modifier = Modifier.weight(1f)
            )
            CalculatorKey(
                label = "",
                contentDesc = descMultiply,
                style = CalcKeyStyle.OPERATOR,
                isActive = activeOperator == CalcOperator.MULTIPLY,
                reducedMotion = reducedMotion,
                onClick = { onOperator(CalcOperator.MULTIPLY) },
                modifier = Modifier.weight(1f),
                customContent = { tint ->
                    MultiplyGlyph(color = tint, modifier = Modifier.size(20.dp))
                }
            )
        }

        // Row 3: 4, 5, 6, −
        KeypadRow(modifier = Modifier.weight(1f)) {
            CalculatorKey(
                label = "4",
                contentDesc = "4",
                style = CalcKeyStyle.DIGIT,
                reducedMotion = reducedMotion,
                onClick = { onDigit('4') },
                modifier = Modifier.weight(1f)
            )
            CalculatorKey(
                label = "5",
                contentDesc = "5",
                style = CalcKeyStyle.DIGIT,
                reducedMotion = reducedMotion,
                onClick = { onDigit('5') },
                modifier = Modifier.weight(1f)
            )
            CalculatorKey(
                label = "6",
                contentDesc = "6",
                style = CalcKeyStyle.DIGIT,
                reducedMotion = reducedMotion,
                onClick = { onDigit('6') },
                modifier = Modifier.weight(1f)
            )
            CalculatorKey(
                label = "",
                contentDesc = descSubtract,
                style = CalcKeyStyle.OPERATOR,
                isActive = activeOperator == CalcOperator.SUBTRACT,
                reducedMotion = reducedMotion,
                onClick = { onOperator(CalcOperator.SUBTRACT) },
                modifier = Modifier.weight(1f),
                customContent = { tint ->
                    MinusGlyph(color = tint, modifier = Modifier.size(20.dp))
                }
            )
        }

        // Row 4: 1, 2, 3, +
        KeypadRow(modifier = Modifier.weight(1f)) {
            CalculatorKey(
                label = "1",
                contentDesc = "1",
                style = CalcKeyStyle.DIGIT,
                reducedMotion = reducedMotion,
                onClick = { onDigit('1') },
                modifier = Modifier.weight(1f)
            )
            CalculatorKey(
                label = "2",
                contentDesc = "2",
                style = CalcKeyStyle.DIGIT,
                reducedMotion = reducedMotion,
                onClick = { onDigit('2') },
                modifier = Modifier.weight(1f)
            )
            CalculatorKey(
                label = "3",
                contentDesc = "3",
                style = CalcKeyStyle.DIGIT,
                reducedMotion = reducedMotion,
                onClick = { onDigit('3') },
                modifier = Modifier.weight(1f)
            )
            CalculatorKey(
                label = "",
                contentDesc = descAdd,
                style = CalcKeyStyle.OPERATOR,
                isActive = activeOperator == CalcOperator.ADD,
                reducedMotion = reducedMotion,
                onClick = { onOperator(CalcOperator.ADD) },
                modifier = Modifier.weight(1f),
                customContent = { tint ->
                    PlusGlyph(color = tint, modifier = Modifier.size(20.dp))
                }
            )
        }

        // Row 5: 0, ., ⌫ (long-press clears), =
        KeypadRow(modifier = Modifier.weight(1f)) {
            CalculatorKey(
                label = "0",
                contentDesc = "0",
                style = CalcKeyStyle.DIGIT,
                reducedMotion = reducedMotion,
                onClick = { onDigit('0') },
                modifier = Modifier.weight(1f)
            )
            CalculatorKey(
                label = ".",
                contentDesc = descDecimal,
                style = CalcKeyStyle.DIGIT,
                reducedMotion = reducedMotion,
                onClick = onDecimal,
                modifier = Modifier.weight(1f)
            )
            CalculatorKey(
                label = "",
                contentDesc = descBackspace,
                style = CalcKeyStyle.UTILITY,
                reducedMotion = reducedMotion,
                onClick = onBackspace,
                onLongClick = onClear,
                modifier = Modifier.weight(1f),
                customContent = { tint ->
                    BackspaceGlyph(
                        color = tint,
                        modifier = Modifier.size(24.dp)
                    )
                }
            )
            CalculatorKey(
                label = "",
                contentDesc = descEquals,
                style = CalcKeyStyle.EQUALS,
                reducedMotion = reducedMotion,
                onClick = onEquals,
                modifier = Modifier.weight(1f),
                customContent = { tint ->
                    EqualsGlyph(color = tint, modifier = Modifier.size(22.dp))
                }
            )
        }
    }
}

@Composable
private fun KeypadRow(
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CalculatorKey(
    label: String,
    contentDesc: String,
    style: CalcKeyStyle,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isActive: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    customContent: (@Composable (Color) -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) 0.94f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "CalcKeyScale"
    )

    val colorScheme = MaterialTheme.colorScheme
    val isInverted = when (style) {
        CalcKeyStyle.EQUALS -> !isPressed
        CalcKeyStyle.OPERATOR -> isPressed || isActive
        CalcKeyStyle.DIGIT, CalcKeyStyle.UTILITY -> isPressed
    }

    val fillColor = when {
        isInverted -> colorScheme.onBackground
        style == CalcKeyStyle.UTILITY -> colorScheme.surface
        else -> Color.Transparent
    }

    val borderColor = when {
        style == CalcKeyStyle.OPERATOR || style == CalcKeyStyle.EQUALS || isPressed -> colorScheme.onBackground
        else -> colorScheme.outline
    }

    val borderWidthDp = if (style == CalcKeyStyle.OPERATOR && isActive) 2.dp else 1.dp

    val textColor = if (isInverted) {
        colorScheme.background
    } else {
        colorScheme.onBackground
    }

    val fontSize = when (style) {
        CalcKeyStyle.DIGIT -> 24.sp
        CalcKeyStyle.UTILITY -> 18.sp
        CalcKeyStyle.OPERATOR -> 26.sp
        CalcKeyStyle.EQUALS -> 28.sp
    }

    Box(
        modifier = modifier
            .fillMaxHeight()
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .drawBehind {
                if (fillColor != Color.Transparent) {
                    drawRect(color = fillColor)
                }
                val strokePx = borderWidthDp.toPx()
                val half = strokePx / 2f
                drawRect(
                    color = borderColor,
                    topLeft = Offset(half, half),
                    size = Size(
                        width = (size.width - strokePx).coerceAtLeast(0f),
                        height = (size.height - strokePx).coerceAtLeast(0f)
                    ),
                    style = Stroke(width = strokePx)
                )
            }
            .semantics { contentDescription = contentDesc }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick
            ),
        contentAlignment = Alignment.Center
    ) {
        if (customContent != null) {
            customContent(textColor)
        } else {
            Text(
                text = label,
                style = TextStyle(
                    fontFamily = OpenDyslexicFontFamily,
                    fontWeight = if (style == CalcKeyStyle.UTILITY) FontWeight.Normal else FontWeight.Bold,
                    fontSize = fontSize,
                    fontFeatureSettings = "tnum"
                ),
                color = textColor,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun BackArrowGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Square, join = StrokeJoin.Miter)
        val midY = size.height / 2f
        val leftX = size.width * 0.2f
        val rightX = size.width * 0.84f
        val headSize = size.width * 0.28f
        drawLine(
            color = color,
            start = Offset(rightX, midY),
            end = Offset(leftX, midY),
            strokeWidth = stroke.width,
            cap = StrokeCap.Square
        )
        val head = Path().apply {
            moveTo(leftX + headSize, midY - headSize)
            lineTo(leftX, midY)
            lineTo(leftX + headSize, midY + headSize)
        }
        drawPath(path = head, color = color, style = stroke)
    }
}

@Composable
private fun BackspaceGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val strokePx = 1.8.dp.toPx()
        val stroke = Stroke(width = strokePx, cap = StrokeCap.Square, join = StrokeJoin.Miter)
        val w = size.width
        val h = size.height
        val outline = Path().apply {
            moveTo(w * 0.34f, h * 0.18f)
            lineTo(w * 0.92f, h * 0.18f)
            lineTo(w * 0.92f, h * 0.82f)
            lineTo(w * 0.34f, h * 0.82f)
            lineTo(w * 0.08f, h * 0.50f)
            close()
        }
        drawPath(path = outline, color = color, style = stroke)

        val xLeft = w * 0.48f
        val xRight = w * 0.74f
        val yTop = h * 0.37f
        val yBottom = h * 0.63f
        drawLine(
            color = color,
            start = Offset(xLeft, yTop),
            end = Offset(xRight, yBottom),
            strokeWidth = strokePx,
            cap = StrokeCap.Square
        )
        drawLine(
            color = color,
            start = Offset(xRight, yTop),
            end = Offset(xLeft, yBottom),
            strokeWidth = strokePx,
            cap = StrokeCap.Square
        )
    }
}

@Composable
private fun PlusMinusGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val strokePx = 1.9.dp.toPx()
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val arm = w * 0.27f
        val plusY = h * 0.34f
        drawLine(color, Offset(cx - arm, plusY), Offset(cx + arm, plusY), strokePx, StrokeCap.Square)
        drawLine(color, Offset(cx, plusY - arm), Offset(cx, plusY + arm), strokePx, StrokeCap.Square)
        val minusY = h * 0.78f
        drawLine(color, Offset(cx - arm, minusY), Offset(cx + arm, minusY), strokePx, StrokeCap.Square)
    }
}

@Composable
private fun DivideGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val strokePx = 2.4.dp.toPx()
        val w = size.width
        val h = size.height
        val midY = h / 2f
        val pad = w * 0.14f
        drawLine(color, Offset(pad, midY), Offset(w - pad, midY), strokePx, StrokeCap.Square)
        val dotRadius = 2.2.dp.toPx()
        drawCircle(color = color, radius = dotRadius, center = Offset(w / 2f, h * 0.20f))
        drawCircle(color = color, radius = dotRadius, center = Offset(w / 2f, h * 0.80f))
    }
}

@Composable
private fun MultiplyGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val strokePx = 2.4.dp.toPx()
        val pad = size.width * 0.18f
        drawLine(color, Offset(pad, pad), Offset(size.width - pad, size.height - pad), strokePx, StrokeCap.Square)
        drawLine(color, Offset(size.width - pad, pad), Offset(pad, size.height - pad), strokePx, StrokeCap.Square)
    }
}

@Composable
private fun MinusGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val strokePx = 2.4.dp.toPx()
        val pad = size.width * 0.14f
        val midY = size.height / 2f
        drawLine(color, Offset(pad, midY), Offset(size.width - pad, midY), strokePx, StrokeCap.Square)
    }
}

@Composable
private fun PlusGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val strokePx = 2.4.dp.toPx()
        val pad = size.width * 0.14f
        val cx = size.width / 2f
        val cy = size.height / 2f
        drawLine(color, Offset(pad, cy), Offset(size.width - pad, cy), strokePx, StrokeCap.Square)
        drawLine(color, Offset(cx, pad), Offset(cx, size.height - pad), strokePx, StrokeCap.Square)
    }
}

@Composable
private fun EqualsGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val strokePx = 2.5.dp.toPx()
        val pad = size.width * 0.14f
        val topY = size.height * 0.36f
        val botY = size.height * 0.64f
        drawLine(color, Offset(pad, topY), Offset(size.width - pad, topY), strokePx, StrokeCap.Square)
        drawLine(color, Offset(pad, botY), Offset(size.width - pad, botY), strokePx, StrokeCap.Square)
    }
}

@Composable
private fun CalculatorHistoryPanel(
    history: List<CalcHistoryEntry>,
    onRecall: (CalcHistoryEntry) -> Unit,
    onClearHistory: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize()
    ) {
        if (history.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(id = R.string.calc_history_empty),
                    style = TextStyle(
                        fontFamily = OpenDyslexicFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 14.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                items(items = history, key = { it.id }) { entry ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button, onClick = { onRecall(entry) })
                            .padding(vertical = 12.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(
                            text = entry.expression,
                            style = TextStyle(
                                fontFamily = OpenDyslexicFontFamily,
                                fontWeight = FontWeight.Normal,
                                fontSize = 14.sp,
                                fontFeatureSettings = "tnum"
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "= ${entry.result}",
                            style = TextStyle(
                                fontFamily = OpenDyslexicFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 22.sp,
                                fontFeatureSettings = "tnum"
                            ),
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .border(1.dp, MaterialTheme.colorScheme.onBackground, RoundedCornerShape(0.dp))
                    .clickable(role = Role.Button, onClick = onClearHistory)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(id = R.string.calc_clear_history),
                    style = TextStyle(
                        fontFamily = OpenDyslexicFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 13.sp
                    ),
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun MinimalCalculatorDarkPreview() {
    MinimalLauncherTheme(darkTheme = true) {
        var state by remember {
            mutableStateOf(
                CalculatorEngine.inputDigit(
                    CalculatorEngine.inputOperator(
                        CalculatorEngine.inputDigit(CalculatorState(), '2'),
                        CalcOperator.ADD
                    ),
                    '3'
                )
            )
        }
        MinimalCalculatorScreen(
            state = state,
            onStateChange = { state = it },
            hapticFeedback = false,
            reducedMotion = true,
            onClose = {}
        )
    }
}
