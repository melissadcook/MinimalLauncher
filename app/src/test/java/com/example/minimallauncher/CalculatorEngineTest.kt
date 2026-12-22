package com.example.minimallauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalculatorEngineTest {

    private fun typeDigits(state: CalculatorState, text: String): CalculatorState {
        var current = state
        for (ch in text) {
            current = when (ch) {
                in '0'..'9' -> CalculatorEngine.inputDigit(current, ch)
                '.' -> CalculatorEngine.inputDecimal(current)
                '+' -> CalculatorEngine.inputOperator(current, CalcOperator.ADD)
                '-' -> CalculatorEngine.inputOperator(current, CalcOperator.SUBTRACT)
                '*' -> CalculatorEngine.inputOperator(current, CalcOperator.MULTIPLY)
                '/' -> CalculatorEngine.inputOperator(current, CalcOperator.DIVIDE)
                '%' -> CalculatorEngine.applyPercent(current)
                '=' -> CalculatorEngine.evaluate(current)
                else -> current
            }
        }
        return current
    }

    @Test
    fun respectsOrderOfOperationsAndLivePreview() {
        val typed = typeDigits(CalculatorState(), "2+3*4")
        assertEquals("2 + 3 × 4", typed.expressionDisplay)
        assertEquals("14", typed.previewDisplay)

        val evaluated = CalculatorEngine.evaluate(typed)
        assertEquals("14", evaluated.expressionDisplay)
        assertEquals("2 + 3 × 4 =", evaluated.completedExpression)
        assertEquals("", evaluated.previewDisplay)
        assertEquals(1, evaluated.history.size)
        assertEquals("14", evaluated.history.first().result)
    }

    @Test
    fun avoidsFloatingPointDrift() {
        val evaluated = typeDigits(CalculatorState(), "0.1+0.2=")
        assertEquals("0.3", evaluated.expressionDisplay)
        assertNull(evaluated.error)
    }

    @Test
    fun smartPercentWorksForAdditionSubtractionAndStandalone() {
        val addPct = typeDigits(CalculatorState(), "200+10%=")
        assertEquals("220", addPct.expressionDisplay)

        val subPct = typeDigits(CalculatorState(), "80-25%=")
        assertEquals("60", subPct.expressionDisplay)

        val standalonePct = typeDigits(CalculatorState(), "50%=")
        assertEquals("0.5", standalonePct.expressionDisplay)
    }

    @Test
    fun divideByZeroProducesErrorAndRecoversCleanly() {
        val err = typeDigits(CalculatorState(), "42/0=")
        assertEquals(CalculatorError.DIVIDE_BY_ZERO, err.error)

        val recovered = CalculatorEngine.inputDigit(err, '7')
        assertNull(recovered.error)
        assertEquals("7", recovered.expressionDisplay)
    }

    @Test
    fun repeatsLastOperationOnSubsequentEquals() {
        var state = typeDigits(CalculatorState(), "10+5=")
        assertEquals("15", state.expressionDisplay)

        state = CalculatorEngine.evaluate(state)
        assertEquals("20", state.expressionDisplay)

        state = CalculatorEngine.evaluate(state)
        assertEquals("25", state.expressionDisplay)
    }

    @Test
    fun continuesCalculationWhenOperatorFollowsEquals() {
        val state = typeDigits(CalculatorState(), "6*7=+8=")
        assertEquals("50", state.expressionDisplay)
    }

    @Test
    fun startsFreshCalculationWhenDigitFollowsEquals() {
        val state = typeDigits(CalculatorState(), "6*7=9")
        assertEquals("9", state.expressionDisplay)
        assertEquals("", state.completedExpression)
    }

    @Test
    fun formatsThousandsSeparatorsAndPreservesTrailingDecimal() {
        val state = typeDigits(CalculatorState(), "1234567.05")
        assertEquals("1,234,567.05", state.expressionDisplay)

        val trailingDot = typeDigits(CalculatorState(), "1200.")
        assertEquals("1,200.", trailingDot.expressionDisplay)
    }

    @Test
    fun toggleSignAndBackspaceBehaveCleanly() {
        var state = typeDigits(CalculatorState(), "15")
        state = CalculatorEngine.toggleSign(state)
        assertEquals("−15", state.expressionDisplay)

        state = CalculatorEngine.backspace(state)
        assertEquals("−1", state.expressionDisplay)

        state = CalculatorEngine.backspace(state)
        assertEquals("0", state.expressionDisplay)
    }

    @Test
    fun replacesTrailingOperatorAndRecallsHistory() {
        var state = typeDigits(CalculatorState(), "10+5=")
        val entry = state.history.first()

        state = typeDigits(state, "20+-")
        assertEquals(CalcOperator.SUBTRACT, state.activeOperator)
        assertEquals("20 −", state.expressionDisplay)

        state = CalculatorEngine.recallFromHistory(state, entry)
        assertEquals("20 − 15", state.expressionDisplay)
        assertEquals("5", state.previewDisplay)

        val finalState = CalculatorEngine.evaluate(state)
        assertEquals("5", finalState.expressionDisplay)
        assertTrue(finalState.history.size == 2)
    }

    @Test
    fun serializeAndDeserializePreservesExpressionAndHistory() {
        val computed = typeDigits(CalculatorState(), "1250*12=")
        val continued = typeDigits(computed, "+750")

        val saved = CalculatorEngine.serializeState(continued)
        val restored = CalculatorEngine.deserializeState(saved)

        assertEquals(continued, restored)
        assertEquals("15,000 + 750", restored.expressionDisplay)
        assertEquals("15,750", restored.previewDisplay)
        assertEquals(1, restored.history.size)
        assertEquals("15,000", restored.history.first().result)
    }

    @Test
    fun replacesScientificNotationOnDigitOrDecimalAndClearsStaleRepeatEquals() {
        val sciState = CalculatorState(
            tokens = listOf(CalcToken.Number("1e-8")),
            justEvaluated = false
        )
        val afterDigit = CalculatorEngine.inputDigit(sciState, '5')
        assertEquals("5", afterDigit.expressionDisplay)
        assertEquals(null, afterDigit.error)

        val afterDecimal = CalculatorEngine.inputDecimal(sciState)
        assertEquals("0.", afterDecimal.expressionDisplay)
        assertEquals(null, afterDecimal.error)

        // 10 + 5 = 15, toggleSign -> -15, pressing '=' twice must not reapply + 5
        var s = CalculatorState()
        s = CalculatorEngine.inputDigit(s, '1')
        s = CalculatorEngine.inputDigit(s, '0')
        s = CalculatorEngine.inputOperator(s, CalcOperator.ADD)
        s = CalculatorEngine.inputDigit(s, '5')
        s = CalculatorEngine.evaluate(s)
        assertEquals("15", s.expressionDisplay)

        s = CalculatorEngine.toggleSign(s)
        s = CalculatorEngine.evaluate(s)
        s = CalculatorEngine.evaluate(s)
        assertEquals("−15", s.expressionDisplay)
    }

    @Test
    fun deduplicatesMalformedHistoryIdsOnDeserialize() {
        val raw = listOf(
            "", "", "0", "", "", "1", "1", "N", "0",
            "2",
            "0", "1 + 1", "2", "2",
            "0", "2 + 2", "4", "4"
        )
        val restored = CalculatorEngine.deserializeState(raw)
        assertEquals(2, restored.history.size)
        assertEquals(2, restored.history.map { it.id }.toSet().size)
    }
}
