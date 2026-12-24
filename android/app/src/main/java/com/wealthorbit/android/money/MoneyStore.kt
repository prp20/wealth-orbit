package com.wealthorbit.android.money

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class CorruptMoneyLedgerException(message: String) : IllegalStateException(message)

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

class MoneyStore internal constructor(private val file: File) {
    constructor(context: Context) : this(File(context.applicationContext.filesDir, "money-ledger.json"))

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()

    fun load(): MoneySnapshot = synchronized(lock) { loadUnlocked() }

    fun save(snapshot: MoneySnapshot) = synchronized(lock) { saveUnlocked(snapshot) }

    fun importAxio(text: String): Pair<MoneySnapshot, Int> = synchronized(lock) {
        val current = loadUnlocked()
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
        saveUnlocked(next)
        next to added
    }

    fun upsert(txn: MoneyTxn): MoneySnapshot = synchronized(lock) {
        val current = loadUnlocked()
        val nextAccounts = current.accounts.toMutableList()
        if (txn.account.isNotBlank() && nextAccounts.none { it.hint == txn.account || it.name == txn.account }) {
            nextAccounts += MoneyAccount(UUID.randomUUID().toString(), "Account ${txn.account}", "bank", txn.account)
        }
        val rows = current.transactions.filterNot { it.id == txn.id || (txn.smsHash.isNotBlank() && it.smsHash == txn.smsHash) } + txn.toStored()
        val next = current.copy(accounts = nextAccounts, transactions = rows)
        saveUnlocked(next)
        next
    }

    fun ignore(hash: String): MoneySnapshot = synchronized(lock) {
        val current = loadUnlocked()
        val next = current.copy(
            ignoredHashes = (current.ignoredHashes + hash).distinct(),
            transactions = current.transactions.filterNot { it.smsHash == hash },
        )
        saveUnlocked(next)
        next
    }

    fun saveBudget(category: String, amount: String): MoneySnapshot = synchronized(lock) {
        val current = loadUnlocked()
        val next = current.copy(budgets = current.budgets.filterNot { it.category == category } + MoneyBudget(category, amount))
        saveUnlocked(next)
        next
    }

    fun renameAccount(id: String, name: String): MoneySnapshot = synchronized(lock) {
        val current = loadUnlocked()
        val next = current.copy(accounts = current.accounts.map { if (it.id == id) it.copy(name = name) else it })
        saveUnlocked(next)
        next
    }

    private fun loadUnlocked(): MoneySnapshot {
        if (!file.isFile) return seed()
        return try {
            json.decodeFromString<MoneySnapshot>(file.readText())
        } catch (error: Exception) {
            throw CorruptMoneyLedgerException("Money ledger is unreadable and was left unchanged")
        }
    }

    private fun saveUnlocked(snapshot: MoneySnapshot) {
        val payload = json.encodeToString(snapshot)
        val tmp = File(file.parentFile, "${file.name}.tmp")
        FileOutputStream(tmp).use { out ->
            out.write(payload.toByteArray(Charsets.UTF_8))
            out.fd.sync()
        }
        if (file.exists() && !file.delete()) {
            tmp.delete()
            throw IllegalStateException("Could not replace money ledger")
        }
        if (!tmp.renameTo(file)) {
            tmp.delete()
            throw IllegalStateException("Could not save money ledger")
        }
    }

    private fun seed() = MoneySnapshot(
        accounts = listOf(
            MoneyAccount("cash", "Cash", "cash"),
            MoneyAccount("upi", "UPI", "upi"),
        ),
    )
}

val DEFAULT_CATEGORIES = listOf("food", "transport", "bills", "shopping", "transfer", "income", "investment", "other")
