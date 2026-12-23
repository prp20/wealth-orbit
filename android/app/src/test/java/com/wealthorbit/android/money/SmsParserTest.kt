package com.wealthorbit.android.money

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmsParserTest {
    @Test
    fun dropsOtpAndPersonalMessages() {
        assertNull(SmsParser.parse("VM-HDFCBK", "123456 is your OTP for login. Do not share."))
        assertNull(SmsParser.parse("AMAZON", "Your verification code is 998877"))
        assertNull(SmsParser.parse("+919876543210", "Hey, are we meeting tonight?"))
    }

    @Test
    fun parsesHdfcDebit() {
        val parsed = SmsParser.parse(
            "VM-HDFCBK",
            "Rs.1,250.00 debited from A/c XX4480 on 23-12-26 to SWIGGY. Avl Bal Rs.18,200.50",
        )!!
        assertEquals("DEBIT", parsed.direction)
        assertEquals("1250.00", parsed.amount)
        assertEquals("4480", parsed.accountHint)
        assertEquals("SWIGGY", parsed.merchant)
        assertEquals("food", parsed.category)
        assertFalse(parsed.needsDetails)
    }

    @Test
    fun parsesUpiCredit() {
        val parsed = SmsParser.parse(
            "AX-ICICIB",
            "INR 5,000.00 credited to A/c XX1122 on 22-12-26. UPI Ref 123. Avl Bal INR 22,100.00",
        )!!
        assertEquals("CREDIT", parsed.direction)
        assertEquals("5000.00", parsed.amount)
        assertEquals("income", parsed.category)
    }

    @Test
    fun unknownFinancialSmsNeedsDetailsWithoutInventingMerchant() {
        val parsed = SmsParser.parse(
            "JD-PAYTMB",
            "Paid Rs. 320.00 from wallet. Ref 99881",
        )!!
        assertEquals("320.00", parsed.amount)
        assertTrue(parsed.needsDetails)
        assertEquals("", parsed.merchant)
    }

    @Test
    fun detectsBillDueWithoutPosting() {
        val parsed = SmsParser.parse(
            "VM-HDFCBK",
            "Credit card XX9911 bill of Rs. 4,520.00 is due on 28-12-26.",
        )!!
        assertTrue(parsed.isBill)
        assertEquals("4520.00", parsed.amount)
        assertEquals("2026-12-28", parsed.dueDate)
    }

    @Test
    fun investmentSmsStaysPendingUntilQtyAndPriceExist() {
        val parsed = SmsParser.parse(
            "CAMS",
            "SIP of Rs. 5,000.00 processed for Folio 12345.",
        )!!
        assertTrue(parsed.isInvestment)
        assertEquals("investment", parsed.category)
        assertTrue(parsed.needsDetails)
    }

    @Test
    fun hashIsStableForSameSenderTimeAndBody() {
        val a = SmsParser.hash("VM-HDFCBK", 1_700_000_000_000, "Rs.10 debited")
        val b = SmsParser.hash("VM-HDFCBK", 1_700_000_000_000, "Rs.10 debited")
        val c = SmsParser.hash("VM-HDFCBK", 1_700_000_000_001, "Rs.10 debited")
        assertEquals(a, b)
        assertTrue(a != c)
    }
}
