package com.wealthorbit.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchlistCodecTest {
    @Test
    fun encodeDecodeRoundTrip() {
        val items = listOf(
            WatchItem("STOCK", "RELIANCE", "RELIANCE"),
            WatchItem("FUND", "122639", "Parag Parikh Flexi Cap"),
        )
        val decoded = WatchlistStore.decode(WatchlistStore.encode(items))
        assertEquals(items, decoded)
    }

    @Test
    fun invalidJsonReturnsEmpty() {
        assertTrue(WatchlistStore.decode("not-json").isEmpty())
    }
}
