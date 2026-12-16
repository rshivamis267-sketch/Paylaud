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
import androidx.compose.ui.text.style.TextOverflow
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
                    background = Color(0xFF090D16),
                    surface = Color(0xFF131A2A)
                )
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF090D16)) {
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

    // Tab: 0 = Daily Hisab, 1 = Full Month Analysis
    var selectedTab by remember { mutableIntStateOf(0) }

    // Selected Date (yyyy-MM-dd)
    val todayStr = remember { SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date()) }
    var selectedDateKey by remember { mutableStateOf(todayStr) }
    var showDatePicker by remember { mutableStateOf(false) }

    // Selected Month for Month Analysis (yyyy-MM)
    var selectedMonthKey by remember { mutableStateOf(todayStr.take(7)) }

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

    // Calendar Dialog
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
                    }
                    showDatePicker = false
                }) { Text("Chunein") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    Scaffold(
        containerColor = Color(0xFF090D16),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF090D16)),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Campaign,
                            contentDescription = null,
                            tint = Color(0xFF4ADE80),
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("PayLoud", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    }
                },
                actions = {
                    // Top Calendar Selector Button
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF1E293B),
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .clickable { showDatePicker = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.CalendarMonth,
                                contentDescription = "Calendar",
                                tint = Color(0xFF38BDF8),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = formatReadableDate(selectedDateKey, todayStr),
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
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Clear", tint = Color(0xFF94A3B8))
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 14.dp)
        ) {
            // Mode Switcher: Daily vs Month Analysis
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color(0xFF131A2A),
                contentColor = Color(0xFF4ADE80),
                modifier = Modifier.padding(bottom = 12.dp)
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Din ka Hisab", fontWeight = FontWeight.Bold) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Month Analysis", fontWeight = FontWeight.Bold) }
                )
            }

            if (selectedTab == 0) {
                DailyView(
                    context = context,
                    records = records,
                    selectedDateKey = selectedDateKey,
                    todayStr = todayStr,
                    onDateChange = { newDate ->
                        selectedDateKey = newDate
                        selectedMonthKey = newDate.take(7)
                    },
                    onOpenCalendar = { showDatePicker = true },
                    hasNotifPermission = hasNotifPermission,
                    isBatteryUnrestricted = isBatteryUnrestricted,
                    isMasterActive = isMasterActive,
                    onToggleMaster = {
                        isMasterActive = it
                        PaymentStore.setServiceActive(context, it)
                    },
                    isAutoBoost = isAutoBoost,
                    onToggleBoost = {
                        isAutoBoost = it
                        PaymentStore.setAutoBoostEnabled(context, it)
                    }
                )
            } else {
                MonthAnalysisView(
                    records = records,
                    selectedMonthKey = selectedMonthKey,
                    onMonthChange = { selectedMonthKey = it },
                    onSelectDayFromMonth = { dayKey ->
                        selectedDateKey = dayKey
                        selectedTab = 0
                    }
                )
            }
        }
    }
}

@Composable
fun ThreeSectionNetCard(title: String, creditTotal: Double, debitTotal: Double) {
    val net = creditTotal - debitTotal
    val greenColor = Color(0xFF4ADE80)
    val redColor = Color(0xFFF87171)
    val netColor = if (net >= 0) greenColor else redColor

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF131A2A))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(title, color = Color(0xFF94A3B8), fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Section 1: Aaya (Green)
                SummaryBox(
                    modifier = Modifier.weight(1f),
                    label = "Aaya (In)",
                    value = "+₹${formatMoney(creditTotal)}",
                    valueColor = greenColor,
                    bgColor = Color(0xFF0F291E)
                )

                // Section 2: Gaya (Red)
                SummaryBox(
                    modifier = Modifier.weight(1f),
                    label = "Gaya (Out)",
                    value = "-₹${formatMoney(debitTotal)}",
                    valueColor = redColor,
                    bgColor = Color(0xFF2D151B)
                )

                // Section 3: Net (Aaya - Gaya)
                val netPrefix = if (net >= 0) "+₹" else "-₹"
                SummaryBox(
                    modifier = Modifier.weight(1f),
                    label = "Net Balance",
                    value = "$netPrefix${formatMoney(kotlin.math.abs(net))}",
                    valueColor = netColor,
                    bgColor = Color(0xFF1B2438)
                )
            }
        }
    }
}

@Composable
fun SummaryBox(
    modifier: Modifier,
    label: String,
    value: String,
    valueColor: Color,
    bgColor: Color
) {
    Column(
        modifier = modifier
            .background(bgColor, RoundedCornerShape(12.dp))
            .padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, fontSize = 11.sp, color = Color(0xFFCBD5E1))
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            fontSize = 16.sp,
            fontWeight = FontWeight.ExtraBold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun DailyView(
    context: Context,
    records: List<PaymentRecord>,
    selectedDateKey: String,
    todayStr: String,
    onDateChange: (String) -> Unit,
    onOpenCalendar: () -> Unit,
    hasNotifPermission: Boolean,
    isBatteryUnrestricted: Boolean,
    isMasterActive: Boolean,
    onToggleMaster: (Boolean) -> Unit,
    isAutoBoost: Boolean,
    onToggleBoost: (Boolean) -> Unit
) {
    val dayRecords = records.filter { it.dateKey == selectedDateKey }
    val dayCredit = dayRecords.filter { it.type == "CREDIT" }.sumOf { it.amount }
    val dayDebit = dayRecords.filter { it.type == "DEBIT" }.sumOf { it.amount }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        // Date Navigation Bar (< Date >)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF131A2A), RoundedCornerShape(12.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { onDateChange(shiftDate(selectedDateKey, -1)) }) {
                    Icon(Icons.Default.ChevronLeft, contentDescription = "Prev Day", tint = Color.White)
                }
                Row(
                    modifier = Modifier.clickable { onOpenCalendar() },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Event, contentDescription = null, tint = Color(0xFF38BDF8), modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = formatFullDate(selectedDateKey, todayStr),
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
                IconButton(onClick = { onDateChange(shiftDate(selectedDateKey, 1)) }) {
                    Icon(Icons.Default.ChevronRight, contentDescription = "Next Day", tint = Color.White)
                }
            }
        }

        // 3-Section Net Summary Card
        item {
            ThreeSectionNetCard(
                title = "Hisab (${formatReadableDate(selectedDateKey, todayStr)})",
                creditTotal = dayCredit,
                debitTotal = dayDebit
            )
        }

        // Permission Card if missing
        if (!hasNotifPermission || !isBatteryUnrestricted) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF3F1D2E))
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("Jaruri Setup (Ek baar karein)", fontWeight = FontWeight.Bold, color = Color(0xFFFDA4AF))
                        Spacer(Modifier.height(8.dp))
                        if (!hasNotifPermission) {
                            Button(
                                onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("1. Notification Access On Karein")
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
                                Text("2. Battery Restriction Hatayein")
                            }
                        }
                    }
                }
            }
        }

        // SoundBox Controls
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF131A2A))
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (hasNotifPermission && isMasterActive) "● SoundBox Chalu Hai" else "● SoundBox Band Hai",
                            color = if (hasNotifPermission && isMasterActive) Color(0xFF4ADE80) else Color(0xFFF87171),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )
                        Switch(checked = isMasterActive, onCheckedChange = onToggleMaster)
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                if (!hasNotifPermission) {
                                    Toast.makeText(context, "Pehle Notification Access on karein", Toast.LENGTH_SHORT).show()
                                } else {
                                    context.sendBroadcast(Intent(PayLoudService.ACTION_TEST_ALERT).setPackage(context.packageName))
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Test ₹100", fontSize = 13.sp)
                        }

                        FilterChip(
                            selected = isAutoBoost,
                            onClick = { onToggleBoost(!isAutoBoost) },
                            label = { Text("Auto Full Vol", fontSize = 12.sp) }
                        )
                    }
                }
            }
        }

        // Transactions Header
        item {
            Text(
                text = "Transactions (${dayRecords.size})",
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = Color(0xFFE2E8F0)
            )
        }

        if (dayRecords.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF131A2A), RoundedCornerShape(12.dp))
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Is din ka koi transaction record nahi hai.", color = Color(0xFF94A3B8), fontSize = 13.sp)
                }
            }
        } else {
            items(dayRecords) { item ->
                val isCredit = item.type == "CREDIT"
                val amountColor = if (isCredit) Color(0xFF4ADE80) else Color(0xFFF87171)
                val sign = if (isCredit) "+₹" else "-₹"
                val defaultLabel = if (isCredit) "Received UPI" else "Paid / Debited"

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF131A2A))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (item.partyName.isNotEmpty()) item.partyName else defaultLabel,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                            Text(
                                text = "${item.appName} • ${item.timeText}",
                                color = Color(0xFF94A3B8),
                                fontSize = 12.sp
                            )
                        }
                        Text(
                            text = "$sign${item.formattedAmount}",
                            color = amountColor,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 17.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun MonthAnalysisView(
    records: List<PaymentRecord>,
    selectedMonthKey: String,
    onMonthChange: (String) -> Unit,
    onSelectDayFromMonth: (String) -> Unit
) {
    val monthRecords = records.filter { it.monthKey == selectedMonthKey }
    val monthCredit = monthRecords.filter { it.type == "CREDIT" }.sumOf { it.amount }
    val monthDebit = monthRecords.filter { it.type == "DEBIT" }.sumOf { it.amount }

    // App-wise summary
    val appGroups = monthRecords.groupBy { it.appName }

    // Date-wise breakdown (latest day first)
    val dailyGroups = monthRecords.groupBy { it.dateKey }.toSortedMap(compareByDescending { it })

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        // Month Switcher (< December 2026 >)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF131A2A), RoundedCornerShape(12.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { onMonthChange(shiftMonth(selectedMonthKey, -1)) }) {
                    Icon(Icons.Default.ChevronLeft, contentDescription = "Prev Month", tint = Color.White)
                }
                Text(
                    text = formatReadableMonth(selectedMonthKey),
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = Color(0xFF38BDF8)
                )
                IconButton(onClick = { onMonthChange(shiftMonth(selectedMonthKey, 1)) }) {
                    Icon(Icons.Default.ChevronRight, contentDescription = "Next Month", tint = Color.White)
                }
            }
        }

        // Full Month 3-Section Net Card
        item {
            ThreeSectionNetCard(
                title = "Poore Mahine ka Total (${formatReadableMonth(selectedMonthKey)})",
                creditTotal = monthCredit,
                debitTotal = monthDebit
            )
        }

        // App-wise Analysis
        if (appGroups.isNotEmpty()) {
            item {
                Text("App-wise Hisab", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFFE2E8F0))
            }
            items(appGroups.entries.toList()) { (appName, list) ->
                val appIn = list.filter { it.type == "CREDIT" }.sumOf { it.amount }
                val appOut = list.filter { it.type == "DEBIT" }.sumOf { it.amount }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF131A2A))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(appName, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("${list.size} transactions", fontSize = 11.sp, color = Color(0xFF94A3B8))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("+₹${formatMoney(appIn)}", color = Color(0xFF4ADE80), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("-₹${formatMoney(appOut)}", color = Color(0xFFF87171), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }
        }

        // Day-by-Day Breakdown
        item {
            Text(
                "Har Din ka Breakdown (Tap karke detail dekhein)",
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = Color(0xFFE2E8F0)
            )
        }

        if (dailyGroups.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF131A2A), RoundedCornerShape(12.dp))
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Is mahine ka koi record nahi hai.", color = Color(0xFF94A3B8), fontSize = 13.sp)
                }
            }
        } else {
            items(dailyGroups.entries.toList()) { (dayKey, dayList) ->
                val dIn = dayList.filter { it.type == "CREDIT" }.sumOf { it.amount }
                val dOut = dayList.filter { it.type == "DEBIT" }.sumOf { it.amount }
                val dNet = dIn - dOut
                val netColor = if (dNet >= 0) Color(0xFF4ADE80) else Color(0xFFF87171)

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectDayFromMonth(dayKey) },
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF131A2A))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(formatFullDate(dayKey, ""), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("In: +₹${formatMoney(dIn)}", color = Color(0xFF4ADE80), fontSize = 12.sp)
                                Text("Out: -₹${formatMoney(dOut)}", color = Color(0xFFF87171), fontSize = 12.sp)
                            }
                        }
                        Text(
                            text = "Net: ${if (dNet >= 0) "+₹" else "-₹"}${formatMoney(kotlin.math.abs(dNet))}",
                            color = netColor,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        }
    }
}

// Helper Functions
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
        SimpleDateFormat("dd MMM yyyy (EEE)", Locale.getDefault()).format(parsed!!)
    } catch (e: Exception) {
        dateKey
    }
    return if (dateKey == todayKey) "Aaj • $label" else label
}

fun formatReadableMonth(monthKey: String): String {
    return try {
        val parsed = SimpleDateFormat("yyyy-MM", Locale.getDefault()).parse(monthKey)
        SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(parsed!!)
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
