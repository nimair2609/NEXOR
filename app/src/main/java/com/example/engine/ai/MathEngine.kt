package com.example.engine.ai

import java.text.DecimalFormat
import java.util.Locale
import java.util.regex.Pattern
import kotlin.math.pow
import kotlin.math.sqrt

object MathEngine {

    private val decimalFormat = DecimalFormat("#,##0.##")

    fun evaluate(query: String): String? {
        val clean = query.lowercase(Locale.ROOT)
            .replace("what is", "")
            .replace("calculate", "")
            .replace("evaluate", "")
            .replace("solve", "")
            .replace("equals to", "")
            .replace("equals", "")
            .replace("equal to", "")
            .replace("?", "")
            .trim()

        // 1. Percentage check: "15 percent of 800" or "15% of 800"
        val pctPattern = Pattern.compile("([0-9.]+)\\s*(?:percent|%)\\s*(?:of)\\s*([0-9.]+)")
        val pctMatcher = pctPattern.matcher(clean)
        if (pctMatcher.find()) {
            val p = pctMatcher.group(1)?.toDoubleOrNull()
            val total = pctMatcher.group(2)?.toDoubleOrNull()
            if (p != null && total != null) {
                val res = (p / 100.0) * total
                return "${formatNum(p)}% of ${formatNum(total)} is ${formatNum(res)}."
            }
        }

        // 2. Square root: "square root of 144" or "sqrt of 144"
        val sqrtPattern = Pattern.compile("(?:square root|sqrt)(?:\\s+of)?\\s+([0-9.]+)")
        val sqrtMatcher = sqrtPattern.matcher(clean)
        if (sqrtMatcher.find()) {
            val n = sqrtMatcher.group(1)?.toDoubleOrNull()
            if (n != null) {
                if (n < 0) return "Cannot calculate the real square root of a negative number."
                val res = sqrt(n)
                return "The square root of ${formatNum(n)} is ${formatNum(res)}."
            }
        }

        // 3. Power: "2 to the power 8" or "2 power 8" or "2 ^ 8"
        val powPattern = Pattern.compile("([0-9.]+)\\s*(?:to the power of|to the power|power|\\^)\\s*([0-9.]+)")
        val powMatcher = powPattern.matcher(clean)
        if (powMatcher.find()) {
            val base = powMatcher.group(1)?.toDoubleOrNull()
            val exp = powMatcher.group(2)?.toDoubleOrNull()
            if (base != null && exp != null) {
                val res = base.pow(exp)
                return "${formatNum(base)} raised to the power of ${formatNum(exp)} is ${formatNum(res)}."
            }
        }

        // 4. Basic arithmetic: e.g. "25 * 4", "500 + 250", "100 / 4", "100 - 35"
        val arithPattern = Pattern.compile("([0-9.]+)\\s*([+\\-*/xX]|plus|minus|times|multiplied by|into|divided by|divide by|over)\\s*([0-9.]+)")
        val arithMatcher = arithPattern.matcher(clean)
        if (arithMatcher.find()) {
            val n1 = arithMatcher.group(1)?.toDoubleOrNull()
            val op = arithMatcher.group(2)?.trim() ?: ""
            val n2 = arithMatcher.group(3)?.toDoubleOrNull()

            if (n1 != null && n2 != null) {
                val (result, opWord) = when {
                    op == "+" || op == "plus" -> Pair(n1 + n2, "plus")
                    op == "-" || op == "minus" -> Pair(n1 - n2, "minus")
                    op == "*" || op == "x" || op == "X" || op.contains("multipl") || op == "times" || op == "into" -> Pair(n1 * n2, "multiplied by")
                    op == "/" || op.contains("divid") || op == "over" -> {
                        if (n2 == 0.0) return "Division by zero is undefined."
                        Pair(n1 / n2, "divided by")
                    }
                    else -> Pair(null, "")
                }

                if (result != null) {
                    return "${formatNum(n1)} $opWord ${formatNum(n2)} is ${formatNum(result)}."
                }
            }
        }

        return null
    }

    private fun formatNum(n: Double): String {
        return if (n % 1.0 == 0.0) {
            decimalFormat.format(n.toLong())
        } else {
            decimalFormat.format(n)
        }
    }
}
