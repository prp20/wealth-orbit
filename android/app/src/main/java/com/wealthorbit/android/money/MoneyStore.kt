package com.wealthorbit.android.money

import android.content.Context
import java.io.File
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class MoneyAccount(
    val id: String,
    val name: String,
    val kind: String,
    val hint: String = "",
)

@Serializable
data class MoneyBudget(
    val category: String,
    val amount: String,
)

@Serializable
data class MoneySnapshot(
    val accounts: List<MoneyAccount> = emptyList(),
    val transactions: List<StoredMoneyTxn> = emptyList(),
    val budgets: List<MoneyBudget> = emptyList(),
    val ignoredHashes: List<String> = emptyList(),
)

@Serializable
data class StoredMoneyTxn(
    val id: String,
    val date: String,
    val amount: String,
    val direction: String,
    val category: String,
    val source: String,
    val status: String,
    val transfer: Boolean = false,
    val account: String = "",
    val merchant: String = "",
    val note: String = "",
    val smsHash: String = "",
    val vaultTransactionId: String = "",
    val pendingBody: String = "",
    val needsDetails: Boolean = false,
    val isBill: Boolean = false,
    val isInvestment: Boolean = false,
    val dueDate: String = "",
)

fun StoredMoneyTxn.toTxn() = MoneyTxn(
    id, date, amount, direction, category, source, status, transfer, account, merchant, note, smsHash, vaultTransactionId, pendingBody, needsDetails, isBill, isInvestment, dueDate,
)

fun MoneyTxn.toStored() = StoredMoneyTxn(
    id, date, amount, direction, category, source, status, transfer, account, merchant, note, smsHash, vaultTransactionId, pendingBody, needsDetails, isBill, isInvestment, dueDate,
)

class MoneyStore(context: Context) {
    private val file = File(context.applicationContext.filesDir, "money-ledger.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun load(): MoneySnapshot {
        if (!file.isFile) return seed()
        return runCatching { json.decodeFromString<MoneySnapshot>(file.readText()) }.getOrDefault(seed())
    }

    fun save(snapshot: MoneySnapshot) {
        file.writeText(json.encodeToString(snapshot))
    }

    fun importAxio(text: String): Pair<MoneySnapshot, Int> {
        val current = load()
        val imported = AxioCsvParser.parse(text)
        val merged = AxioImport.merge(current.transactions.map { it.toTxn() }, imported)
        val added = merged.count { it.source == "axio" } - current.transactions.count { it.source == "axio" }
        val nextAccounts = current.accounts.toMutableList()
        merged.filter { it.account.isNotBlank() }.forEach { txn ->
            if (nextAccounts.none { it.hint == txn.account || it.name == txn.account }) {
                nextAccounts += MoneyAccount(UUID.randomUUID().toString(), "Account ${txn.account}", "bank", txn.account)
            }
        }
        val next = current.copy(accounts = nextAccounts, transactions = merged.map { it.toStored() })
        save(next)
        return next to added
    }

    fun upsert(txn: MoneyTxn): MoneySnapshot {
        val current = load()
        val nextAccounts = current.accounts.toMutableList()
        if (txn.account.isNotBlank() && nextAccounts.none { it.hint == txn.account || it.name == txn.account }) {
            nextAccounts += MoneyAccount(UUID.randomUUID().toString(), "Account ${txn.account}", "bank", txn.account)
        }
        val rows = current.transactions.filterNot { it.id == txn.id || (txn.smsHash.isNotBlank() && it.smsHash == txn.smsHash) } + txn.toStored()
        val next = current.copy(accounts = nextAccounts, transactions = rows)
        save(next)
        return next
    }

    fun ignore(hash: String): MoneySnapshot {
        val current = load()
        val next = current.copy(
            ignoredHashes = (current.ignoredHashes + hash).distinct(),
            transactions = current.transactions.filterNot { it.smsHash == hash },
        )
        save(next)
        return next
    }

    fun saveBudget(category: String, amount: String): MoneySnapshot {
        val current = load()
        val next = current.copy(budgets = current.budgets.filterNot { it.category == category } + MoneyBudget(category, amount))
        save(next)
        return next
    }

    fun renameAccount(id: String, name: String): MoneySnapshot {
        val current = load()
        val next = current.copy(accounts = current.accounts.map { if (it.id == id) it.copy(name = name) else it })
        save(next)
        return next
    }

    private fun seed() = MoneySnapshot(
        accounts = listOf(
            MoneyAccount("cash", "Cash", "cash"),
            MoneyAccount("upi", "UPI", "upi"),
        ),
    )
}

val DEFAULT_CATEGORIES = listOf("food", "transport", "bills", "shopping", "transfer", "income", "investment", "other")
