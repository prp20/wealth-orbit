package com.wealthorbit.android.money

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MoneyStoreTest {
    @Test
    fun writesAtomicallyAndReloads() {
        val file = File.createTempFile("money-ledger", ".json")
        file.delete()
        val store = MoneyStore(file)
        store.upsert(
            MoneyTxn(
                id = "t1",
                date = "2026-12-02",
                amount = "54.00",
                direction = "DEBIT",
                category = "food",
                source = "manual",
                status = "POSTED",
            ),
        )
        assertEquals(1, store.load().transactions.size)
        assertTrue(!File(file.parentFile, "${file.name}.tmp").exists())
    }

    @Test(expected = CorruptMoneyLedgerException::class)
    fun failsClosedOnCorruptLedger() {
        val file = File.createTempFile("money-ledger", ".json")
        file.writeText("{not-json")
        MoneyStore(file).load()
    }
}
