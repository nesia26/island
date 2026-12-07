package com.hyperpulse.island.ui.dashboard

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hyperpulse.island.data.IslandPreferences
import com.hyperpulse.island.data.IslandRepository
import com.hyperpulse.island.model.IslandStyleConfig
import com.hyperpulse.island.model.PermissionSnapshot
import com.hyperpulse.island.service.IslandNotificationListenerService
import com.hyperpulse.island.system.PermissionHelper
import com.hyperpulse.island.system.ShortcutAppInfo
import com.hyperpulse.island.system.ShortcutHelper
import com.hyperpulse.island.ui.theme.HyperAmber
import com.hyperpulse.island.ui.theme.HyperCyan
import com.hyperpulse.island.ui.theme.HyperEmerald
import com.hyperpulse.island.ui.theme.HyperRose
import kotlin.math.roundToInt

@Composable
fun MainScreen(
    permissions: PermissionSnapshot,
    onRefreshPermissions: () -> Unit,
    onRecalibrateCutout: () -> Unit,
    onRequestPostNotifications: () -> Unit
) {
    val cfg by IslandPreferences.config.collectAsState()
    val ui by IslandRepository.uiState.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Tes & Timer", "Setup HyperOS", "Kalibrasi", "Modul")

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            HeaderStatusCard(
                permissions = permissions,
                activeCount = ui.activities.size,
                onRefresh = onRefreshPermissions,
                onJumpSetup = { selectedTab = 1 }
            )

            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.background,
                contentColor = HyperCyan
            ) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = {
                            Text(
                                text = title,
                                fontSize = 12.sp,
                                fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    )
                }
            }

            when (selectedTab) {
                0 -> SimulatorAndTimerTab(
                    overlayReady = permissions.activeOverlayReady,
                    onJumpSetup = { selectedTab = 1 }
                )
                1 -> HyperOsSetupTab(
                    permissions = permissions,
                    onRefresh = onRefreshPermissions,
                    onRequestPostNotifications = onRequestPostNotifications
                )
                2 -> CalibrationTab(
                    cfg = cfg,
                    onRecalibrateCutout = onRecalibrateCutout
                )
                3 -> ModulesAndFilterTab(cfg = cfg)
            }
        }
    }
}

@Composable
private fun HeaderStatusCard(
    permissions: PermissionSnapshot,
    activeCount: Int,
    onRefresh: () -> Unit,
    onJumpSetup: () -> Unit
) {
    val ready = permissions.coreReady
    val bankingSafe = !permissions.accessibilityEnabled && permissions.overlayPermissionGranted
    val badgeColor = when {
        ready && !permissions.accessibilityEnabled -> HyperEmerald
        ready -> HyperCyan
        else -> HyperAmber
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            badgeColor.copy(alpha = 0.16f),
                            Color.Transparent
                        )
                    )
                )
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(badgeColor.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (ready) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = badgeColor,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "HyperPulse Island",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = when {
                        ready && bankingSafe -> "Aktif • Aman m-Banking • $activeCount aktivitas"
                        ready && permissions.accessibilityEnabled -> "Aktif (Mode Aksesibilitas) • $activeCount aktivitas"
                        else -> "Aktifkan Izin Overlay & Notifikasi"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            if (!ready) {
                Button(
                    onClick = onJumpSetup,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text("Setup", fontSize = 12.sp)
                }
            } else {
                OutlinedButton(
                    onClick = onRefresh,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text("Cek", fontSize = 12.sp)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SimulatorAndTimerTab(
    overlayReady: Boolean,
    onJumpSetup: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!overlayReady) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = HyperAmber.copy(alpha = 0.14f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onJumpSetup)
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.WarningAmber, null, tint = HyperAmber)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Aktifkan izin 'Tampilkan di atas aplikasi lain' di tab Setup HyperOS (Aman m-Banking) agar kapsul tampil di kamera punch-hole.",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        item {
            SectionTitle("Simulator HyperIsland (Uji Langsung)")
            Spacer(modifier = Modifier.height(8.dp))
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Tekan tombol di bawah untuk menguji animasi pill, mode Dual-Pill, ketuk untuk memperbesar, atau geser / klik X untuk menutup.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DemoActionChip("Tes Musik", Icons.Rounded.MusicNote, HyperCyan) {
                            IslandRepository.triggerDemoMusic()
                        }
                        DemoActionChip("Tes Charging", Icons.Rounded.BatteryChargingFull, HyperEmerald) {
                            IslandRepository.triggerDemoCharging()
                        }
                        DemoActionChip("Tes Chat WA", Icons.Rounded.ChatBubbleOutline, HyperEmerald) {
                            IslandRepository.triggerDemoChat()
                        }
                        DemoActionChip("Tes Hotspot", Icons.Rounded.WifiTethering, HyperCyan) {
                            IslandRepository.triggerDemoHotspot()
                        }
                        DemoActionChip("Timer 1 Menit", Icons.Rounded.Timer, HyperAmber) {
                            IslandRepository.startBuiltInTimer(60, "Timer Fokus")
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        OutlinedButton(onClick = { IslandRepository.setExpanded(true) }) {
                            Text("Perbesar Pill", fontSize = 12.sp)
                        }
                        OutlinedButton(onClick = { IslandRepository.clearAllDemos() }) {
                            Text("Bersihkan Semua Demo", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        item {
            SectionTitle("Timer Cepat Bawaan")
            Spacer(modifier = Modifier.height(8.dp))
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Berjalan langsung di Dynamic Island tanpa bergantung pada aplikasi Jam sistem.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            30 to "30 Detik",
                            60 to "1 Menit",
                            180 to "3 Menit",
                            300 to "5 Menit",
                            600 to "10 Menit"
                        ).forEach { (sec, title) ->
                            FilterChip(
                                selected = false,
                                onClick = { IslandRepository.startBuiltInTimer(sec, "Timer $title") },
                                label = { Text(title, fontSize = 12.sp) },
                                leadingIcon = { Icon(Icons.Rounded.Timer, null, modifier = Modifier.size(16.dp)) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HyperOsSetupTab(
    permissions: PermissionSnapshot,
    onRefresh: () -> Unit,
    onRequestPostNotifications: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val grantCmd = "adb shell pm grant ${context.packageName} android.permission.WRITE_SECURE_SETTINGS"

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Alert card when Accessibility is enabled (conflicts with Indonesian m-banking)
        if (permissions.accessibilityEnabled) {
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = HyperRose.copy(alpha = 0.16f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Aksesibilitas Sedang Aktif (Dapat Memblokir m-Banking)",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = HyperRose
                        )
                        Text(
                            text = "Aplikasi m-Banking (BCA, BRImo, Livin', BNI, DANA) menolak dibuka jika layanan Aksesibilitas aktif. Matikan Aksesibilitas di bawah untuk beralih otomatis ke Mode Aman Overlay.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Button(
                            onClick = {
                                PermissionHelper.disableAccessibilityAndFallback(context)
                                onRefresh()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = HyperRose)
                        ) {
                            Text("Matikan Aksesibilitas (Aman m-Banking)", fontSize = 12.sp, color = Color.White)
                        }
                    }
                }
            }
        }

        item {
            PermissionStepCard(
                title = "1. Izin Tampilkan di Atas Aplikasi (Wajib • Aman m-Banking)",
                description = "Menampilkan Dynamic Island tanpa Aksesibilitas sehingga semua m-Banking bisa dibuka normal. Catatan: di mode aman ini sentuhan di tepi paling atas diambil Status Bar sistem, jadi ketuk bagian bawah pill untuk membukanya.",
                granted = permissions.overlayPermissionGranted,
                icon = Icons.Rounded.Layers,
                buttonLabel = if (permissions.overlayPermissionGranted) "Sudah Aktif" else "Izinkan Overlay",
                onClick = { PermissionHelper.openOverlayPermissionSettings(context) }
            )
        }

        if (permissions.overlayPermissionGranted && !permissions.overlayServiceRunning && !permissions.accessibilityEnabled) {
            item {
                Button(
                    onClick = {
                        PermissionHelper.startOverlayService(context)
                        onRefresh()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Jalankan Layanan Dynamic Island Sekarang")
                }
            }
        }

        item {
            PermissionStepCard(
                title = "2. Akses Notifikasi (Musik, Chat, Timer)",
                description = "Membaca pemutar musik (Spotify/YT Music), timer jam, serta notifikasi chat & balas cepat. (Jika terkunci 'Setelan dibatasi', buka Info Aplikasi > titik tiga > Izinkan setelan terbatas).",
                granted = permissions.notificationListenerEnabled,
                icon = Icons.Rounded.NotificationsActive,
                buttonLabel = if (permissions.notificationListenerEnabled) "Sudah Aktif" else "Izinkan Notifikasi",
                onClick = { PermissionHelper.openNotificationListenerSettings(context) }
            )
        }

        item {
            PermissionStepCard(
                title = "3. Baterai: Tanpa Pembatasan (Anti-Kill HyperOS)",
                description = "Mencegah HyperOS 1 mematikan layanan overlay dan pemantau baterai di latar belakang.",
                granted = permissions.batteryOptimizationIgnored,
                icon = Icons.Rounded.Security,
                buttonLabel = if (permissions.batteryOptimizationIgnored) "Sudah Bebas" else "Atur Baterai",
                onClick = { PermissionHelper.requestIgnoreBatteryOptimizations(context) }
            )
        }

        if (PermissionHelper.isXiaomiDevice()) {
            item {
                PermissionStepCard(
                    title = "3b. Pop-up Latar Belakang (Ketuk Pill Buka App)",
                    description = "Wajib di HyperOS 1 agar ketuk pill musik/notifikasi bisa membuka app target. Buka Perizinan Lainnya -> aktifkan 'Tampilkan jendela pop-up saat berjalan di latar belakang' (Selalu izinkan).",
                    granted = permissions.miuiBackgroundPopupAllowed,
                    icon = Icons.Rounded.Layers,
                    buttonLabel = if (permissions.miuiBackgroundPopupAllowed) "Sudah Aktif" else "Aktifkan Pop-up Latar Belakang",
                    onClick = { PermissionHelper.openHyperOsOtherPermissions(context) }
                )
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "4. Pengaturan Tambahan HyperOS 1 (Xiaomi 12 Lite)",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    )
                    Text(
                        text = "• Jika Android 14 memblokir Akses Notifikasi: buka Info Aplikasi -> titik 3 kanan atas -> 'Izinkan setelan terbatas'.\n• Aktifkan 'Mulai Otomatis' (Autostart).\n• Di 'Perizinan lainnya', aktifkan 'Tampilkan jendela pop-up saat berjalan di latar belakang'.\n• Kunci aplikasi di Recent Apps (tekan tahan kartu -> gembok).",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { PermissionHelper.openAppDetailsSettings(context) }) {
                            Text("Info Aplikasi", fontSize = 12.sp)
                        }
                        OutlinedButton(onClick = { PermissionHelper.openHyperOsAutostart(context) }) {
                            Text("Mulai Otomatis", fontSize = 12.sp)
                        }
                        OutlinedButton(onClick = { PermissionHelper.openHyperOsOtherPermissions(context) }) {
                            Text("Perizinan Lainnya", fontSize = 12.sp)
                        }
                    }
                    if (!permissions.postNotificationsGranted) {
                        OutlinedButton(onClick = onRequestPostNotifications) {
                            Text("Izinkan Notifikasi Layanan", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (permissions.writeSecureSettingsGranted) {
                        HyperEmerald.copy(alpha = 0.14f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    }
                )
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsOff,
                            contentDescription = null,
                            tint = if (permissions.writeSecureSettingsGranted) HyperEmerald else HyperCyan,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "5. Sembunyikan Notif Mengambang Bawaan HP",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = if (permissions.writeSecureSettingsGranted) "OTOMATIS" else "MANUAL/ADB",
                            color = if (permissions.writeSecureSettingsGranted) HyperEmerald else HyperAmber,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = if (permissions.writeSecureSettingsGranted) {
                            "Izin WRITE_SECURE_SETTINGS aktif. HyperPulse otomatis menyembunyikan banner heads-up bawaan HP selama Dynamic Island berjalan dan mengembalikannya jika dimatikan."
                        } else {
                            "Android 14 melarang aplikasi biasa mematikan banner mengambang (heads-up) aplikasi lain secara langsung. Anda bisa:\n• Mematikan 'Notifikasi mengambang' lewat Setelan Notifikasi HP, ATAU\n• Memberi izin ADB 1x di bawah (tanpa root) agar otomatis disembunyikan saat Island aktif."
                        },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { PermissionHelper.openAllNotificationsSettings(context) }) {
                            Text("Setelan Notifikasi HP", fontSize = 12.sp)
                        }
                        if (!permissions.writeSecureSettingsGranted) {
                            Button(onClick = {
                                clipboard.setText(AnnotatedString(grantCmd))
                                Toast.makeText(context, "Perintah ADB disalin", Toast.LENGTH_SHORT).show()
                            }) {
                                Text("Salin Perintah ADB 1x", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsOff,
                            contentDescription = null,
                            tint = HyperCyan,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "6. Sembunyikan Notif 'Di Atas Aplikasi Lain'",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text(
                        text = "Saat Akses Notifikasi aktif, HyperPulse otomatis menyembunyikan peringatan Sistem Android 'HyperPulse Island ditampilkan di atas aplikasi lain'. Untuk mematikannya permanen, ketuk tombol di bawah lalu matikan 'Izinkan notifikasi' pada channel tersebut.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(onClick = { PermissionHelper.openSystemOverlayAlertSettings(context) }) {
                        Text("Buka Setelan Channel Sistem", fontSize = 12.sp)
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.CenterFocusStrong, null, tint = HyperAmber, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Mode Paling Depan (Di Atas Status Bar & Lockscreen)",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                    Text(
                        text = "Pada Android non-root, overlay aman m-Banking berada di lapisan di bawah Status Bar (±36dp teratas). Aktifkan Mode Aksesibilitas jika ingin menaruh overlay paling depan DI ATAS Status Bar (agar seluruh area pill langsung bisa diketuk) dan di Lockscreen. Bisa dimatikan 1 ketukan lewat tombol di bawah atau Quick Tile sebelum membuka m-Banking.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (permissions.accessibilityEnabled) {
                            Button(
                                onClick = {
                                    PermissionHelper.disableAccessibilityAndFallback(context)
                                    onRefresh()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = HyperRose)
                            ) {
                                Text("Matikan Mode Paling Depan", fontSize = 12.sp, color = Color.White)
                            }
                        } else {
                            OutlinedButton(onClick = { PermissionHelper.openAccessibilitySettings(context) }) {
                                Text("Aktifkan di Paling Depan", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        item {
            Button(
                onClick = onRefresh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Periksa Ulang Semua Status Izin")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CalibrationTab(
    cfg: IslandStyleConfig,
    onRecalibrateCutout: () -> Unit
) {
    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Tune, null, tint = HyperCyan)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Kalibrasi Kamera Punch-Hole", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    }
                    Text(
                        text = "Disetel untuk kamera tengah Xiaomi 12 Lite (1080×2400). Aktifkan salah satu tombol Tes agar perubahan posisi terlihat langsung.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Button(onClick = onRecalibrateCutout) {
                            Text("Pas di Kamera", fontSize = 12.sp)
                        }
                        OutlinedButton(onClick = {
                            IslandPreferences.update(context) {
                                it.copy(
                                    offsetYdp = 37f,
                                    collapsedHeightDp = 36f
                                )
                            }
                            Toast.makeText(
                                context,
                                "Pill ditempatkan tepat di bawah Status Bar agar mudah diketuk",
                                Toast.LENGTH_SHORT
                            ).show()
                        }) {
                            Text("Di Bawah Status Bar (Mudah Diklik)", fontSize = 12.sp)
                        }
                        OutlinedButton(onClick = {
                            IslandPreferences.update(context) {
                                it.copy(
                                    offsetXdp = 0f,
                                    offsetYdp = 6f,
                                    cameraGapDp = 36f,
                                    collapsedHeightDp = 40f,
                                    cornerRadiusDp = 22f,
                                    pillOpacity = 0.94f
                                )
                            }
                        }) {
                            Icon(Icons.Rounded.RestartAlt, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Reset", fontSize = 12.sp)
                        }
                    }

                    CalibrationSlider(
                        label = "Posisi Horizontal (X)",
                        valueText = "${cfg.offsetXdp.roundToInt()} dp",
                        value = cfg.offsetXdp,
                        range = -40f..40f,
                        onValueChange = { v -> IslandPreferences.update(context) { it.copy(offsetXdp = v) } }
                    )
                    CalibrationSlider(
                        label = "Posisi Vertikal (Y)",
                        valueText = "${cfg.offsetYdp.roundToInt()} dp",
                        value = cfg.offsetYdp,
                        range = 0f..48f,
                        onValueChange = { v -> IslandPreferences.update(context) { it.copy(offsetYdp = v) } }
                    )
                    CalibrationSlider(
                        label = "Lebar Celah Kamera",
                        valueText = "${cfg.cameraGapDp.roundToInt()} dp",
                        value = cfg.cameraGapDp,
                        range = 28f..64f,
                        onValueChange = { v -> IslandPreferences.update(context) { it.copy(cameraGapDp = v) } }
                    )
                    CalibrationSlider(
                        label = "Tinggi Pill",
                        valueText = "${cfg.collapsedHeightDp.roundToInt()} dp",
                        value = cfg.collapsedHeightDp,
                        range = 28f..48f,
                        onValueChange = { v -> IslandPreferences.update(context) { it.copy(collapsedHeightDp = v) } }
                    )
                    CalibrationSlider(
                        label = "Radius Sudut",
                        valueText = "${cfg.cornerRadiusDp.roundToInt()} dp",
                        value = cfg.cornerRadiusDp,
                        range = 14f..28f,
                        onValueChange = { v -> IslandPreferences.update(context) { it.copy(cornerRadiusDp = v) } }
                    )
                    CalibrationSlider(
                        label = "Opasitas Kapsul",
                        valueText = "${(cfg.pillOpacity * 100).roundToInt()}%",
                        value = cfg.pillOpacity,
                        range = 0.75f..1f,
                        onValueChange = { v -> IslandPreferences.update(context) { it.copy(pillOpacity = v) } }
                    )
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ToggleRow(
                        title = "Mode Dual-Pill (Ala HyperOS 3)",
                        subtitle = "Tampilkan gelembung mini sekunder di samping pill utama saat 2 aktivitas berjalan bersamaan",
                        checked = cfg.enableDualPill,
                        onCheckedChange = { checked ->
                            IslandPreferences.update(context) { it.copy(enableDualPill = checked) }
                        }
                    )
                    ToggleRow(
                        title = "Tampilkan Pill Minimal saat Idle",
                        subtitle = "Menampilkan kapsul di kamera saat idle; ketuk pill untuk melebar & buka shortcut",
                        checked = cfg.showIdlePill,
                        onCheckedChange = { checked ->
                            IslandPreferences.update(context) { it.copy(showIdlePill = checked) }
                            IslandRepository.refreshVisibilityFromConfig()
                        }
                    )
                    ToggleRow(
                        title = "Animasi Mata di Pill Idle",
                        subtitle = "Menampilkan animasi sepasang mata berkedip & melirik di sisi kamera saat idle",
                        checked = cfg.showIdleEyes,
                        onCheckedChange = { checked ->
                            IslandPreferences.update(context) { it.copy(showIdleEyes = checked) }
                        }
                    )
                    ToggleRow(
                        title = "Ketuk Pill Notifikasi Langsung Buka Aplikasi",
                        subtitle = "Saat pill ringkas notif/tugas diketuk, langsung masuk ke aplikasi (tahan lama untuk perbesar kartu)",
                        checked = cfg.tapNotifOpensDirectly,
                        onCheckedChange = { checked ->
                            IslandPreferences.update(context) { it.copy(tapNotifOpensDirectly = checked) }
                        }
                    )
                    ToggleRow(
                        title = "Ketuk Pill Musik/Timer Juga Buka Aplikasi",
                        subtitle = "Jika nonaktif, ketuk pill musik/timer akan membuka panel kontrol Play/Pause",
                        checked = cfg.tapMediaOpensDirectly,
                        onCheckedChange = { checked ->
                            IslandPreferences.update(context) { it.copy(tapMediaOpensDirectly = checked) }
                        }
                    )
                    ToggleRow(
                        title = "Otomatis Perbesar Saat Chat Masuk",
                        subtitle = "Langsung membuka kartu penuh saat pesan baru tiba (jika nonaktif, tampil sebagai pill ringkas)",
                        checked = cfg.autoExpandOnChat,
                        onCheckedChange = { checked ->
                            IslandPreferences.update(context) { it.copy(autoExpandOnChat = checked) }
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModulesAndFilterTab(cfg: IslandStyleConfig) {
    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionTitle("Modul Aktivitas HyperIsland")
                    ToggleRow(
                        title = "Kontrol Musik & Media",
                        subtitle = "Otomatis hilang saat musik dihentikan / aplikasi ditutup",
                        checked = cfg.enableMusic,
                        onCheckedChange = { checked ->
                            IslandPreferences.update(context) { it.copy(enableMusic = checked) }
                            IslandRepository.refreshVisibilityFromConfig()
                        }
                    )
                    CalibrationSlider(
                        label = "Sembunyikan Musik Dijeda Setelah",
                        valueText = "${cfg.pausedMusicTimeoutSeconds} detik",
                        value = cfg.pausedMusicTimeoutSeconds.toFloat(),
                        range = 5f..60f,
                        onValueChange = { v ->
                            IslandPreferences.update(context) { it.copy(pausedMusicTimeoutSeconds = v.roundToInt()) }
                        }
                    )
                    ToggleRow(
                        title = "Timer & Stopwatch",
                        subtitle = "Timer Jam sistem maupun timer cepat bawaan",
                        checked = cfg.enableTimer,
                        onCheckedChange = { checked ->
                            IslandPreferences.update(context) { it.copy(enableTimer = checked) }
                            IslandRepository.refreshVisibilityFromConfig()
                        }
                    )
                    ToggleRow(
                        title = "Animasi Pengisian Daya",
                        subtitle = "Pop-up status pengisian daya, arus mA, dan suhu saat charger dicolokkan",
                        checked = cfg.enableCharging,
                        onCheckedChange = { checked ->
                            IslandPreferences.update(context) { it.copy(enableCharging = checked) }
                            IslandRepository.refreshVisibilityFromConfig()
                        }
                    )
                    ToggleRow(
                        title = "Pertahankan Badge Baterai Saat Mengisi",
                        subtitle = "Tetap tampilkan % baterai di pill selama kabel terpasang",
                        checked = cfg.keepChargingBadge,
                        onCheckedChange = { checked ->
                            IslandPreferences.update(context) { it.copy(keepChargingBadge = checked) }
                            IslandRepository.refreshVisibilityFromConfig()
                        }
                    )
                    ToggleRow(
                        title = "Notifikasi Chat & Panggilan",
                        subtitle = "Pesan masuk dengan tombol Balas Cepat langsung dari kapsul",
                        checked = cfg.enableChat,
                        onCheckedChange = { checked ->
                            IslandPreferences.update(context) { it.copy(enableChat = checked) }
                            IslandRepository.refreshVisibilityFromConfig()
                        }
                    )
                    ToggleRow(
                        title = "Sembunyikan Isi Chat di Layar Kunci",
                        subtitle = "Menyensor nama pengirim & isi pesan saat layar terkunci serta menampilkan tombol tutup",
                        checked = cfg.hideChatContentOnLockscreen,
                        onCheckedChange = { checked ->
                            IslandPreferences.update(context) { it.copy(hideChatContentOnLockscreen = checked) }
                        }
                    )
                    ToggleRow(
                        title = "Hotspot Portable, Rekam Layar & Tugas Berjalan",
                        subtitle = "Hotspot, rekam layar/suara, navigasi & unduhan tetap tampil sampai selesai/dimatikan",
                        checked = cfg.enableOngoing,
                        onCheckedChange = { checked ->
                            IslandPreferences.update(context) { it.copy(enableOngoing = checked) }
                            IslandRepository.refreshVisibilityFromConfig()
                        }
                    )
                    ToggleRow(
                        title = "Sembunyikan Banner Heads-Up Bawaan HP",
                        subtitle = "Otomatis aktif saat izin ADB WRITE_SECURE_SETTINGS diberikan; kembali normal saat Island mati",
                        checked = cfg.hideSystemHeadsUp,
                        onCheckedChange = { checked ->
                            IslandPreferences.update(context) { it.copy(hideSystemHeadsUp = checked) }
                        }
                    )
                    ToggleRow(
                        title = "Sembunyikan Notif Sistem 'Di Atas Aplikasi Lain'",
                        subtitle = "Menyembunyikan otomatis peringatan Sistem Android dari panel notifikasi saat Akses Notifikasi aktif",
                        checked = cfg.hideSystemOverlayAlert,
                        onCheckedChange = { checked ->
                            IslandPreferences.update(context) { it.copy(hideSystemOverlayAlert = checked) }
                            IslandNotificationListenerService.syncOverlayAlertSuppression()
                        }
                    )
                    ToggleRow(
                        title = "Hapus Notif Asli dari Panel HP",
                        subtitle = "Menghapus notifikasi chat dari panel sistem setelah masuk ke Island (perhatian: ikut hilang dari laci notif)",
                        checked = cfg.cancelSystemNotifOnIsland,
                        onCheckedChange = { checked ->
                            IslandPreferences.update(context) { it.copy(cancelSystemNotifOnIsland = checked) }
                        }
                    )
                    CalibrationSlider(
                        label = "Durasi Tampil Notifikasi Chat",
                        valueText = "${cfg.autoCollapseSeconds} detik",
                        value = cfg.autoCollapseSeconds.toFloat(),
                        range = 3f..15f,
                        onValueChange = { v ->
                            IslandPreferences.update(context) { it.copy(autoCollapseSeconds = v.roundToInt()) }
                        }
                    )
                }
            }
        }

        item {
            ShortcutDashboardCard(shortcutPackages = cfg.shortcutPackages)
        }

        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ToggleRow(
                        title = "Filter Aplikasi Chat Pilihan",
                        subtitle = "Jika aktif, hanya aplikasi terpilih (dan kategori pesan) yang memicu pop-up chat",
                        checked = cfg.filterChatPackages,
                        onCheckedChange = { checked ->
                            IslandPreferences.update(context) { it.copy(filterChatPackages = checked) }
                        }
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IslandPreferences.chatPresets.forEach { preset ->
                            val selected = preset.packageName in cfg.allowedChatPackages
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    IslandPreferences.update(context) { current ->
                                        val next = current.allowedChatPackages.toMutableSet()
                                        if (selected) next.remove(preset.packageName) else next.add(preset.packageName)
                                        current.copy(allowedChatPackages = next)
                                    }
                                },
                                label = { Text(preset.displayName, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = HyperEmerald.copy(alpha = 0.22f)
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShortcutDashboardCard(shortcutPackages: List<String>) {
    val context = LocalContext.current
    var resolvedShortcuts by remember { mutableStateOf<List<ShortcutAppInfo>>(emptyList()) }
    var showAppPicker by remember { mutableStateOf(false) }
    var allApps by remember { mutableStateOf<List<ShortcutAppInfo>>(emptyList()) }
    var loadingApps by remember { mutableStateOf(false) }

    LaunchedEffect(shortcutPackages) {
        resolvedShortcuts = ShortcutHelper.resolveShortcuts(context, shortcutPackages)
    }

    LaunchedEffect(showAppPicker) {
        if (showAppPicker && allApps.isEmpty()) {
            loadingApps = true
            allApps = ShortcutHelper.getLaunchableApps(context)
            loadingApps = false
        }
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    SectionTitle("Shortcut di Pill Idle")
                    Text(
                        text = "Ketuk pill animasi mata di layar untuk membuka & menambah shortcut langsung.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(onClick = { showAppPicker = !showAppPicker }) {
                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (showAppPicker) "Tutup" else "Tambah", fontSize = 12.sp)
                }
            }

            if (resolvedShortcuts.isEmpty()) {
                Text(
                    text = "Belum ada shortcut. Ketuk 'Tambah' atau ketuk pill idle -> '+ Shortcut'.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    resolvedShortcuts.forEach { app ->
                        FilterChip(
                            selected = true,
                            onClick = { IslandPreferences.removeShortcut(context, app.packageName) },
                            leadingIcon = {
                                if (app.icon != null) {
                                    Image(
                                        bitmap = app.icon,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(18.dp).clip(RoundedCornerShape(5.dp))
                                    )
                                }
                            },
                            trailingIcon = {
                                Icon(Icons.Rounded.Close, "Hapus", modifier = Modifier.size(14.dp))
                            },
                            label = { Text(app.label, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = HyperCyan.copy(alpha = 0.20f)
                            )
                        )
                    }
                }
            }

            if (showAppPicker) {
                if (loadingApps) {
                    Text(
                        text = "Memuat daftar aplikasi...",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        allApps.forEach { app ->
                            val selected = app.packageName in shortcutPackages
                            FilterChip(
                                selected = selected,
                                onClick = { IslandPreferences.toggleShortcut(context, app.packageName) },
                                leadingIcon = {
                                    if (app.icon != null) {
                                        Image(
                                            bitmap = app.icon,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.size(18.dp).clip(RoundedCornerShape(5.dp))
                                        )
                                    }
                                },
                                label = {
                                    Text(
                                        text = app.label,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = HyperEmerald.copy(alpha = 0.22f)
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onBackground
    )
}

@Composable
private fun DemoActionChip(
    label: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit
) {
    FilledChipButton(label = label, icon = icon, tint = tint, onClick = onClick)
}

@Composable
private fun FilledChipButton(
    label: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(tint.copy(alpha = 0.16f))
            .border(1.dp, tint.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun PermissionStepCard(
    title: String,
    description: String,
    granted: Boolean,
    icon: ImageVector,
    buttonLabel: String,
    onClick: () -> Unit
) {
    val accent = if (granted) HyperEmerald else HyperRose
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = accent, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text(
                    text = if (granted) "AKTIF" else "BELUM",
                    color = accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(description, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(
                onClick = onClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (granted) HyperEmerald.copy(alpha = 0.22f) else MaterialTheme.colorScheme.primary,
                    contentColor = if (granted) MaterialTheme.colorScheme.onSurface else Color.White
                )
            ) {
                Text(buttonLabel, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun CalibrationSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
            Text(valueText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = HyperCyan)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range
        )
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
