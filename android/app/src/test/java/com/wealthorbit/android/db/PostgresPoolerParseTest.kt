package com.wealthorbit.android.db

import org.junit.Assert.assertEquals
import org.junit.Test

class PostgresPoolerParseTest {
    @Test
    fun passwordWithAtSign_parsesHostCorrectly() {
        val parsed = PostgresPooler.parsePostgresUri(
            "postgresql://wealth_orbit_android.ref:p@ss@332@aws-0-ap-southeast-2.pooler.supabase.com:5432/postgres?sslmode=require",
        )
        assertEquals("jdbc:postgresql://aws-0-ap-southeast-2.pooler.supabase.com:5432/postgres", parsed.jdbcUrl)
        assertEquals("wealth_orbit_android.ref", parsed.user)
        assertEquals("p@ss@332", parsed.password)
        assertEquals("require", parsed.sslMode)
    }

    @Test
    fun percentEncodedPassword_decodes() {
        val parsed = PostgresPooler.parsePostgresUri(
            "postgresql://u:p%40ss@host:5432/postgres",
        )
        assertEquals("p@ss", parsed.password)
        assertEquals("jdbc:postgresql://host:5432/postgres", parsed.jdbcUrl)
    }
}
