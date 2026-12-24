package com.wealthorbit.android.money

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AxioCsvParserTest {
    private val report = """
        "","axio","EXPENSE","REPORT","","","","","","",""
        "Name","Sample","","","","","","","","",""
        "FROM","2026-12-01","TO","2026-12-31"
        "DATE","TIME","PLACE","AMOUNT","DR/CR","ACCOUNT","EXPENSE","INCOME","CATEGORY","TAGS","NOTE"
        "2026-12-01","08:52 AM","CHAI STALL","54","DR","HDFC  4480","Yes","'-","FOOD & DRINKS","",""
        "2026-12-01","11:30 AM","SELF TRANSFER","1,000","DR","HDFC  4480","No","'-","TRANSFER","",""
        "2026-12-03","06:46 PM","CREDIT CARD BILL PAYMENT","77,106.25","CR","Axis credit 7420","'-","No","BILL PAYMENT","",""
        "2026-12-05","12:43 PM","SALARY CREDIT","5,000","CR","HDFC  4480","'-","Yes","CREDIT","",""
        "2026-12-10","07:42 AM","GROWW","25,000","DR","Axis  1254","No","'-","INVESTMENT","#Online",""
        "","","","","","","POWERED","BY","axio","","https://axio.co.in"
    """.trimIndent()

    @Test
    fun parsesAxioExpenseRowsAndSkipsReportHeaders() {
        val rows = AxioCsvParser.parse(report)
        assertEquals(5, rows.size)
        val food = rows.first { it.merchant == "CHAI STALL" }
        assertEquals("2026-12-01", food.date)
        assertEquals("54.00", food.amount)
        assertEquals("DEBIT", food.direction)
        assertEquals("4480", food.account)
        assertEquals("food", food.category)
        assertEquals("axio", food.source)
        assertEquals("POSTED", food.status)
        assertFalse(food.transfer)
    }

    @Test
    fun marksTransfersInvestmentsAndNonIncomeCreditsOutOfSpend() {
        val rows = AxioCsvParser.parse(report)
        assertTrue(rows.first { it.merchant == "SELF TRANSFER" }.transfer)
        assertTrue(rows.first { it.merchant == "CREDIT CARD BILL PAYMENT" }.transfer)
        assertTrue(rows.first { it.merchant == "GROWW" }.transfer)
        assertEquals("investment", rows.first { it.merchant == "GROWW" }.category)
        val salary = rows.first { it.merchant == "SALARY CREDIT" }
        assertEquals("CREDIT", salary.direction)
        assertEquals("income", salary.category)
        assertFalse(salary.transfer)
        val totals = MoneyLedger.monthTotals(rows, "2026-12")
        assertEquals("54.00", totals.spend)
        assertEquals("5000.00", totals.income)
    }

    @Test
    fun reimportKeepsHistoryAndDoesNotDuplicateAxioRows() {
        val imported = AxioCsvParser.parse(report)
        val sms = MoneyTxn(
            id = "sms-1",
            date = "2026-12-01",
            amount = "54.00",
            direction = "DEBIT",
            category = "other",
            source = "sms",
            status = "PENDING",
            account = "4480",
            merchant = "UPI CHAI",
            smsHash = "hash-1",
        )
        val older = MoneyTxn(
            id = "old-1",
            date = "2026-11-02",
            amount = "320.00",
            direction = "DEBIT",
            category = "food",
            source = "sms",
            status = "POSTED",
            merchant = "SWIGGY",
        )
        val first = AxioImport.merge(listOf(sms, older), imported)
        val second = AxioImport.merge(first, imported)
        assertEquals(1, second.count { it.id == "old-1" })
        assertEquals(1, second.count { it.source == "sms" && it.smsHash == "hash-1" })
        assertEquals("IGNORED", second.first { it.id == "sms-1" }.status)
        assertEquals(imported.size, second.count { it.source == "axio" })
        assertEquals(first.size, second.size)
        assertEquals("54.00", MoneyLedger.monthTotals(second, "2026-12").spend)
        assertEquals("320.00", MoneyLedger.monthTotals(second, "2026-11").spend)
    }

    @Test
    fun ignoresSameMonthSmsDuplicateSoDecemberSpendIsNotCountedTwice() {
        val imported = AxioCsvParser.parse(report)
        val postedSms = MoneyTxn(
            id = "sms-posted",
            date = "2026-12-02",
            amount = "54.00",
            direction = "DEBIT",
            category = "other",
            source = "sms",
            status = "POSTED",
            account = "4480",
            merchant = "UPI CHAI",
            smsHash = "hash-posted",
        )
        val merged = AxioImport.merge(listOf(postedSms), imported)
        assertEquals("IGNORED", merged.first { it.id == "sms-posted" }.status)
        assertEquals("54.00", MoneyLedger.monthTotals(merged, "2026-12").spend)
        assertEquals(1, merged.count { it.id == "sms-posted" })
    }

    @Test
    fun doesNotIgnoreUnrelatedSameMonthSms() {
        val imported = AxioCsvParser.parse(report)
        val sms = MoneyTxn(
            id = "sms-other",
            date = "2026-12-20",
            amount = "54.00",
            direction = "DEBIT",
            category = "other",
            source = "sms",
            status = "POSTED",
            account = "9999",
            merchant = "OTHER SHOP",
            smsHash = "hash-other",
        )
        val merged = AxioImport.merge(listOf(sms), imported)
        assertEquals("POSTED", merged.first { it.id == "sms-other" }.status)
    }

    @Test
    fun parsesDecemberAxioExpenseReportWhenPresent() {
        val file = File("/home/prasad/Downloads/axio_expense_report_01-12-2026_to_31-12-2026.csv")
        if (!file.isFile) return
        val rows = AxioCsvParser.parse(file.readText())
        assertEquals(84, rows.size)
        assertEquals("2026-12-01", rows.minOf { it.date })
        assertEquals("2026-12-23", rows.maxOf { it.date })
        assertTrue(rows.all { it.source == "axio" && it.status == "POSTED" })
        assertEquals("61621.96", MoneyLedger.monthTotals(rows, "2026-12").spend)
        assertEquals("0.00", MoneyLedger.monthTotals(rows, "2026-12").income)
    }
}
