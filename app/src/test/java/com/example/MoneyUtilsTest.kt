package com.example

import com.example.domain.MoneyUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyUtilsTest {

    @Test
    fun `parse positive INR amounts to exact integer paise`() {
        assertEquals(1500L, MoneyUtils.parsePositiveInrToPaise("15"))
        assertEquals(1550L, MoneyUtils.parsePositiveInrToPaise("15.5"))
        assertEquals(1575L, MoneyUtils.parsePositiveInrToPaise("15.75"))
        assertEquals(125050L, MoneyUtils.parsePositiveInrToPaise("₹1,250.50"))
        assertEquals(10L, MoneyUtils.parsePositiveInrToPaise("0.10"))
    }

    @Test
    fun `reject zero, negative, blank, and malformed amounts`() {
        assertNull(MoneyUtils.parsePositiveInrToPaise(""))
        assertNull(MoneyUtils.parsePositiveInrToPaise("   "))
        assertNull(MoneyUtils.parsePositiveInrToPaise("0"))
        assertNull(MoneyUtils.parsePositiveInrToPaise("0.00"))
        assertNull(MoneyUtils.parsePositiveInrToPaise("-15"))
        assertNull(MoneyUtils.parsePositiveInrToPaise("12.345"))
        assertNull(MoneyUtils.parsePositiveInrToPaise("abc"))
    }

    @Test
    fun `format paise in Indian numbering system`() {
        assertEquals("₹0.00", MoneyUtils.formatInr(0L))
        assertEquals("₹15.00", MoneyUtils.formatInr(1500L))
        assertEquals("₹15", MoneyUtils.formatInr(1500L, includeDecimals = false))
        assertEquals("₹1,23,456.75", MoneyUtils.formatInr(12345675L))
        assertEquals("-₹50.00", MoneyUtils.formatInr(-5000L))
    }

    @Test
    fun `paise to plain editable input round trips cleanly`() {
        assertEquals("15", MoneyUtils.paiseToPlainInput(1500L))
        assertEquals("15.50", MoneyUtils.paiseToPlainInput(1550L))
        assertEquals("1234.05", MoneyUtils.paiseToPlainInput(123405L))
    }

    @Test
    fun `parseValidAmountInrToPaise enforces Firestore upper bound`() {
        assertEquals(MoneyUtils.MAX_AMOUNT_PAISE, MoneyUtils.parseValidAmountInrToPaise("1000000000"))
        assertNull(MoneyUtils.parseValidAmountInrToPaise("1000000000.01"))
        assertNull(MoneyUtils.parseValidAmountInrToPaise("9999999999"))
        assertNull(MoneyUtils.parseValidAmountInrToPaise("0"))
    }
}
