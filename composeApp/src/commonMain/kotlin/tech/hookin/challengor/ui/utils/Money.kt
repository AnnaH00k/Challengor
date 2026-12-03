package tech.hookin.challengor.ui.utils

import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tech.hookin.challengor.ui.LocalAppContainer

/** The currency picked in Settings. */
@Composable
fun rememberCurrency(): AppCurrency =
    AppCurrency.of(LocalAppContainer.current.preferences.currency.collectAsStateWithLifecycle().value)

/**
 * The currencies earnings can be shown in, each written the way it is usually written:
 * "1.234,50 €", "$1,234.50", "£1,234.50", "CHF 1'234.50". One is picked for the whole app in Settings.
 */
enum class AppCurrency(
    val code: String,
    val label: String,
    private val symbol: String,
    private val symbolFirst: Boolean,
    private val grouping: Char,
    private val decimal: Char,
) {
    EUR("EUR", "Euro (€)", "€", symbolFirst = false, grouping = '.', decimal = ','),
    USD("USD", "US dollar ($)", "$", symbolFirst = true, grouping = ',', decimal = '.'),
    GBP("GBP", "British pound (£)", "£", symbolFirst = true, grouping = ',', decimal = '.'),
    CHF("CHF", "Swiss franc (CHF)", "CHF ", symbolFirst = true, grouping = '\'', decimal = '.'),
    ;

    /** [cents] written out, e.g. "1.234,50 €". */
    fun format(cents: Long): String {
        val sign = if (cents < 0) "-" else ""
        val abs = kotlin.math.abs(cents)
        val whole = (abs / 100).toString().reversed().chunked(3).joinToString(grouping.toString()).reversed()
        val number = "$whole$decimal${(abs % 100).toString().padStart(2, '0')}"
        return if (symbolFirst) "$sign$symbol$number" else "$sign$number $symbol"
    }

    /** The symbol for labels like "€ / h". */
    val short: String get() = symbol.trim()

    /** [cents] as typed into a field: "17,50" or "17.50", without grouping; whole amounts without decimals. */
    fun toInput(cents: Long): String =
        if (cents % 100 == 0L) (cents / 100).toString() else "${cents / 100}$decimal${(cents % 100).toString().padStart(2, '0')}"

    companion object {
        fun of(code: String): AppCurrency = entries.find { it.code == code } ?: EUR

        /**
         * Cents of a typed amount: "17", "17,5", "17.50", "1.234,50"; `null` if it isn't a non-negative
         * amount with at most two decimals. The last `,` or `.` followed by one or two digits is the decimal point.
         */
        fun parseCents(text: String): Long? {
            val clean = text.trim().replace(" ", "").replace("'", "").removePrefix("€").removeSuffix("€").trim()
            if (clean.isEmpty() || clean.any { !it.isDigit() && it != ',' && it != '.' }) return null
            val point = clean.indexOfLast { it == ',' || it == '.' }
            val decimals = if (point >= 0) clean.length - point - 1 else 0
            val (whole, fraction) = if (point >= 0 && decimals in 1..2) {
                clean.substring(0, point) to clean.substring(point + 1).padEnd(2, '0')
            } else {
                clean to "00"
            }
            val digits = whole.filter { it.isDigit() }
            if (digits.length > 9) return null
            return (digits.ifEmpty { "0" }.toLong()) * 100 + fraction.toLong()
        }
    }
}
