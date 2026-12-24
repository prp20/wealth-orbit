package com.wealthorbit.android.ui.spend

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.FileUpload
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
import com.wealthorbit.android.money.InvestmentConfirm
import com.wealthorbit.android.money.MoneyLedger
import com.wealthorbit.android.money.MoneySnapshot
import com.wealthorbit.android.money.MoneyStore
import com.wealthorbit.android.money.MoneyTxn
import com.wealthorbit.android.money.SmsInbox
import com.wealthorbit.android.money.SpendRecall
import com.wealthorbit.android.money.toTxn
import com.wealthorbit.android.ui.components.AllocationBar
import com.wealthorbit.android.ui.components.AllocationSlice
import com.wealthorbit.android.ui.components.ChipRow
import com.wealthorbit.android.ui.components.HeroCard
import com.wealthorbit.android.ui.components.OrbitCard
import com.wealthorbit.android.ui.components.QuoteCard
import com.wealthorbit.android.ui.components.ScreenHeader
import com.wealthorbit.android.ui.components.SearchPill
import com.wealthorbit.android.ui.components.SectionTitle
import com.wealthorbit.android.ui.formatStockPrice
import com.wealthorbit.android.vault.TradeDraft
import com.wealthorbit.android.vault.VaultConflictException
import com.wealthorbit.android.vault.VaultWriteStore
import com.wealthorbit.android.vault.VaultWriter
import java.io.File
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
    val loaded = remember { runCatching { store.load() } }
    var snapshot by remember { mutableStateOf(loaded.getOrElse { MoneySnapshot() }) }
    var tab by remember { mutableStateOf("Analysis") }
    var query by remember { mutableStateOf("") }
    var hidden by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf(loaded.exceptionOrNull()?.message) }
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

    fun reload() {
        runCatching { store.load() }.fold(
            onSuccess = { snapshot = it },
            onFailure = { message = it.message },
        )
    }

    fun recallPending() {
        val current = runCatching { store.load() }.getOrElse {
            message = it.message
            return
        }
        val recalled = SpendRecall.applyPending(current.transactions.map { it.toTxn() })
        recalled.filter { it.status == "PENDING" }.forEach { row ->
            val before = current.transactions.firstOrNull { it.id == row.id }?.toTxn()
            if (before != null && before != row) store.upsert(row)
        }
        reload()
    }

    fun importAxio(text: String) {
        val added = store.importAxio(text).second
        recallPending()
        message = "Imported Axio on this phone · $added spends"
    }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    uris.map { uri ->
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                    }
                }
            }
            result.fold(
                onSuccess = { texts ->
                    val added = texts.sumOf { text -> store.importAxio(text).second }
                    recallPending()
                    message = "Imported Axio on this phone · $added spends"
                },
                onFailure = { message = it.message ?: "Could not import that Axio file" },
            )
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.all { it }) {
            scope.launch {
                val added = withContext(Dispatchers.IO) { SmsInbox.ingest(store, SmsInbox.read(context)) }
                recallPending()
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
                recallPending()
                message = "Scanned SMS on this phone · $added new items for review"
            }
        }
    }

    LaunchedEffect(Unit) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) {
            withContext(Dispatchers.IO) { SmsInbox.ingest(store, SmsInbox.read(context)) }
        }
        val pendingImport = File(context.filesDir, "axio-import.csv")
        if (pendingImport.isFile) {
            val text = withContext(Dispatchers.IO) { pendingImport.readText() }
            runCatching { importAxio(text) }
            pendingImport.delete()
        } else {
            recallPending()
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            title = "Spend",
            subtitle = "Month-wise analysis",
            modifier = Modifier.padding(horizontal = 16.dp),
        ) {
            IconButton(onClick = { importer.launch(arrayOf("text/*", "text/csv", "application/csv", "*/*")) }) {
                Icon(Icons.Outlined.FileUpload, contentDescription = "Import Axio CSV")
            }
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
        Box(Modifier.padding(horizontal = 16.dp)) {
            ChipRow(listOf("Analysis", "Inbox", "Ledger", "Accounts", "Budgets", "Bills"), tab) { tab = it }
        }
        val listState = rememberLazyListState()
        LaunchedEffect(tab, selectedMonth) { listState.scrollToItem(0) }
        LazyColumn(state = listState, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if ((tab == "Analysis" || tab == "Ledger") && editing == null) {
                item {
                    HeroCard(
                        "This month",
                        if (hidden) "••••" else formatStockPrice(totals.spend.toBigDecimal()),
                        "Posted spends for ${monthLabel(selectedMonth)}.",
                        hidden = hidden,
                        onToggleHidden = { hidden = !hidden },
                        secondaryLabel = "Income",
                        secondaryAmount = if (hidden) "••••" else formatStockPrice(totals.income.toBigDecimal()),
                        compact = true,
                    )
                }
            }
            if (tab == "Inbox" || message != null) {
                item {
                    OrbitCard {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("SMS stays on this phone. Scan reads the inbox so transactional messages can be reviewed. OTPs and personal texts are skipped.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(end = 12.dp))
                            Button(onClick = { scan() }) { Text("Scan SMS") }
                        }
                        if (message != null) Text(message!!, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
            if (editing != null) {
                item { EditTxnCard(editing!!, onCancel = { editing = null; reload() }, onSave = { saved, invest ->
                    if (saved.isInvestment) {
                        if (saved.vaultTransactionId.isNotBlank()) {
                            message = "This investment is already in the vault"
                            editing = null
                            return@EditTxnCard
                        }
                        if (invest == null) {
                            store.upsert(saved.copy(status = "PENDING", needsDetails = true))
                            message = "Add instrument, quantity, and price before posting this investment"
                            editing = null
                            reload()
                            return@EditTxnCard
                        }
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                runCatching {
                                    val cfg = PoolerConfigStore(context).load()
                                    val written = VaultWriter().saveTrade(cfg, invest)
                                    VaultWriteStore(context).markStarted()
                                    store.upsert(
                                        saved.copy(
                                            status = "POSTED",
                                            pendingBody = "",
                                            vaultTransactionId = written.transactionId,
                                            needsDetails = false,
                                        ),
                                    )
                                    written
                                }
                            }
                            result.fold(
                                onSuccess = {
                                    message = "Investment posted to vault"
                                    editing = null
                                    recallPending()
                                },
                                onFailure = {
                                    store.upsert(saved.copy(status = "PENDING", needsDetails = true))
                                    message = if (it is VaultConflictException) "Vault changed elsewhere. Reload and retry." else (it.message ?: "Could not write vault")
                                    reload()
                                },
                            )
                        }
                    } else {
                        store.upsert(saved.copy(status = "POSTED", pendingBody = ""))
                        editing = null
                        recallPending()
                    }
                }) }
            }
            if (editing == null) when (tab) {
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
                            val totalSpend = totals.spend.toBigDecimalOrNull()?.takeIf { it.signum() > 0 }
                            val pct = if (totalSpend == null) null else amount.toBigDecimal().multiply(java.math.BigDecimal(100)).divide(totalSpend, 0, java.math.RoundingMode.HALF_UP)
                            QuoteCard(
                                category.replaceFirstChar { it.uppercase() },
                                if (pct == null) monthLabel(selectedMonth) else "$pct% of this month",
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
                        item {
                            val nextPendingMonth = rows.filter { it.status == "PENDING" && !it.date.startsWith(selectedMonth) }
                                .map { it.date.take(7) }
                                .filter { it.length == 7 }
                                .maxOrNull()
                            OrbitCard(
                                Modifier.clickable(enabled = nextPendingMonth != null) {
                                    if (nextPendingMonth != null) month = nextPendingMonth
                                },
                            ) {
                                Text(
                                    "$otherPending review items are in other months.",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    "Open the latest of those months.",
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }
                    }
                    if (pending.isEmpty()) item { Text("No SMS waiting for review in ${monthLabel(selectedMonth)}.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    itemsIndexed(pending, key = { _, it -> it.id }) { index, txn ->
                        QuoteCard(
                            txn.merchant.ifBlank { txn.note.ifBlank { "Needs details" } },
                            listOf(txn.category, txn.date, if (txn.needsDetails) "needs details" else txn.direction).joinToString(" · "),
                            if (hidden) "••••" else formatStockPrice(txn.amount.toBigDecimal()),
                            meta = if (txn.isInvestment) "Investment" else if (txn.isBill) "Bill" else "Review",
                            onClick = { editing = SpendRecall.apply(txn, rows) },
                            groupIndex = index,
                            groupCount = pending.size,
                        )
                    }
                }
                "Ledger" -> {
                    item { SearchPill(query, { query = it }, "Search merchant or category") }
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
                                val remaining = if (budget.isBlank()) null else MoneyLedger.budgetRemaining(budget, rows, selectedMonth, category)
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Column(Modifier.weight(1f)) {
                                        Text(category.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            when {
                                                remaining == null -> "No budget set"
                                                hidden -> "Remaining hidden"
                                                else -> "Left ₹$remaining"
                                            },
                                            color = if ((remaining?.toBigDecimalOrNull()?.signum() ?: 0) < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                    OutlinedTextField(
                                        draft,
                                        { draft = it },
                                        placeholder = { Text("Amount") },
                                        modifier = Modifier.width(112.dp),
                                        singleLine = true,
                                    )
                                    OutlinedButton(onClick = { store.saveBudget(category, draft); reload() }) { Text("Save") }
                                }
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
        Text(
            when {
                txn.source == "manual" && txn.amount.isBlank() -> "Add spend"
                txn.status == "PENDING" -> "Review SMS"
                else -> "Edit entry"
            },
            style = MaterialTheme.typography.titleMedium,
        )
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
                val invest = if (txn.isInvestment && InvestmentConfirm.complete(symbol, qty, price)) {
                    InvestmentConfirm.draft(symbol, qty, price, merchant, txn.date)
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
