package com.shiva.payloud

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PaymentRecord(
    val id: Long,
    val amount: Double,
    val formattedAmount: String,
    val sender: String,
    val appName: String,
    val timeText: String,
    val dateKey: String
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

    private val CREDIT_KEYWORDS = listOf(
        "paid you", "received", "credited", "sent you", "deposited", "प्राप्त हुए", "भेजे हैं"
    )

    private val IGNORE_KEYWORDS = listOf(
        "paid to", "debited", "sent to", "failed", "declined",
        "request", "requested", "otp", "due", "autopay", "mandate", "will be debited"
    )

    fun parse(packageName: String, title: String, text: String): PaymentRecord? {
        val appName = SUPPORTED_PACKAGES[packageName] ?: return null
        val fullContent = "$title $text".trim()
        val lower = fullContent.lowercase()

        if (IGNORE_KEYWORDS.any { lower.contains(it) }) return null
        if (CREDIT_KEYWORDS.none { lower.contains(it) }) return null

        // अमाउंट निकालें: ₹100, Rs. 500, INR 1,250.50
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

        val sender = extractSender(title, text)
        val now = Date()

        return PaymentRecord(
            id = System.currentTimeMillis(),
            amount = amountVal,
            formattedAmount = cleanAmount,
            sender = sender,
            appName = appName,
            timeText = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(now),
            dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(now)
        )
    }

    private fun extractSender(title: String, text: String): String {
        // 1. "Rahul Kumar paid you ₹100"
        val p1 = Regex("""^([A-Za-z\s.]{2,35}?)\s+(?:paid you|sent you)""", RegexOption.IGNORE_CASE)
        p1.find(title)?.let { return cleanName(it.groupValues[1]) }
        p1.find(text)?.let { return cleanName(it.groupValues[1]) }

        // 2. "Received ₹100 from Rahul Kumar"
        val p2 = Regex("""from\s+([A-Za-z\s.]{2,35}?)(?:\s+on|\s+via|\s+in|\.|$)""", RegexOption.IGNORE_CASE)
        p2.find(text)?.let { return cleanName(it.groupValues[1]) }
        p2.find(title)?.let { return cleanName(it.groupValues[1]) }

        // 3. Bank SMS: "by UPI/RAHUL KUMAR" या "Info: UPI/123456/Rahul"
        val p3 = Regex("""(?:UPI|IMPS|NEFT)[/\-]([A-Za-z\s]{2,30})""", RegexOption.IGNORE_CASE)
        p3.find(text)?.let { return cleanName(it.groupValues[1]) }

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
        val trimmed = list.take(50) // आखिरी 50 ट्रांजैक्शन सेव रखें

        val array = JSONArray()
        trimmed.forEach { item ->
            val obj = JSONObject().apply {
                put("id", item.id)
                put("amount", item.amount)
                put("formattedAmount", item.formattedAmount)
                put("sender", item.sender)
                put("appName", item.appName)
                put("timeText", item.timeText)
                put("dateKey", item.dateKey)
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
            result.add(
                PaymentRecord(
                    id = obj.getLong("id"),
                    amount = obj.getDouble("amount"),
                    formattedAmount = obj.getString("formattedAmount"),
                    sender = obj.optString("sender", ""),
                    appName = obj.getString("appName"),
                    timeText = obj.getString("timeText"),
                    dateKey = obj.getString("dateKey")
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
