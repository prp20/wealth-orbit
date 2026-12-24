package com.wealthorbit.android.money

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

data class InboxSms(val sender: String, val body: String, val timestamp: Long)

object SmsInbox {
    fun read(context: Context, limit: Int = 2500): List<InboxSms> {
        val rows = mutableListOf<InboxSms>()
        val cursor = context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
            null,
            null,
            "${Telephony.Sms.DATE} DESC",
        ) ?: return emptyList()
        cursor.use {
            val address = it.getColumnIndex(Telephony.Sms.ADDRESS)
            val body = it.getColumnIndex(Telephony.Sms.BODY)
            val date = it.getColumnIndex(Telephony.Sms.DATE)
            while (it.moveToNext() && rows.size < limit) {
                rows += InboxSms(
                    sender = it.getString(address).orEmpty(),
                    body = it.getString(body).orEmpty(),
                    timestamp = it.getLong(date),
                )
            }
        }
        return rows
    }

    fun ingest(store: MoneyStore, messages: List<InboxSms>): Int {
        val snapshot = store.load()
        val known = snapshot.transactions.map { it.smsHash }.filter { it.isNotBlank() }.toSet() + snapshot.ignoredHashes
        val history = snapshot.transactions.map { it.toTxn() }
        var added = 0
        messages.forEach { sms ->
            val hash = SmsParser.hash(sms.sender, sms.timestamp, sms.body)
            if (hash in known) return@forEach
            val parsed = SmsParser.parse(sms.sender, sms.body) ?: return@forEach
            val date = parsed.date.ifBlank {
                Instant.ofEpochMilli(sms.timestamp).atZone(ZoneId.systemDefault()).toLocalDate().toString()
            }
            store.upsert(
                SpendRecall.apply(
                    MoneyTxn(
                        id = UUID.randomUUID().toString(),
                        date = date,
                        amount = parsed.amount,
                        direction = parsed.direction,
                        category = parsed.category,
                        source = "sms",
                        status = "PENDING",
                        transfer = parsed.category == "transfer",
                        account = parsed.accountHint,
                        merchant = parsed.merchant,
                        note = sms.sender,
                        smsHash = hash,
                        pendingBody = sms.body,
                        needsDetails = parsed.needsDetails,
                        isBill = parsed.isBill,
                        isInvestment = parsed.isInvestment,
                        dueDate = parsed.dueDate,
                    ),
                    history,
                ),
            )
            added += 1
        }
        return added
    }
}

class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent).orEmpty()
        if (messages.isEmpty()) return
        val sender = messages.first().originatingAddress.orEmpty()
        val body = messages.joinToString("") { it.messageBody.orEmpty() }
        val timestamp = messages.first().timestampMillis
        val pending = goAsync()
        Thread {
            try {
                SmsInbox.ingest(MoneyStore(context.applicationContext), listOf(InboxSms(sender, body, timestamp)))
            } finally {
                pending.finish()
            }
        }.start()
    }
}
