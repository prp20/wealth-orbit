package com.wealthorbit.android.db

import android.util.Log
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException
import java.util.Properties

object PostgresPooler {
    private const val TAG = "WealthOrbit.Postgres"

    /**
     * Open a JDBC connection from a postgres/postgresql URI.
     *
     * Passwords may contain `@`, `:`, `/`, etc. We split userinfo on the **last**
     * `@` before the host and pass user/password via Properties.
     *
     * `loginTimeout` is left at 0 so pgjdbc does **not** use its ConnectThread
     * (which wraps real Android/SSL failures as the opaque
     * "Something unusual has occurred..." message).
     */
    fun open(poolerUrl: String): Connection {
        Class.forName("org.postgresql.Driver")
        val parsed = parsePostgresUri(poolerUrl.trim())
        require(parsed.user.isNotBlank()) { "DB user is blank in pooler URL" }
        require(parsed.password.isNotEmpty()) {
            "DB password is empty after parsing pooler URL (check encoding / import file)"
        }

        val props = Properties().apply {
            setProperty("user", parsed.user)
            setProperty("password", parsed.password)
            setProperty("ssl", "true")
            setProperty("sslmode", parsed.sslMode)
            // Avoid Kerberos/GSS paths that are broken on Android.
            setProperty("gssEncMode", "disable")
            // Prefer calling-thread connect so the real cause is not wrapped.
            setProperty("loginTimeout", "0")
            setProperty("connectTimeout", "20")
            setProperty("socketTimeout", "60")
            setProperty("tcpKeepAlive", "true")
            setProperty("ApplicationName", "wealth-orbit-android")
        }

        Log.i(
            TAG,
            "connect jdbc=${parsed.jdbcUrl} user=${parsed.user} sslmode=${parsed.sslMode} pwLen=${parsed.password.length}",
        )

        return try {
            val conn = DriverManager.getConnection(parsed.jdbcUrl, props)
            Log.i(TAG, "connect OK")
            conn
        } catch (t: Throwable) {
            val detail = formatThrowable(t)
            Log.e(TAG, "connect failed: $detail", t)
            throw SQLException(detail, t)
        }
    }

    fun openVault(config: AppConfig): Connection {
        val conn = open(config.poolerUrl)
        conn.prepareStatement("SELECT set_config('app.vault_user_id', ?, false)").use { stmt ->
            stmt.setString(1, config.vaultUserId)
            stmt.executeQuery().close()
        }
        return conn
    }

    fun restrictAgent(conn: Connection) {
        runCatching {
            conn.createStatement().use { it.execute("SET ROLE wealth_orbit_android_agent") }
        }.onFailure {
            Log.w(TAG, "agent role unavailable; SQL allowlist still applies: ${it.message}")
        }
    }

    fun formatThrowable(t: Throwable): String {
        val parts = mutableListOf<String>()
        var cur: Throwable? = t
        var depth = 0
        while (cur != null && depth < 6) {
            val msg = (cur.message ?: cur.javaClass.simpleName).trim()
            if (msg.isNotEmpty() && parts.none { it.contains(msg) }) {
                parts += msg
            }
            cur = cur.cause
            depth++
        }
        return parts.joinToString(" → ").ifBlank { t.toString() }
    }

    internal data class Parsed(
        val jdbcUrl: String,
        val user: String,
        val password: String,
        val sslMode: String,
    )

    internal fun parsePostgresUri(raw: String): Parsed {
        var url = raw.trim()
        if (url.startsWith("jdbc:")) {
            url = url.removePrefix("jdbc:")
        }
        require(url.startsWith("postgresql://") || url.startsWith("postgres://")) {
            "Expected postgresql:// URI"
        }

        val withoutScheme = url.substringAfter("://")
        val at = withoutScheme.lastIndexOf('@')
        require(at > 0) { "URI missing userinfo@host" }

        val userInfo = withoutScheme.substring(0, at)
        val hostAndRest = withoutScheme.substring(at + 1)
        val colon = userInfo.indexOf(':')
        require(colon >= 0) { "URI missing password" }

        val user = decode(userInfo.substring(0, colon))
        val password = decode(userInfo.substring(colon + 1))

        val queryStart = hostAndRest.indexOf('?')
        val hostPath = if (queryStart >= 0) hostAndRest.substring(0, queryStart) else hostAndRest
        val query = if (queryStart >= 0) hostAndRest.substring(queryStart + 1) else ""
        val params = query.split('&').filter { it.isNotBlank() }.associate {
            val eq = it.indexOf('=')
            if (eq < 0) it to ""
            else it.substring(0, eq) to decode(it.substring(eq + 1))
        }
        val sslMode = params["sslmode"].orEmpty().ifBlank { "require" }

        val jdbcUrl = "jdbc:postgresql://$hostPath"
        return Parsed(jdbcUrl = jdbcUrl, user = user, password = password, sslMode = sslMode)
    }

    private fun decode(value: String): String =
        URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8.name())
}
