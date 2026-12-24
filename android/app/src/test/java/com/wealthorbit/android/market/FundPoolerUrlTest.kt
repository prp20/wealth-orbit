package com.wealthorbit.android.market

import com.wealthorbit.android.db.AppConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class FundPoolerUrlTest {
    @Test
    fun missingMfPoolerUrlFailsClosed() {
        val cfg = AppConfig(
            poolerUrl = "postgresql://stock@host/db",
            encryptionSecret = "secret",
            vaultUserId = "11111111-1111-1111-1111-111111111111",
        )
        try {
            MarketCatalog().funds(cfg)
            fail("expected missing MF URL to fail closed")
        } catch (error: IllegalStateException) {
            assertEquals("Fund catalog is not available on this connection", error.message)
        }
    }
}
