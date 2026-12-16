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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.VolumeUp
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
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                PayLoudScreen()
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

    // जब ऐप पर वापस आएं तो परमिशन स्टेटस अपडेट करें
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

    // रियल-टाइम हिस्ट्री अपडेट रिसीवर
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

    val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
    val todayTotal = records.filter { it.dateKey == todayKey }.sumOf { it.amount }
    val formattedTodayTotal = if (todayTotal % 1.0 == 0.0) {
        "₹${todayTotal.toInt()}"
    } else {
        "₹${String.format(Locale.US, "%.2f", todayTotal)}"
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Campaign,
                            contentDescription = null,
                            tint = Color(0xFF4ADE80),
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("PayLoud", fontWeight = FontWeight.Bold)
                    }
                },
                actions = {
                    if (records.isNotEmpty()) {
                        IconButton(onClick = {
                            PaymentStore.clearHistory(context)
                            records = emptyList()
                        }) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Clear")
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. आज की कमाई का कार्ड
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B))
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text("आज की कुल प्राप्ति (Today)", color = Color(0xFF94A3B8), fontSize = 14.sp)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            formattedTodayTotal,
                            fontSize = 36.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFF4ADE80)
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                if (hasNotifPermission && isMasterActive) "● साउंडबॉक्स सक्रिय है" else "● साउंडबॉक्स बंद है",
                                color = if (hasNotifPermission && isMasterActive) Color(0xFF4ADE80) else Color(0xFFF87171),
                                fontWeight = FontWeight.SemiBold
                            )
                            Switch(
                                checked = isMasterActive,
                                onCheckedChange = {
                                    isMasterActive = it
                                    PaymentStore.setServiceActive(context, it)
                                }
                            )
                        }
                    }
                }
            }

            // 2. परमिशन अलर्ट कार्ड (अगर कोई परमिशन बाकी है)
            if (!hasNotifPermission || !isBatteryUnrestricted) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF3F1D2E))
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("जरूरी सेटअप (एक बार करें)", fontWeight = FontWeight.Bold, color = Color(0xFFFDA4AF))
                            Spacer(Modifier.height(8.dp))
                            if (!hasNotifPermission) {
                                Button(
                                    onClick = {
                                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.NotificationsActive, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("1. Notification Access ऑन करें")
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
                                    Text("2. Battery Restriction हटाएं")
                                }
                            }
                        }
                    }
                }
            }

            // 3. Test Sound और Auto Volume Boost कंट्रोल
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            if (!hasNotifPermission) {
                                Toast.makeText(context, "पहले Notification Access ऑन करें", Toast.LENGTH_SHORT).show()
                            } else {
                                context.sendBroadcast(
                                    Intent(PayLoudService.ACTION_TEST_ALERT).setPackage(context.packageName)
                                )
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.VolumeUp, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Test ₹100 आवाज")
                    }

                    FilterChip(
                        selected = isAutoBoost,
                        onClick = {
                            isAutoBoost = !isAutoBoost
                            PaymentStore.setAutoBoostEnabled(context, isAutoBoost)
                        },
                        label = { Text("Auto Full Volume") }
                    )
                }
            }

            // 4. ट्रांजैक्शन हिस्ट्री हेडर
            item {
                Text(
                    "हाल के पेमेंट्स (${records.size})",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            if (records.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF1E293B), RoundedCornerShape(12.dp))
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("अभी कोई पेमेंट नहीं आया है। 'Test ₹100 आवाज' दबाकर चेक करें।", color = Color(0xFF94A3B8))
                    }
                }
            } else {
                items(records) { item ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = if (item.sender.isNotEmpty()) item.sender else "UPI Payment",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp
                                )
                                Text(
                                    text = "${item.appName} • ${item.timeText}",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 12.sp
                                )
                            }
                            Text(
                                text = "+₹${item.formattedAmount}",
                                color = Color(0xFF4ADE80),
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            )
                        }
                    }
                }
            }
        }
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
