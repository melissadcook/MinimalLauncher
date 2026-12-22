package com.example.minimallauncher

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

enum class CalcOperator(val symbol: String) {
    ADD("+"),
    SUBTRACT("−"),
    MULTIPLY("×"),
    DIVIDE("÷")
}

enum class CalculatorError {
    DIVIDE_BY_ZERO,
    OVERFLOW
}

@Immutable
data class CalcHistoryEntry(
    val id: Long,
    val expression: String,
    val result: String,
    val rawResult: String
)

sealed interface CalcToken {
    @Immutable
    data class Number(val raw: String) : CalcToken

    @Immutable
    data class Operator(val op: CalcOperator) : CalcToken
}

@Immutable
data class CalculatorState(
    val tokens: List<CalcToken> = listOf(CalcToken.Number("0")),
    val completedExpression: String = "",
    val error: CalculatorError? = null,
    val justEvaluated: Boolean = false,
    internal val lastRepeatedOp: CalcOperator? = null,
    internal val lastRepeatedOperand: String? = null,
    val history: List<CalcHistoryEntry> = emptyList(),
    internal val nextHistoryId: Long = 1L
) {
    val activeOperator: CalcOperator?
        get() = (tokens.lastOrNull() as? CalcToken.Operator)?.op

    val expressionDisplay: String
        get() = CalculatorEngine.formatTokens(tokens)

    val previewDisplay: String
        get() {
            if (error != null || justEvaluated) return ""
            val hasOperator = tokens.any { it is CalcToken.Operator }
            if (!hasOperator) return ""
            val evalTokens = if (tokens.lastOrNull() is CalcToken.Operator) {
                tokens.dropLast(1)
            } else {
                tokens
            }
            if (evalTokens.size < 3) return ""
            return when (val result = CalculatorEngine.evaluateTokens(evalTokens)) {
                is EvalResult.Value -> CalculatorEngine.formatBigDecimal(result.value)
                is EvalResult.Error -> ""
            }
        }

    val copyableValue: String
        get() {
            if (error != null) return ""
            val preview = previewDisplay
            if (preview.isNotEmpty()) return preview
            val lastNumber = (tokens.lastOrNull() as? CalcToken.Number)?.raw
            return if (lastNumber != null) CalculatorEngine.formatRawNumber(lastNumber) else expressionDisplay
        }

    val canClearAll: Boolean
        get() = error != null ||
            completedExpression.isNotEmpty() ||
            tokens.size > 1 ||
            (tokens.firstOrNull() as? CalcToken.Number)?.raw != "0"
}

internal sealed interface EvalResult {
    data class Value(val value: BigDecimal) : EvalResult
    data class Error(val error: CalculatorError) : EvalResult
}

object CalculatorEngine {

    private const val MAX_INPUT_DIGITS = 15
    private const val MAX_TOKENS = 31
    private const val MAX_HISTORY = 25
    private const val MAX_EXPONENT = 999
    private const val DISPLAY_MAX_FRACTION_DIGITS = 10
    private val MATH_CONTEXT = MathContext(16, RoundingMode.HALF_UP)
    private val HUNDRED = BigDecimal("100")

    fun inputDigit(state: CalculatorState, digit: Char): CalculatorState {
        if (digit !in '0'..'9') return state

        if (state.error != null || state.justEvaluated) {
            return state.copy(
                tokens = listOf(CalcToken.Number(digit.toString())),
                completedExpression = "",
                error = null,
                justEvaluated = false,
                lastRepeatedOp = null,
                lastRepeatedOperand = null
            )
        }

        val last = state.tokens.lastOrNull()
        if (last is CalcToken.Number) {
            val raw = last.raw
            if ('e' in raw || 'E' in raw) {
                return state.copy(
                    tokens = state.tokens.dropLast(1) + CalcToken.Number(digit.toString()),
                    completedExpression = "",
                    lastRepeatedOp = null,
                    lastRepeatedOperand = null
                )
            }
            val currentDigits = raw.count { it.isDigit() }
            if (currentDigits >= MAX_INPUT_DIGITS && raw != "0" && raw != "-0") {
                return state
            }
            val updated = when (raw) {
                "0" -> digit.toString()
                "-0" -> "-$digit"
                else -> raw + digit
            }
            return state.copy(
                tokens = state.tokens.dropLast(1) + CalcToken.Number(updated),
                completedExpression = ""
            )
        }

        if (state.tokens.size >= MAX_TOKENS) return state
        return state.copy(
            tokens = state.tokens + CalcToken.Number(digit.toString()),
            completedExpression = ""
        )
    }

    fun inputDecimal(state: CalculatorState): CalculatorState {
        if (state.error != null || state.justEvaluated) {
            return state.copy(
                tokens = listOf(CalcToken.Number("0.")),
                completedExpression = "",
                error = null,
                justEvaluated = false,
                lastRepeatedOp = null,
                lastRepeatedOperand = null
            )
        }

        val last = state.tokens.lastOrNull()
        if (last is CalcToken.Number) {
            if ('e' in last.raw || 'E' in last.raw) {
                return state.copy(
                    tokens = state.tokens.dropLast(1) + CalcToken.Number("0."),
                    completedExpression = "",
                    lastRepeatedOp = null,
                    lastRepeatedOperand = null
                )
            }
            if ('.' in last.raw) return state
            return state.copy(
                tokens = state.tokens.dropLast(1) + CalcToken.Number("${last.raw}."),
                completedExpression = ""
            )
        }

        if (state.tokens.size >= MAX_TOKENS) return state
        return state.copy(
            tokens = state.tokens + CalcToken.Number("0."),
            completedExpression = ""
        )
    }

    fun inputOperator(state: CalculatorState, op: CalcOperator): CalculatorState {
        if (state.error != null) {
            return state.copy(
                tokens = listOf(CalcToken.Number("0"), CalcToken.Operator(op)),
                completedExpression = "",
                error = null,
                justEvaluated = false,
                lastRepeatedOp = null,
                lastRepeatedOperand = null
            )
        }

        val tokens = state.tokens
        val last = tokens.lastOrNull()
        if (last is CalcToken.Operator) {
            return state.copy(
                tokens = tokens.dropLast(1) + CalcToken.Operator(op),
                completedExpression = "",
                justEvaluated = false
            )
        }

        if (tokens.size >= MAX_TOKENS) return state

        val normalizedTokens = if (last is CalcToken.Number && last.raw.endsWith(".")) {
            tokens.dropLast(1) + CalcToken.Number(last.raw.dropLast(1))
        } else {
            tokens
        }

        return state.copy(
            tokens = normalizedTokens + CalcToken.Operator(op),
            completedExpression = "",
            justEvaluated = false,
            lastRepeatedOp = null,
            lastRepeatedOperand = null
        )
    }

    fun toggleSign(state: CalculatorState): CalculatorState {
        if (state.error != null) return state

        val last = state.tokens.lastOrNull()
        if (last is CalcToken.Number) {
            val raw = last.raw
            val toggled = if (raw.startsWith("-")) raw.drop(1) else "-$raw"
            return state.copy(
                tokens = state.tokens.dropLast(1) + CalcToken.Number(toggled),
                completedExpression = "",
                justEvaluated = false,
                lastRepeatedOp = null,
                lastRepeatedOperand = null
            )
        }

        if (state.tokens.size >= MAX_TOKENS) return state
        return state.copy(
            tokens = state.tokens + CalcToken.Number("-0"),
            completedExpression = "",
            justEvaluated = false,
            lastRepeatedOp = null,
            lastRepeatedOperand = null
        )
    }

    fun applyPercent(state: CalculatorState): CalculatorState {
        if (state.error != null) return state
        val last = state.tokens.lastOrNull() as? CalcToken.Number ?: return state
        val currentValue = parseNumber(last.raw) ?: return state

        // Smart percentage: for `A + B%` or `A - B%`, B% is relative to the evaluated prefix A.
        // For standalone `B%` or `A × B%` / `A ÷ B%`, B% is simply `B / 100`.
        val computed: BigDecimal = try {
            if (state.tokens.size >= 3) {
                val precedingOp = (state.tokens[state.tokens.size - 2] as? CalcToken.Operator)?.op
                if (precedingOp == CalcOperator.ADD || precedingOp == CalcOperator.SUBTRACT) {
                    val prefixTokens = state.tokens.dropLast(2)
                    when (val prefixEval = evaluateTokens(prefixTokens)) {
                        is EvalResult.Value -> {
                            prefixEval.value
                                .multiply(currentValue, MATH_CONTEXT)
                                .divide(HUNDRED, MATH_CONTEXT)
                        }
                        is EvalResult.Error -> return state.copy(error = prefixEval.error)
                    }
                } else {
                    currentValue.divide(HUNDRED, MATH_CONTEXT)
                }
            } else {
                currentValue.divide(HUNDRED, MATH_CONTEXT)
            }
        } catch (_: ArithmeticException) {
            return state.copy(error = CalculatorError.OVERFLOW, justEvaluated = false)
        }

        if (isOutOfRange(computed)) {
            return state.copy(error = CalculatorError.OVERFLOW, justEvaluated = false)
        }

        val normalizedRaw = toRawString(computed)
        return state.copy(
            tokens = state.tokens.dropLast(1) + CalcToken.Number(normalizedRaw),
            completedExpression = "",
            justEvaluated = false,
            lastRepeatedOp = null,
            lastRepeatedOperand = null
        )
    }

    fun backspace(state: CalculatorState): CalculatorState {
        if (state.error != null) {
            return clear(state)
        }
        val tokens = state.tokens
        val last = tokens.lastOrNull() ?: return clear(state)

        return when (last) {
            is CalcToken.Operator -> {
                val remaining = tokens.dropLast(1).ifEmpty { listOf(CalcToken.Number("0")) }
                state.copy(
                    tokens = remaining,
                    completedExpression = "",
                    justEvaluated = false
                )
            }

            is CalcToken.Number -> {
                val raw = last.raw
                // If displaying scientific notation (e.g. from a previous result), backspace clears it.
                val shortened = if ('e' in raw || 'E' in raw) {
                    ""
                } else {
                    raw.dropLast(1)
                }
                val isEmptyNumber = shortened.isEmpty() || shortened == "-"
                val updatedTokens = if (isEmptyNumber) {
                    if (tokens.size == 1) {
                        listOf(CalcToken.Number("0"))
                    } else {
                        tokens.dropLast(1)
                    }
                } else {
                    tokens.dropLast(1) + CalcToken.Number(shortened)
                }
                state.copy(
                    tokens = updatedTokens,
                    completedExpression = "",
                    justEvaluated = false,
                    lastRepeatedOp = null,
                    lastRepeatedOperand = null
                )
            }
        }
    }

    fun clear(state: CalculatorState): CalculatorState {
        return state.copy(
            tokens = listOf(CalcToken.Number("0")),
            completedExpression = "",
            error = null,
            justEvaluated = false,
            lastRepeatedOp = null,
            lastRepeatedOperand = null
        )
    }

    fun clearHistory(state: CalculatorState): CalculatorState {
        return state.copy(history = emptyList())
    }

    fun recallFromHistory(state: CalculatorState, entry: CalcHistoryEntry): CalculatorState {
        val raw = entry.rawResult
        if (parseNumber(raw) == null) return state

        if (state.error != null || state.justEvaluated) {
            return state.copy(
                tokens = listOf(CalcToken.Number(raw)),
                completedExpression = "",
                error = null,
                justEvaluated = false,
                lastRepeatedOp = null,
                lastRepeatedOperand = null
            )
        }

        val last = state.tokens.lastOrNull()
        val updatedTokens = if (last is CalcToken.Operator) {
            if (state.tokens.size >= MAX_TOKENS) return state
            state.tokens + CalcToken.Number(raw)
        } else {
            state.tokens.dropLast(1) + CalcToken.Number(raw)
        }

        return state.copy(
            tokens = updatedTokens,
            completedExpression = "",
            error = null,
            justEvaluated = false,
            lastRepeatedOp = null,
            lastRepeatedOperand = null
        )
    }

    fun evaluate(state: CalculatorState): CalculatorState {
        if (state.error != null) return state

        // Support pressing '=' repeatedly to repeat the last operation (e.g. 10 + 5 = 15, = 20).
        if (state.justEvaluated && state.lastRepeatedOp != null && state.lastRepeatedOperand != null) {
            val currentNum = state.tokens.singleOrNull() as? CalcToken.Number ?: return state
            val repeatedTokens = listOf(
                currentNum,
                CalcToken.Operator(state.lastRepeatedOp),
                CalcToken.Number(state.lastRepeatedOperand)
            )
            return finishEvaluation(
                state = state,
                evalTokens = repeatedTokens,
                repeatOp = state.lastRepeatedOp,
                repeatOperand = state.lastRepeatedOperand
            )
        }

        val trimmedTokens = if (state.tokens.lastOrNull() is CalcToken.Operator) {
            state.tokens.dropLast(1)
        } else {
            state.tokens
        }
        if (trimmedTokens.isEmpty()) return state

        // Clean trailing decimal point on single number without adding noisy history.
        if (trimmedTokens.size == 1) {
            val only = trimmedTokens.first() as? CalcToken.Number ?: return state
            val parsed = parseNumber(only.raw) ?: return state
            val normalizedRaw = toRawString(parsed)
            return state.copy(
                tokens = listOf(CalcToken.Number(normalizedRaw)),
                completedExpression = "",
                justEvaluated = true,
                lastRepeatedOp = null,
                lastRepeatedOperand = null
            )
        }

        val lastOp = (trimmedTokens.getOrNull(trimmedTokens.size - 2) as? CalcToken.Operator)?.op
        val lastOperand = (trimmedTokens.lastOrNull() as? CalcToken.Number)?.raw

        return finishEvaluation(
            state = state,
            evalTokens = trimmedTokens,
            repeatOp = lastOp,
            repeatOperand = lastOperand
        )
    }

    private fun finishEvaluation(
        state: CalculatorState,
        evalTokens: List<CalcToken>,
        repeatOp: CalcOperator?,
        repeatOperand: String?
    ): CalculatorState {
        return when (val result = evaluateTokens(evalTokens)) {
            is EvalResult.Error -> state.copy(
                error = result.error,
                completedExpression = formatTokens(evalTokens),
                justEvaluated = false,
                lastRepeatedOp = null,
                lastRepeatedOperand = null
            )

            is EvalResult.Value -> {
                val formattedExpr = formatTokens(evalTokens)
                val formattedRes = formatBigDecimal(result.value)
                val rawRes = toRawString(result.value)
                val newEntry = CalcHistoryEntry(
                    id = state.nextHistoryId,
                    expression = formattedExpr,
                    result = formattedRes,
                    rawResult = rawRes
                )
                val updatedHistory = (listOf(newEntry) + state.history).take(MAX_HISTORY)
                state.copy(
                    tokens = listOf(CalcToken.Number(rawRes)),
                    completedExpression = "$formattedExpr =",
                    error = null,
                    justEvaluated = true,
                    lastRepeatedOp = repeatOp,
                    lastRepeatedOperand = repeatOperand,
                    history = updatedHistory,
                    nextHistoryId = state.nextHistoryId + 1L
                )
            }
        }
    }

    internal fun evaluateTokens(tokens: List<CalcToken>): EvalResult {
        if (tokens.isEmpty()) return EvalResult.Value(BigDecimal.ZERO)

        val values = ArrayList<BigDecimal>((tokens.size + 1) / 2)
        val ops = ArrayList<CalcOperator>(tokens.size / 2)

        for (token in tokens) {
            when (token) {
                is CalcToken.Number -> {
                    val parsed = parseNumber(token.raw) ?: return EvalResult.Error(CalculatorError.OVERFLOW)
                    values.add(parsed)
                }
                is CalcToken.Operator -> ops.add(token.op)
            }
        }

        if (values.isEmpty()) return EvalResult.Value(BigDecimal.ZERO)
        if (values.size != ops.size + 1) {
            // Safely drop trailing unmatched operator if present.
            while (ops.size >= values.size && ops.isNotEmpty()) {
                ops.removeAt(ops.lastIndex)
            }
        }

        // Pass 1: Multiply and Divide (left to right)
        val reducedValues = ArrayList<BigDecimal>(values.size)
        val reducedOps = ArrayList<CalcOperator>(ops.size)
        reducedValues.add(values[0])

        for (i in ops.indices) {
            val op = ops[i]
            val rhs = values[i + 1]
            when (op) {
                CalcOperator.MULTIPLY -> {
                    val product = try {
                        reducedValues[reducedValues.lastIndex].multiply(rhs, MATH_CONTEXT)
                    } catch (_: ArithmeticException) {
                        return EvalResult.Error(CalculatorError.OVERFLOW)
                    }
                    if (isOutOfRange(product)) return EvalResult.Error(CalculatorError.OVERFLOW)
                    reducedValues[reducedValues.lastIndex] = product
                }

                CalcOperator.DIVIDE -> {
                    if (rhs.compareTo(BigDecimal.ZERO) == 0) {
                        return EvalResult.Error(CalculatorError.DIVIDE_BY_ZERO)
                    }
                    val quotient = try {
                        reducedValues[reducedValues.lastIndex].divide(rhs, MATH_CONTEXT)
                    } catch (_: ArithmeticException) {
                        return EvalResult.Error(CalculatorError.OVERFLOW)
                    }
                    if (isOutOfRange(quotient)) return EvalResult.Error(CalculatorError.OVERFLOW)
                    reducedValues[reducedValues.lastIndex] = quotient
                }

                CalcOperator.ADD, CalcOperator.SUBTRACT -> {
                    reducedOps.add(op)
                    reducedValues.add(rhs)
                }
            }
        }

        // Pass 2: Add and Subtract (left to right)
        var acc = reducedValues[0]
        for (i in reducedOps.indices) {
            val rhs = reducedValues[i + 1]
            acc = try {
                when (reducedOps[i]) {
                    CalcOperator.ADD -> acc.add(rhs, MATH_CONTEXT)
                    CalcOperator.SUBTRACT -> acc.subtract(rhs, MATH_CONTEXT)
                    else -> acc
                }
            } catch (_: ArithmeticException) {
                return EvalResult.Error(CalculatorError.OVERFLOW)
            }
            if (isOutOfRange(acc)) return EvalResult.Error(CalculatorError.OVERFLOW)
        }

        val cleaned = normalizeZero(acc)
        return EvalResult.Value(cleaned)
    }

    internal fun formatTokens(tokens: List<CalcToken>): String {
        if (tokens.isEmpty()) return "0"
        return buildString {
            tokens.forEachIndexed { index, token ->
                when (token) {
                    is CalcToken.Number -> {
                        val formatted = formatRawNumber(token.raw)
                        if (index > 0 && token.raw.startsWith("-")) {
                            append('(').append(formatted).append(')')
                        } else {
                            append(formatted)
                        }
                    }

                    is CalcToken.Operator -> {
                        append(' ').append(token.op.symbol).append(' ')
                    }
                }
            }
        }.trimEnd()
    }

    internal fun formatRawNumber(raw: String): String {
        if (raw.isEmpty()) return "0"
        if ('e' in raw || 'E' in raw) {
            return raw.replace("-", "−").replace("E", "e")
        }
        val isNegative = raw.startsWith("-")
        val unsigned = if (isNegative) raw.drop(1) else raw
        val dotIndex = unsigned.indexOf('.')
        val intPart = if (dotIndex >= 0) unsigned.substring(0, dotIndex) else unsigned
        val fracPart = if (dotIndex >= 0) unsigned.substring(dotIndex) else ""

        val groupedInt = groupThousands(intPart)
        return buildString {
            if (isNegative) append('−')
            append(groupedInt)
            append(fracPart)
        }
    }

    private val SCI_UPPER_THRESHOLD = BigDecimal("1E12")
    private val SCI_LOWER_THRESHOLD = BigDecimal("1E-7")
    private val DISPLAY_SCI_CONTEXT = MathContext(7, RoundingMode.HALF_UP)
    private val RAW_SCI_CONTEXT = MathContext(10, RoundingMode.HALF_UP)

    internal fun formatBigDecimal(value: BigDecimal): String {
        val cleaned = normalizeZero(value)
        if (cleaned.compareTo(BigDecimal.ZERO) == 0) return "0"

        val absVal = cleaned.abs()
        val useScientific = absVal >= SCI_UPPER_THRESHOLD ||
            (absVal < SCI_LOWER_THRESHOLD && absVal > BigDecimal.ZERO)

        if (useScientific) {
            val rounded = cleaned.round(DISPLAY_SCI_CONTEXT).stripTrailingZeros()
            return rounded.toString()
                .replace("-", "−")
                .replace("E+", "e")
                .replace("E", "e")
        }

        val rounded = cleaned
            .setScale(DISPLAY_MAX_FRACTION_DIGITS, RoundingMode.HALF_UP)
            .stripTrailingZeros()
        val normalizedRounded = normalizeZero(rounded)
        if (normalizedRounded.abs() >= SCI_UPPER_THRESHOLD) {
            return normalizedRounded.round(DISPLAY_SCI_CONTEXT).stripTrailingZeros()
                .toString()
                .replace("-", "−")
                .replace("E+", "e")
                .replace("E", "e")
        }
        return formatRawNumber(normalizedRounded.toPlainString())
    }

    private fun toRawString(value: BigDecimal): String {
        val cleaned = normalizeZero(value)
        if (cleaned.compareTo(BigDecimal.ZERO) == 0) return "0"

        val absVal = cleaned.abs()
        val useScientific = absVal >= SCI_UPPER_THRESHOLD ||
            (absVal < SCI_LOWER_THRESHOLD && absVal > BigDecimal.ZERO)

        if (useScientific) {
            return cleaned.round(RAW_SCI_CONTEXT)
                .stripTrailingZeros()
                .toString()
                .replace("E+", "e")
                .replace("E", "e")
        }

        val rounded = cleaned
            .setScale(DISPLAY_MAX_FRACTION_DIGITS, RoundingMode.HALF_UP)
            .stripTrailingZeros()
        val normalizedRounded = normalizeZero(rounded)
        if (normalizedRounded.abs() >= SCI_UPPER_THRESHOLD) {
            return normalizedRounded.round(RAW_SCI_CONTEXT)
                .stripTrailingZeros()
                .toString()
                .replace("E+", "e")
                .replace("E", "e")
        }
        return normalizedRounded.toPlainString()
    }

    private fun groupThousands(digits: String): String {
        if (digits.length <= 3) return digits
        return buildString(digits.length + digits.length / 3) {
            val firstGroup = digits.length % 3
            var index = 0
            if (firstGroup > 0) {
                append(digits, 0, firstGroup)
                index = firstGroup
            }
            while (index < digits.length) {
                if (isNotEmpty()) append(',')
                append(digits, index, index + 3)
                index += 3
            }
        }
    }

    private fun parseNumber(raw: String): BigDecimal? {
        val normalized = when {
            raw.isEmpty() || raw == "-" || raw == "." || raw == "-." -> "0"
            raw.endsWith(".") -> raw.dropLast(1)
            else -> raw
        }
        return runCatching { BigDecimal(normalized) }.getOrNull()
    }

    private fun normalizeZero(value: BigDecimal): BigDecimal {
        return if (value.compareTo(BigDecimal.ZERO) == 0) BigDecimal.ZERO else value
    }

    private fun isOutOfRange(value: BigDecimal): Boolean {
        if (value.compareTo(BigDecimal.ZERO) == 0) return false
        val exponent = value.precision() - value.scale() - 1
        return exponent > MAX_EXPONENT || exponent < -MAX_EXPONENT
    }

    /**
     * R8-safe primitive list serialization so active calculations and history survive
     * theme switches, font changes, and configuration recreations.
     */
    internal fun serializeState(state: CalculatorState): List<String> {
        val out = ArrayList<String>(10 + state.tokens.size * 2 + state.history.size * 4)
        out.add(state.completedExpression)
        out.add(state.error?.name.orEmpty())
        out.add(if (state.justEvaluated) "1" else "0")
        out.add(state.lastRepeatedOp?.name.orEmpty())
        out.add(state.lastRepeatedOperand.orEmpty())
        out.add(state.nextHistoryId.toString())
        out.add(state.tokens.size.toString())
        for (token in state.tokens) {
            when (token) {
                is CalcToken.Number -> {
                    out.add("N")
                    out.add(token.raw)
                }
                is CalcToken.Operator -> {
                    out.add("O")
                    out.add(token.op.name)
                }
            }
        }
        out.add(state.history.size.toString())
        for (entry in state.history) {
            out.add(entry.id.toString())
            out.add(entry.expression)
            out.add(entry.result)
            out.add(entry.rawResult)
        }
        return out
    }

    internal fun deserializeState(data: List<String>): CalculatorState {
        if (data.size < 8) return CalculatorState()
        var idx = 0
        val completedExpression = data[idx++]
        val error = data[idx++].takeIf { it.isNotEmpty() }?.let { name ->
            CalculatorError.entries.firstOrNull { it.name == name }
        }
        val justEvaluated = data[idx++] == "1"
        val lastRepeatedOp = data[idx++].takeIf { it.isNotEmpty() }?.let { name ->
            CalcOperator.entries.firstOrNull { it.name == name }
        }
        val lastRepeatedOperand = data[idx++].takeIf { it.isNotEmpty() }
        val nextHistoryId = data[idx++].toLongOrNull() ?: 1L
        val tokenCount = data[idx++].toIntOrNull()?.coerceIn(0, MAX_TOKENS) ?: 0

        val tokens = ArrayList<CalcToken>(tokenCount.coerceAtLeast(1))
        repeat(tokenCount) {
            if (idx + 1 >= data.size) return@repeat
            val kind = data[idx++]
            val value = data[idx++]
            when (kind) {
                "N" -> tokens.add(CalcToken.Number(value))
                "O" -> CalcOperator.entries.firstOrNull { it.name == value }?.let {
                    tokens.add(CalcToken.Operator(it))
                }
            }
        }
        val safeTokens = tokens.ifEmpty { listOf(CalcToken.Number("0")) }

        val history = ArrayList<CalcHistoryEntry>()
        val seenHistoryIds = HashSet<Long>()
        var fallbackId = -1L
        if (idx < data.size) {
            val historyCount = data[idx++].toIntOrNull()?.coerceIn(0, MAX_HISTORY) ?: 0
            repeat(historyCount) {
                if (idx + 3 >= data.size) return@repeat
                val rawId = data[idx++].toLongOrNull()
                val id = if (rawId != null && rawId > 0L && seenHistoryIds.add(rawId)) {
                    rawId
                } else {
                    while (!seenHistoryIds.add(fallbackId)) fallbackId -= 1L
                    fallbackId--
                }
                val expression = data[idx++]
                val result = data[idx++]
                val rawResult = data[idx++]
                history.add(CalcHistoryEntry(id, expression, result, rawResult))
            }
        }

        return CalculatorState(
            tokens = safeTokens,
            completedExpression = completedExpression,
            error = error,
            justEvaluated = justEvaluated,
            lastRepeatedOp = lastRepeatedOp,
            lastRepeatedOperand = lastRepeatedOperand,
            history = history,
            nextHistoryId = nextHistoryId
        )
    }
}

val CalculatorStateSaver: Saver<CalculatorState, Any> = listSaver(
    save = { CalculatorEngine.serializeState(it) },
    restore = { CalculatorEngine.deserializeState(it) }
)
