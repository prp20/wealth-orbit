package com.wealthorbit.android.ui.spend

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.wealthorbit.android.db.PoolerConfigStore
import com.wealthorbit.android.money.DEFAULT_CATEGORIES
import com.wealthorbit.android.money.MoneyLedger
import com.wealthorbit.android.money.MoneyStore
import com.wealthorbit.android.money.MoneyTxn
import com.wealthorbit.android.money.SmsInbox
import com.wealthorbit.android.money.toTxn
import com.wealthorbit.android.ui.components.AllocationBar
import com.wealthorbit.android.ui.components.AllocationSlice
import com.wealthorbit.android.ui.components.ChipRow
import com.wealthorbit.android.ui.components.HeroCard
import com.wealthorbit.android.ui.components.OrbitCard
import com.wealthorbit.android.ui.components.QuoteCard
import com.wealthorbit.android.ui.components.ScreenHeader
import com.wealthorbit.android.ui.components.SectionTitle
import com.wealthorbit.android.ui.formatStockPrice
import com.wealthorbit.android.vault.TradeDraft
import com.wealthorbit.android.vault.VaultConflictException
import com.wealthorbit.android.vault.VaultWriteStore
import com.wealthorbit.android.vault.VaultWriter
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val CategoryColors = listOf(
    Color(0xFF5B8DEF),
    Color(0xFF3DDC97),
    Color(0xFFFFB020),
    Color(0xFFFF6B6B),
    Color(0xFFB388FF),
    Color(0xFF4DD0E1),
    Color(0xFFFF8A65),
    Color(0xFF90A4AE),
)

@Composable
fun SpendTrackerScreen() {
    val context = LocalContext.current
    val store = remember { MoneyStore(context) }
    val scope = rememberCoroutineScope()
    var snapshot by remember { mutableStateOf(store.load()) }
    var tab by remember { mutableStateOf("Analysis") }
    var query by remember { mutableStateOf("") }
    var hidden by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<MoneyTxn?>(null) }
    val currentMonth = LocalDate.now().toString().take(7)
    var month by remember { mutableStateOf(currentMonth) }
    val rows = snapshot.transactions.map { it.toTxn() }
    val months = MoneyLedger.months(rows, currentMonth)
    val selectedMonth = if (month in months) month else currentMonth
    val monthRows = MoneyLedger.inMonth(rows, selectedMonth)
    val totals = MoneyLedger.monthTotals(rows, selectedMonth)
    val categories = MoneyLedger.categorySpend(rows, selectedMonth)
    val pending = monthRows.filter { it.status == "PENDING" }
    val otherPending = rows.count { it.status == "PENDING" && !it.date.startsWith(selectedMonth) }
    val posted = monthRows.filter { it.status == "POSTED" }
        .filter { query.isBlank() || listOf(it.merchant, it.note, it.category, it.account).any { field -> field.contains(query, true) } }
        .sortedByDescending { it.date }
    val monthIndex = months.indexOf(selectedMonth).coerceAtLeast(0)

    fun reload() { snapshot = store.load() }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.any { it }) {
            scope.launch {
                val added = withContext(Dispatchers.IO) { SmsInbox.ingest(store, SmsInbox.read(context)) }
                reload()
                message = "Scanned SMS on this phone · $added new items for review"
            }
        } else {
            message = "SMS permission is needed to read transactional messages on this phone"
        }
    }

    fun scan() {
        val read = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
        if (!read) {
            permission.launch(arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS))
        } else {
            scope.launch {
                val added = withContext(Dispatchers.IO) { SmsInbox.ingest(store, SmsInbox.read(context)) }
                reload()
                message = "Scanned SMS on this phone · $added new items for review"
            }
        }
    }

    LaunchedEffect(Unit) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) {
            withContext(Dispatchers.IO) { SmsInbox.ingest(store, SmsInbox.read(context)) }
            reload()
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            title = "Spend analysis",
            subtitle = "Month-wise · older months stay saved",
            modifier = Modifier.padding(horizontal = 16.dp),
        ) {
            IconButton(onClick = { hidden = !hidden }) {
                Icon(if (hidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, contentDescription = if (hidden) "Show amounts" else "Hide amounts")
            }
            IconButton(onClick = {
                context.startActivity(
                    Intent.createChooser(
                        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, buildCsv(posted.filter { it.status == "POSTED" })),
                        "Export spends",
                    ),
                )
            }) { Icon(Icons.Outlined.Share, contentDescription = "Export CSV") }
            IconButton(onClick = { editing = blankManual() }) { Icon(Icons.Outlined.Add, contentDescription = "Add spend") }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(
                onClick = { if (monthIndex < months.lastIndex) month = months[monthIndex + 1] },
                enabled = monthIndex < months.lastIndex,
            ) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "Previous month")
            }
            Text(monthLabel(selectedMonth), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            IconButton(
                onClick = { if (monthIndex > 0) month = months[monthIndex - 1] },
                enabled = monthIndex > 0,
            ) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Next month")
            }
        }
        LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                HeroCard(
                    monthLabel(selectedMonth),
                    if (hidden) "••••" else formatStockPrice(totals.spend.toBigDecimal()),
                    "Spend for this month only. Confirm SMS before they post.",
                    hidden = hidden,
                    onToggleHidden = { hidden = !hidden },
                    secondaryLabel = "Income",
                    secondaryAmount = if (hidden) "••••" else formatStockPrice(totals.income.toBigDecimal()),
                )
            }
            item {
                OrbitCard {
                    Text("Transactional SMS only. OTPs and personal messages are ignored. Nothing posts until you confirm.", style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = { scan() }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Scan SMS") }
                    if (message != null) Text(message!!, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                }
            }
            item { ChipRow(listOf("Analysis", "Inbox", "Ledger", "Accounts", "Budgets", "Bills"), tab) { tab = it } }
            if (editing != null) {
                item { EditTxnCard(editing!!, onCancel = { editing = null; reload() }, onSave = { saved, invest ->
                    store.upsert(saved.copy(status = "POSTED", pendingBody = ""))
                    if (invest != null) {
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                runCatching {
                                    val cfg = PoolerConfigStore(context).load()
                                    val id = VaultWriter().saveTrade(cfg, invest)
                                    VaultWriteStore(context).markStarted()
                                    id
                                }
                            }
                            result.fold(
                                onSuccess = { message = "Investment posted to vault" },
                                onFailure = {
                                    message = if (it is VaultConflictException) "Vault changed elsewhere. Reload and retry." else (it.message ?: "Could not write vault")
                                },
                            )
                        }
                    }
                    editing = null
                    reload()
                }) }
            }
            when (tab) {
                "Analysis" -> {
                    item { SectionTitle("Category spend") }
                    if (pending.isNotEmpty()) {
                        item { Text("${pending.size} SMS in ${monthLabel(selectedMonth)} are waiting for review before they count in this analysis.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    if (categories.isEmpty()) {
                        item { Text("No posted spends in ${monthLabel(selectedMonth)}.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    } else {
                        item {
                            OrbitCard {
                                AllocationBar(
                                    categories.mapIndexed { index, (category, amount) ->
                                        AllocationSlice(
                                            category.replaceFirstChar { it.uppercase() },
                                            amount.toBigDecimal(),
                                            CategoryColors[index % CategoryColors.size],
                                        )
                                    },
                                )
                            }
                        }
                        itemsIndexed(categories, key = { _, it -> it.first }) { index, (category, amount) ->
                            QuoteCard(
                                category.replaceFirstChar { it.uppercase() },
                                monthLabel(selectedMonth),
                                if (hidden) "••••" else formatStockPrice(amount.toBigDecimal()),
                                groupIndex = index,
                                groupCount = categories.size,
                            )
                        }
                    }
                }
                "Inbox" -> {
                    item { SectionTitle("Review inbox") }
                    if (otherPending > 0) {
                        item { Text("$otherPending review items are in other months.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    if (pending.isEmpty()) item { Text("No SMS waiting for review in ${monthLabel(selectedMonth)}.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    itemsIndexed(pending, key = { _, it -> it.id }) { index, txn ->
                        QuoteCard(
                            txn.merchant.ifBlank { txn.note.ifBlank { "Needs details" } },
                            listOf(txn.category, txn.date, if (txn.needsDetails) "needs details" else txn.direction).joinToString(" · "),
                            if (hidden) "••••" else formatStockPrice(txn.amount.toBigDecimal()),
                            meta = if (txn.isInvestment) "Investment" else if (txn.isBill) "Bill" else "Review",
                            onClick = { editing = txn },
                            groupIndex = index,
                            groupCount = pending.size,
                        )
                    }
                }
                "Ledger" -> {
                    item { OutlinedTextField(query, { query = it }, label = { Text("Search") }, modifier = Modifier.fillMaxWidth()) }
                    item { SectionTitle("Posted in ${monthLabel(selectedMonth)}") }
                    if (posted.isEmpty()) item { Text("No posted entries in ${monthLabel(selectedMonth)}.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    itemsIndexed(posted, key = { _, it -> it.id }) { index, txn ->
                        QuoteCard(
                            txn.merchant.ifBlank { txn.category },
                            "${txn.category} · ${txn.date} · ${txn.account.ifBlank { txn.source }}",
                            if (hidden) "••••" else formatStockPrice(txn.amount.toBigDecimal()),
                            meta = txn.direction,
                            onClick = { editing = txn },
                            groupIndex = index,
                            groupCount = posted.size.coerceAtLeast(1),
                        )
                    }
                }
                "Accounts" -> {
                    item { SectionTitle("Accounts") }
                    itemsIndexed(snapshot.accounts, key = { _, it -> it.id }) { index, account ->
                        QuoteCard(account.name, account.kind, account.hint.ifBlank { "—" }, groupIndex = index, groupCount = snapshot.accounts.size.coerceAtLeast(1))
                    }
                }
                "Budgets" -> {
                    item { SectionTitle("Budgets for ${monthLabel(selectedMonth)}") }
                    DEFAULT_CATEGORIES.filter { it != "income" && it != "transfer" }.forEach { category ->
                        item {
                            val budget = snapshot.budgets.firstOrNull { it.category == category }?.amount.orEmpty()
                            var draft by remember(category, budget) { mutableStateOf(budget) }
                            OrbitCard {
                                Text(category.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleSmall)
                                OutlinedTextField(draft, { draft = it }, label = { Text("Monthly budget") }, modifier = Modifier.fillMaxWidth())
                                val remaining = if (budget.isBlank()) null else MoneyLedger.budgetRemaining(budget, rows, selectedMonth, category)
                                if (remaining != null) {
                                    Text(
                                        if (hidden) "Remaining hidden" else "Remaining ₹$remaining",
                                        color = if ((remaining.toBigDecimalOrNull()?.signum() ?: 0) < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                OutlinedButton(onClick = { store.saveBudget(category, draft); reload() }) { Text("Save budget") }
                            }
                        }
                    }
                }
                else -> {
                    val bills = monthRows.filter { it.isBill && it.status != "IGNORED" }.sortedBy { it.dueDate.ifBlank { it.date } }
                    item { SectionTitle("Bills in ${monthLabel(selectedMonth)}") }
                    if (bills.isEmpty()) item { Text("No bill SMS detected for ${monthLabel(selectedMonth)}.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    itemsIndexed(bills, key = { _, it -> it.id }) { index, bill ->
                        QuoteCard(
                            bill.merchant.ifBlank { "Bill" },
                            "Due ${bill.dueDate.ifBlank { bill.date }}",
                            if (hidden) "••••" else formatStockPrice(bill.amount.toBigDecimal()),
                            meta = bill.status,
                            groupIndex = index,
                            groupCount = bills.size,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditTxnCard(
    txn: MoneyTxn,
    onCancel: () -> Unit,
    onSave: (MoneyTxn, TradeDraft?) -> Unit,
) {
    var amount by remember { mutableStateOf(txn.amount) }
    var merchant by remember { mutableStateOf(txn.merchant) }
    var category by remember { mutableStateOf(txn.category) }
    var qty by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var symbol by remember { mutableStateOf("") }
    OrbitCard {
        Text(if (txn.status == "PENDING") "Review SMS" else "Edit entry", style = MaterialTheme.typography.titleMedium)
        if (txn.pendingBody.isNotBlank()) Text(txn.pendingBody, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(amount, { amount = it }, label = { Text("Amount") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(merchant, { merchant = it }, label = { Text("Merchant") }, modifier = Modifier.fillMaxWidth())
        ChipRow(DEFAULT_CATEGORIES, category) { category = it }
        if (txn.isInvestment) {
            OutlinedTextField(symbol, { symbol = it }, label = { Text("Stock symbol or fund code") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(qty, { qty = it }, label = { Text("Quantity") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(price, { price = it }, label = { Text("Price / NAV") }, modifier = Modifier.fillMaxWidth())
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            Button(onClick = {
                val invest = if (txn.isInvestment && symbol.isNotBlank() && qty.isNotBlank() && price.isNotBlank()) {
                    TradeDraft(
                        assetType = if (symbol.all { it.isDigit() }) "MUTUAL_FUND" else "STOCK",
                        externalId = symbol.trim(),
                        assetName = merchant.ifBlank { symbol.trim() },
                        type = "BUY",
                        quantity = qty.trim(),
                        price = price.trim(),
                        date = txn.date,
                    )
                } else null
                onSave(txn.copy(amount = amount, merchant = merchant, category = category, transfer = category == "transfer", needsDetails = false), invest)
            }) { Text("Confirm") }
            OutlinedButton(onClick = onCancel) { Text("Cancel") }
        }
        if (txn.smsHash.isNotBlank() && txn.status == "PENDING") {
            val context = LocalContext.current
            OutlinedButton(onClick = {
                MoneyStore(context).ignore(txn.smsHash)
                onCancel()
            }, modifier = Modifier.padding(top = 6.dp)) { Text("Ignore") }
        }
    }
}

private fun blankManual() = MoneyTxn(
    id = UUID.randomUUID().toString(),
    date = LocalDate.now().toString(),
    amount = "",
    direction = "DEBIT",
    category = "other",
    source = "manual",
    status = "PENDING",
)

private fun monthLabel(month: String): String {
    val parsed = runCatching { YearMonth.parse(month) }.getOrNull() ?: return month
    return parsed.month.getDisplayName(TextStyle.FULL, Locale.US) + " " + parsed.year
}

private fun buildCsv(rows: List<MoneyTxn>): String = buildString {
    appendLine("date,amount,direction,category,merchant,account,source")
    rows.forEach { appendLine(listOf(it.date, it.amount, it.direction, it.category, it.merchant, it.account, it.source).joinToString(",") { cell -> "\"${cell.replace("\"", "'")}\"" }) }
}
