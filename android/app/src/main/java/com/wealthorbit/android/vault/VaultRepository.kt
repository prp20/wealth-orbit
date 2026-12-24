package com.wealthorbit.android.vault

import com.wealthorbit.android.db.AppConfig
import com.wealthorbit.android.db.PostgresPooler
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.Instant
import java.util.UUID

data class VaultRow(
    val userId: String,
    val vaultGeneration: Int,
    val version: Int,
    val ciphertext: String,
    val updatedAt: Instant?,
)

data class HoldingView(
    val assetName: String,
    val quantity: String,
    val investedAmount: String,
    val currentValue: String = "",
    val assetType: String = "",
    val externalId: String = "",
    val folio: String = "",
)

data class TransactionView(
    val assetName: String,
    val type: String,
    val quantity: String,
    val amount: String,
    val price: String,
    val date: String,
    val transactionId: String = "",
    val assetType: String = "",
    val externalId: String = "",
)

data class DecryptedPortfolio(
    val vaultGeneration: Int,
    val version: Int,
    val holdings: List<HoldingView>,
    val transactions: List<TransactionView> = emptyList(),
    val assetCount: Int,
    val transactionCount: Int,
)

class VaultConflictException(message: String) : Exception(message)

private val vaultJson = Json { ignoreUnknownKeys = true }

private fun JsonObject.str(key: String, fallback: String = ""): String =
    this[key]?.jsonPrimitive?.contentOrNull ?: fallback

fun parseVaultSnapshot(json: String, vaultGeneration: Int, version: Int): DecryptedPortfolio {
    val root = vaultJson.parseToJsonElement(json).jsonObject
    val assets = root["assets"] as? JsonArray ?: JsonArray(emptyList())
    val nameById = mutableMapOf<String, String>()
    val typeById = mutableMapOf<String, String>()
    val externalById = mutableMapOf<String, String>()
    for (element in assets) {
        val a = element.jsonObject
        val id = a.str("asset_id")
        nameById[id] = a.str("asset_name").ifBlank { a.str("external_id") }
        typeById[id] = a.str("asset_type")
        externalById[id] = a.str("external_id")
    }
    val holdingsJson = root["holdings"] as? JsonArray ?: JsonArray(emptyList())
    val holdings = holdingsJson.map { element ->
        val h = element.jsonObject
        val assetId = h.str("asset_id")
        HoldingView(
            assetName = nameById[assetId] ?: assetId,
            quantity = h.str("current_quantity"),
            investedAmount = h.str("invested_amount"),
            assetType = typeById[assetId].orEmpty(),
            externalId = externalById[assetId].orEmpty(),
        )
    }
    val tx = root["transactions"] as? JsonArray ?: JsonArray(emptyList())
    val transactions = tx.map { element ->
        val t = element.jsonObject
        val assetId = t.str("asset_id")
        TransactionView(
            assetName = nameById[assetId] ?: assetId,
            type = t.str("transaction_type"),
            quantity = t.str("quantity"),
            amount = t.str("transaction_amount"),
            price = t.str("price_per_unit"),
            date = t.str("transaction_date"),
            transactionId = t.str("transaction_id"),
            assetType = typeById[assetId].orEmpty(),
            externalId = externalById[assetId].orEmpty(),
        )
    }.sortedByDescending { it.date }
    return DecryptedPortfolio(
        vaultGeneration = vaultGeneration,
        version = version,
        holdings = holdings,
        transactions = transactions,
        assetCount = assets.size,
        transactionCount = tx.size,
    )
}

class VaultRepository {
    fun fetchRow(config: AppConfig): VaultRow? {
        PostgresPooler.openVault(config).use { conn ->
            conn.prepareStatement(
                """
                SELECT user_id, vault_generation, version, ciphertext, updated_at
                FROM public.portfolio_vault
                WHERE user_id = ?::uuid
                """.trimIndent(),
            ).use { stmt ->
                stmt.setObject(1, UUID.fromString(config.vaultUserId))
                stmt.executeQuery().use { rs ->
                    if (!rs.next()) return null
                    return VaultRow(
                        userId = rs.getObject("user_id").toString(),
                        vaultGeneration = rs.getInt("vault_generation"),
                        version = rs.getInt("version"),
                        ciphertext = rs.getString("ciphertext"),
                        updatedAt = rs.getTimestamp("updated_at")?.toInstant(),
                    )
                }
            }
        }
    }

    fun loadDecrypted(config: AppConfig): DecryptedPortfolio? {
        val row = fetchRow(config) ?: return null
        val json = VaultCrypto.decryptSnapshot(
            row.ciphertext,
            secret = config.encryptionSecret,
            userId = config.vaultUserId,
            vaultGeneration = row.vaultGeneration,
        )
        return parseVaultSnapshot(json, row.vaultGeneration, row.version)
    }

    /**
     * Optimistic put: client sends expected current [expectedVersion];
     * server row must match, then version becomes expectedVersion+1.
     */
    fun putCiphertext(
        config: AppConfig,
        expectedVersion: Int,
        ciphertext: String,
        vaultGeneration: Int,
    ): Int {
        PostgresPooler.openVault(config).use { conn ->
            conn.autoCommit = false
            try {
                val user = UUID.fromString(config.vaultUserId)
                conn.prepareStatement(
                    "SELECT version FROM public.portfolio_vault WHERE user_id = ?::uuid FOR UPDATE",
                ).use { stmt ->
                    stmt.setObject(1, user)
                    stmt.executeQuery().use { rs ->
                        if (!rs.next()) {
                            if (expectedVersion != 0) {
                                throw VaultConflictException("vault missing; expected version $expectedVersion")
                            }
                            conn.prepareStatement(
                                """
                                INSERT INTO public.portfolio_vault
                                  (user_id, vault_generation, version, ciphertext, updated_at)
                                VALUES (?::uuid, ?, 1, ?, NOW())
                                """.trimIndent(),
                            ).use { insert ->
                                insert.setObject(1, user)
                                insert.setInt(2, vaultGeneration)
                                insert.setString(3, ciphertext)
                                insert.executeUpdate()
                            }
                            conn.commit()
                            return 1
                        }
                        val current = rs.getInt("version")
                        if (current != expectedVersion) {
                            throw VaultConflictException(
                                "stale version: current=$current expected=$expectedVersion",
                            )
                        }
                    }
                }
                val next = expectedVersion + 1
                conn.prepareStatement(
                    """
                    UPDATE public.portfolio_vault
                    SET version = ?, ciphertext = ?, updated_at = NOW()
                    WHERE user_id = ?::uuid AND version = ?
                    """.trimIndent(),
                ).use { upd ->
                    upd.setInt(1, next)
                    upd.setString(2, ciphertext)
                    upd.setObject(3, user)
                    upd.setInt(4, expectedVersion)
                    val n = upd.executeUpdate()
                    if (n != 1) {
                        throw VaultConflictException("concurrent update")
                    }
                }
                conn.commit()
                return next
            } catch (e: Exception) {
                conn.rollback()
                throw e
            }
        }
    }
}
