package com.future.tools.logic

import java.security.SecureRandom
import java.util.Random
import kotlin.math.pow

/** חישובים כספיים של הכלים, בלי Compose, כדי שיהיה אפשר לבדוק אותם בבדיקות יחידה. */
object FinanceMath {
    fun percentOf(amount: Double, percent: Double): Double = amount * percent / 100.0

    /** החזר חודשי בהלוואה בשיטת שפיצר. ריבית 0 מחלקת את הקרן שווה בשווה. */
    fun loanMonthlyPayment(principal: Double, annualRatePercent: Double, months: Int): Double {
        val n = months.coerceAtLeast(1)
        val monthlyRate = annualRatePercent / 100.0 / 12.0
        if (monthlyRate == 0.0) return principal / n
        val growth = (1 + monthlyRate).pow(n)
        return principal * monthlyRate * growth / (growth - 1)
    }
}

/** מחולל הסיסמאות. כל סוג תווים שנבחר מופיע לפחות פעם אחת. */
object PasswordGen {
    const val LOWER = "abcdefghijklmnopqrstuvwxyz"
    const val UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    const val DIGITS = "0123456789"
    const val SYMBOLS = "!@#\$%^&*()-_=+?"

    fun generate(
        length: Int,
        useUpper: Boolean,
        useDigits: Boolean,
        useSymbols: Boolean,
        random: Random = SecureRandom()
    ): String {
        val groups = buildList {
            add(LOWER)
            if (useUpper) add(UPPER)
            if (useDigits) add(DIGITS)
            if (useSymbols) add(SYMBOLS)
        }
        val n = length.coerceAtLeast(groups.size)
        val pool = groups.joinToString("")
        val chars = CharArray(n)
        groups.forEachIndexed { i, g -> chars[i] = g[random.nextInt(g.length)] }
        for (i in groups.size until n) chars[i] = pool[random.nextInt(pool.length)]
        // ערבוב Fisher-Yates כדי שהתווים המחייבים לא יישבו תמיד בהתחלה
        for (i in n - 1 downTo 1) {
            val j = random.nextInt(i + 1)
            val t = chars[i]; chars[i] = chars[j]; chars[j] = t
        }
        return String(chars)
    }

    /** 0 = חלשה, 1 = בינונית, 2 = חזקה. */
    fun strengthLevel(length: Int, useUpper: Boolean, useDigits: Boolean, useSymbols: Boolean): Int {
        val variety = 1 + listOf(useUpper, useDigits, useSymbols).count { it }
        val score = length * variety
        return when {
            score < 40 -> 0
            score < 70 -> 1
            else -> 2
        }
    }
}
