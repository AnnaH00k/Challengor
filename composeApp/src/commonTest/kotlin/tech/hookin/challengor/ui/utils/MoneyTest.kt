package tech.hookin.challengor.ui.utils

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MoneyTest {
    @Test
    fun eachCurrencyIsWrittenItsUsualWay() {
        assertEquals("1.234,50 €", AppCurrency.EUR.format(123_450))
        assertEquals("17,00 €", AppCurrency.EUR.format(1700))
        assertEquals("0,05 €", AppCurrency.EUR.format(5))
        assertEquals("$1,234,567.89", AppCurrency.USD.format(123_456_789))
        assertEquals("£0.00", AppCurrency.GBP.format(0))
        assertEquals("CHF 1'234.50", AppCurrency.CHF.format(123_450))
        assertEquals(AppCurrency.EUR, AppCurrency.of("nope"))
    }

    @Test
    fun typedAmounts() {
        assertEquals(1700, AppCurrency.parseCents("17"))
        assertEquals(1750, AppCurrency.parseCents("17,5"))
        assertEquals(1750, AppCurrency.parseCents("17.50 €"))
        assertEquals(123_450, AppCurrency.parseCents("1.234,50"))
        assertEquals(123_450, AppCurrency.parseCents("1,234.50"))
        assertEquals(123_400, AppCurrency.parseCents("1.234"))
        assertNull(AppCurrency.parseCents(""))
        assertNull(AppCurrency.parseCents("-3"))
        assertNull(AppCurrency.parseCents("abc"))
        assertEquals("17", AppCurrency.EUR.toInput(1700))
        assertEquals("17,50", AppCurrency.EUR.toInput(1750))
    }
}
