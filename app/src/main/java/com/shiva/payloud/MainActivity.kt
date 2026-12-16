package com.shiva.payloud

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.text.TextUtils
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = Color.Black,
                    surface = Color(0xFF111318)
                )
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = Color.Black) {
                    PayLoudScreen()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PayLoudScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasNotifPermission by remember { mutableStateOf(isNotificationListenerEnabled(context)) }
    var isBatteryUnrestricted by remember { mutableStateOf(isIgnoringBattery(context)) }
    var isMasterActive by remember { mutableStateOf(PaymentStore.isServiceActive(context)) }
    var isAutoBoost by remember { mutableStateOf(PaymentStore.isAutoBoostEnabled(context)) }
    var records by remember { mutableStateOf(PaymentStore.getRecords(context)) }

    // false = Daily view, true = Monthly view
    var isMonthMode by remember { mutableStateOf(false) }

    val todayStr = remember { SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date()) }
    var selectedDateKey by remember { mutableStateOf(todayStr) }
    var selectedMonthKey by remember { mutableStateOf(todayStr.take(7)) }
    var showDatePicker by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotifPermission = isNotificationListenerEnabled(context)
                isBatteryUnrestricted = isIgnoringBattery(context)
                records = PaymentStore.getRecords(context)
                if (hasNotifPermission) {
                    NotificationListenerService.requestRebind(
                        ComponentName(context, PayLoudService::class.java)
                    )
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
                records = PaymentStore.getRecords(context)
            }
        }
        val filter = IntentFilter(PayLoudService.ACTION_HISTORY_UPDATED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
        onDispose { context.unregisterReceiver(receiver) }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = dateKeyToMillis(selectedDateKey)
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        val picked = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(millis))
                        selectedDateKey = picked
                        selectedMonthKey = picked.take(7)
                        isMonthMode = false
                    }
                    showDatePicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    val filteredRecords = remember(records, isMonthMode, selectedDateKey, selectedMonthKey) {
        if (isMonthMode) {
            records.filter { it.monthKey == selectedMonthKey }
        } else {
            records.filter { it.dateKey == selectedDateKey }
        }
    }

    val totalAmount = filteredRecords.sumOf { it.amount }

    Scaffold(
        containerColor = Color.Black,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Black),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Campaign,
                            contentDescription = null,
                            tint = Color(0xFF4ADE80),
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("PayLoud", fontWeight = FontWeight.Bold, fontSize = 19.sp, color = Color.White)
                    }
                },
                actions = {
                    // Calendar Button
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF161922),
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .clickable { showDatePicker = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.CalendarMonth,
                                contentDescription = "Calendar",
                                tint = Color(0xFF4ADE80),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isMonthMode) formatReadableMonth(selectedMonthKey) else formatReadableDate(selectedDateKey, todayStr),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }
                    }

                    if (records.isNotEmpty()) {
                        IconButton(onClick = {
                            PaymentStore.clearHistory(context)
                            records = emptyList()
                        }) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Clear", tint = Color(0xFF64748B))
                        }
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            // 1. Clean Daily / Monthly Switch + Date Navigator
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Prev / Next Date or Month
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .background(Color(0xFF111318), RoundedCornerShape(10.dp))
                            .padding(horizontal = 4.dp)
                    ) {
                        IconButton(
                            onClick = {
                                if (isMonthMode) selectedMonthKey = shiftMonth(selectedMonthKey, -1)
                                else {
                                    selectedDateKey = shiftDate(selectedDateKey, -1)
                                    selectedMonthKey = selectedDateKey.take(7)
                                }
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.Default.ChevronLeft, contentDescription = "Prev", tint = Color.White)
                        }
                        Text(
                            text = if (isMonthMode) formatReadableMonth(selectedMonthKey) else formatFullDate(selectedDateKey, todayStr),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFFE2E8F0),
                            modifier = Modifier.clickable { showDatePicker = true }
                        )
                        IconButton(
                            onClick = {
                                if (isMonthMode) selectedMonthKey = shiftMonth(selectedMonthKey, 1)
                                else {
                                    selectedDateKey = shiftDate(selectedDateKey, 1)
                                    selectedMonthKey = selectedDateKey.take(7)
                                }
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.Default.ChevronRight, contentDescription = "Next", tint = Color.White)
                        }
                    }

                    // Daily / Monthly Pill Toggle
                    Row(
                        modifier = Modifier
                            .background(Color(0xFF111318), RoundedCornerShape(10.dp))
                            .padding(3.dp)
                    ) {
                        ModePill(text = "Day", selected = !isMonthMode) { isMonthMode = false }
                        ModePill(text = "Month", selected = isMonthMode) { isMonthMode = true }
                    }
                }
            }

            // 2. Clean Total Card (No Lena-Dena split)
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF111318))
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = if (isMonthMode) "Month Total (${formatReadableMonth(selectedMonthKey)})"
                                    else "Total Received (${formatReadableDate(selectedDateKey, todayStr)})",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 13.sp
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "₹${formatMoney(totalAmount)}",
                                    fontSize = 36.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color(0xFF4ADE80)
                                )
                            }

                            Switch(
                                checked = isMasterActive,
                                onCheckedChange = {
                                    isMasterActive = it
                                    PaymentStore.setServiceActive(context, it)
                                }
                            )
                        }

                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider(color = Color(0xFF1E222D))
                        Spacer(Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (hasNotifPermission && isMasterActive) "● SoundBox Active" else "● SoundBox Off",
                                color = if (hasNotifPermission && isMasterActive) Color(0xFF4ADE80) else Color(0xFFF87171),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = isAutoBoost,
                                    onClick = {
                                        isAutoBoost = !isAutoBoost
                                        PaymentStore.setAutoBoostEnabled(context, isAutoBoost)
                                    },
                                    label = { Text("Full Vol", fontSize = 12.sp) }
                                )

                                FilledTonalButton(
                                    onClick = {
                                        if (!hasNotifPermission) {
                                            Toast.makeText(context, "Pehle Notification Access on karein", Toast.LENGTH_SHORT).show()
                                        } else {
                                            context.sendBroadcast(Intent(PayLoudService.ACTION_TEST_ALERT).setPackage(context.packageName))
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                                ) {
                                    Icon(Icons.Default.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Test", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }

            // 3. Permission Alert (Only if missing)
            if (!hasNotifPermission || !isBatteryUnrestricted) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF261219))
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text("Setup Required", fontWeight = FontWeight.Bold, color = Color(0xFFFDA4AF), fontSize = 14.sp)
                            Spacer(Modifier.height(8.dp))
                            if (!hasNotifPermission) {
                                Button(
                                    onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Enable Notification Access")
                                }
                                Spacer(Modifier.height(6.dp))
                            }
                            if (!isBatteryUnrestricted) {
                                OutlinedButton(
                                    onClick = {
                                        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                            data = Uri.parse("package:${context.packageName}")
                                        }
                                        context.startActivity(intent)
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Allow Background Battery")
                                }
                            }
                        }
                    }
                }
            }

            // 4. Single Unified Transactions Section
            item {
                Text(
                    text = "Transactions (${filteredRecords.size})",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = Color(0xFFCBD5E1),
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            if (filteredRecords.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF111318), RoundedCornerShape(14.dp))
                            .padding(28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Koi transaction nahi mila", color = Color(0xFF64748B), fontSize = 13.sp)
                    }
                }
            } else {
                items(filteredRecords) { item ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF111318))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (item.sender.isNotEmpty()) item.sender else "UPI Payment",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                    color = Color.White
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = if (isMonthMode) "${item.appName} • ${formatReadableDate(item.dateKey, todayStr)}, ${item.timeText}"
                                    else "${item.appName} • ${item.timeText}",
                                    color = Color(0xFF64748B),
                                    fontSize = 12.sp
                                )
                            }
                            Text(
                                text = "+₹${item.formattedAmount}",
                                color = Color(0xFF4ADE80),
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ModePill(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .background(
                color = if (selected) Color(0xFF222733) else Color.Transparent,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) Color(0xFF4ADE80) else Color(0xFF94A3B8)
        )
    }
}

fun formatMoney(amount: Double): String {
    return if (amount % 1.0 == 0.0) {
        amount.toInt().toString()
    } else {
        String.format(Locale.US, "%.2f", amount)
    }
}

fun formatReadableDate(dateKey: String, todayKey: String): String {
    if (dateKey == todayKey) return "Aaj"
    return try {
        val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).parse(dateKey)
        SimpleDateFormat("dd MMM", Locale.getDefault()).format(parsed!!)
    } catch (e: Exception) {
        dateKey
    }
}

fun formatFullDate(dateKey: String, todayKey: String): String {
    val label = try {
        val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).parse(dateKey)
        SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(parsed!!)
    } catch (e: Exception) {
        dateKey
    }
    return if (dateKey == todayKey) "Aaj, $label" else label
}

fun formatReadableMonth(monthKey: String): String {
    return try {
        val parsed = SimpleDateFormat("yyyy-MM", Locale.getDefault()).parse(monthKey)
        SimpleDateFormat("MMM yyyy", Locale.getDefault()).format(parsed!!)
    } catch (e: Exception) {
        monthKey
    }
}

fun shiftDate(dateKey: String, days: Int): String {
    return try {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        val cal = Calendar.getInstance()
        cal.time = sdf.parse(dateKey)!!
        cal.add(Calendar.DAY_OF_YEAR, days)
        sdf.format(cal.time)
    } catch (e: Exception) {
        dateKey
    }
}

fun shiftMonth(monthKey: String, months: Int): String {
    return try {
        val sdf = SimpleDateFormat("yyyy-MM", Locale.getDefault())
        val cal = Calendar.getInstance()
        cal.time = sdf.parse(monthKey)!!
        cal.add(Calendar.MONTH, months)
        sdf.format(cal.time)
    } catch (e: Exception) {
        monthKey
    }
}

fun dateKeyToMillis(dateKey: String): Long {
    return try {
        SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).parse(dateKey)?.time ?: System.currentTimeMillis()
    } catch (e: Exception) {
        System.currentTimeMillis()
    }
}

fun isNotificationListenerEnabled(context: Context): Boolean {
    val cn = ComponentName(context, PayLoudService::class.java)
    val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
    return !TextUtils.isEmpty(flat) && flat.contains(cn.flattenToString())
}

fun isIgnoringBattery(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}
