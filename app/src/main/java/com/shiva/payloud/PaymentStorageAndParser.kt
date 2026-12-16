package com.shiva.payloud

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PaymentRecord(
    val id: Long,
    val type: String, // "CREDIT" (Aaya) ya "DEBIT" (Gaya)
    val amount: Double,
    val formattedAmount: String,
    val partyName: String,
    val appName: String,
    val timeText: String,
    val dateKey: String,   // yyyy-MM-dd
    val monthKey: String   // yyyy-MM
)

object PaymentParser {

    val SUPPORTED_PACKAGES = mapOf(
        "com.google.android.apps.nbu.paisa.user" to "Google Pay",
        "net.one97.paytm" to "Paytm",
        "com.phonepe.app" to "PhonePe",
        "indwin.c3.shareapp" to "Slice",
        "in.org.npci.upiapp" to "BHIM",
        "com.bharatpe.app" to "BharatPe",
        "com.naviapp" to "Navi",
        "money.super.payments" to "Super Money",
        "com.google.android.apps.messaging" to "Bank SMS",
        "com.samsung.android.messaging" to "Bank SMS"
    )

    private val HARD_IGNORE_KEYWORDS = listOf(
        "failed", "declined", "request", "requested", "otp",
        "due", "autopay", "mandate", "will be debited", "insufficient", "unsuccessful"
    )

    private val CREDIT_KEYWORDS = listOf(
        "paid you", "received", "credited", "sent you", "deposited", "refund", "प्राप्त हुए", "भेजे हैं"
    )

    private val DEBIT_KEYWORDS = listOf(
        "paid to", "debited", "sent to", "spent", "withdrawn", "transferred to",
        "paid ₹", "paid rs", "paid inr", "कट गए", "भेजे गए"
    )

    fun parse(packageName: String, title: String, text: String): PaymentRecord? {
        val appName = SUPPORTED_PACKAGES[packageName] ?: return null
        val fullContent = "$title $text".trim()
        val lower = fullContent.lowercase()

        if (HARD_IGNORE_KEYWORDS.any { lower.contains(it) }) return null

        val type = when {
            CREDIT_KEYWORDS.any { lower.contains(it) } -> "CREDIT"
            DEBIT_KEYWORDS.any { lower.contains(it) } -> "DEBIT"
            else -> return null
        }

        val amountRegex = Regex("""(?:₹|rs\.?|inr)\s*([0-9,]+(?:\.[0-9]{1,2})?)""", RegexOption.IGNORE_CASE)
        val match = amountRegex.find(fullContent) ?: return null
        val rawStr = match.groupValues[1].replace(",", "")
        val amountVal = rawStr.toDoubleOrNull() ?: return null
        if (amountVal <= 0.0) return null

        val cleanAmount = if (amountVal % 1.0 == 0.0) {
            amountVal.toInt().toString()
        } else {
            String.format(Locale.US, "%.2f", amountVal)
        }

        val party = if (type == "CREDIT") {
            extractSender(title, text)
        } else {
            extractReceiver(title, text)
        }

        val now = Date()
        return PaymentRecord(
            id = System.currentTimeMillis(),
            type = type,
            amount = amountVal,
            formattedAmount = cleanAmount,
            partyName = party,
            appName = appName,
            timeText = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(now),
            dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(now),
            monthKey = SimpleDateFormat("yyyy-MM", Locale.getDefault()).format(now)
        )
    }

    private fun extractSender(title: String, text: String): String {
        val p1 = Regex("""^([A-Za-z\s.]{2,35}?)\s+(?:paid you|sent you)""", RegexOption.IGNORE_CASE)
        p1.find(title)?.let { return cleanName(it.groupValues[1]) }
        p1.find(text)?.let { return cleanName(it.groupValues[1]) }

        val p2 = Regex("""from\s+([A-Za-z\s.]{2,35}?)(?:\s+on|\s+via|\s+in|\.|$)""", RegexOption.IGNORE_CASE)
        p2.find(text)?.let { return cleanName(it.groupValues[1]) }
        p2.find(title)?.let { return cleanName(it.groupValues[1]) }

        val p3 = Regex("""(?:UPI|IMPS|NEFT)[/\-]([A-Za-z\s]{2,30})""", RegexOption.IGNORE_CASE)
        p3.find(text)?.let { return cleanName(it.groupValues[1]) }

        return ""
    }

    private fun extractReceiver(title: String, text: String): String {
        val p1 = Regex("""(?:paid|sent|transferred)\s+(?:₹|rs\.?|inr)?\s*[0-9,.]+\s+to\s+([A-Za-z\s.&]{2,35}?)(?:\s+on|\s+via|\s+using|\.|$)""", RegexOption.IGNORE_CASE)
        p1.find(title)?.let { return cleanName(it.groupValues[1]) }
        p1.find(text)?.let { return cleanName(it.groupValues[1]) }

        val p2 = Regex("""to\s+([A-Za-z\s.&]{2,35}?)(?:\s+on|\s+via|\s+ref|\.|$)""", RegexOption.IGNORE_CASE)
        p2.find(title)?.let { return cleanName(it.groupValues[1]) }
        p2.find(text)?.let { return cleanName(it.groupValues[1]) }

        return ""
    }

    private fun cleanName(raw: String): String {
        return raw.trim().split(" ").joinToString(" ") { word ->
            word.lowercase().replaceFirstChar { it.uppercase() }
        }
    }
}

object PaymentStore {
    private const val PREFS_NAME = "payloud_prefs"
    private const val KEY_HISTORY = "history_json"
    private const val KEY_AUTO_BOOST = "auto_boost"
    private const val KEY_ENABLED = "is_enabled"

    fun isServiceActive(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, true)
    }

    fun setServiceActive(context: Context, active: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, active).apply()
    }

    fun isAutoBoostEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_AUTO_BOOST, true)
    }

    fun setAutoBoostEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_AUTO_BOOST, enabled).apply()
    }

    fun addRecord(context: Context, record: PaymentRecord) {
        val list = getRecords(context).toMutableList()
        list.add(0, record)
        val trimmed = list.take(2000) // Poore mahine aur kai mahino ka record safe rahega

        val array = JSONArray()
        trimmed.forEach { item ->
            val obj = JSONObject().apply {
                put("id", item.id)
                put("type", item.type)
                put("amount", item.amount)
                put("formattedAmount", item.formattedAmount)
                put("partyName", item.partyName)
                put("appName", item.appName)
                put("timeText", item.timeText)
                put("dateKey", item.dateKey)
                put("monthKey", item.monthKey)
            }
            array.put(obj)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_HISTORY, array.toString()).apply()
    }

    fun getRecords(context: Context): List<PaymentRecord> {
        val jsonStr = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_HISTORY, "[]") ?: "[]"
        val array = JSONArray(jsonStr)
        val result = mutableListOf<PaymentRecord>()
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            val dKey = obj.getString("dateKey")
            result.add(
                PaymentRecord(
                    id = obj.getLong("id"),
                    type = obj.optString("type", "CREDIT"),
                    amount = obj.getDouble("amount"),
                    formattedAmount = obj.getString("formattedAmount"),
                    partyName = obj.optString("partyName", obj.optString("sender", "")),
                    appName = obj.getString("appName"),
                    timeText = obj.getString("timeText"),
                    dateKey = dKey,
                    monthKey = obj.optString("monthKey", dKey.take(7))
                )
            )
        }
        return result
    }

    fun clearHistory(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_HISTORY, "[]").apply()
    }
}
