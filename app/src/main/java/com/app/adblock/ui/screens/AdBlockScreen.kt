package com.app.adblock.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.LayersClear
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.app.adblock.R
import com.app.adblock.adb.AdBlockAdbManager
import com.app.adblock.adb.AdbPairService
import com.app.adblock.adb.PairPhase
import com.app.adblock.data.AdBlockCatalog
import com.app.adblock.data.OverlayAppInfo
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private enum class ActiveSheet {
    PAIR,
    PACKAGES,
    OVERLAYS
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdBlockScreen(
    onRequestNotificationPermission: (onGranted: () -> Unit) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val adb = remember { AdBlockAdbManager.getInstance(context) }
    val adbState by adb.state.collectAsState()
    val pairState by AdbPairService.state.collectAsState()

    var dnsEnabled by remember { mutableStateOf(adb.isPrivateDnsActive()) }
    var packages by remember { mutableStateOf(AdBlockCatalog.inspectPackages(context)) }
    var overlays by remember { mutableStateOf<List<OverlayAppInfo>>(emptyList()) }
    var overlaysScanned by remember { mutableStateOf(false) }
    var isBusy by remember { mutableStateOf(false) }
    var busyMessage by remember { mutableStateOf("") }
    var activeSheet by remember { mutableStateOf<ActiveSheet?>(null) }

    val disabledCount = packages.count { it.disabled }
    val isProtected = dnsEnabled || disabledCount > 0

    // Auto-close Pair sheet & refresh on successful notification pairing
    LaunchedEffect(pairState.phase) {
        if (pairState.phase == PairPhase.SUCCESS) {
            snackbarHostState.showSnackbar("Berhasil! AdBlock sudah terhubung.")
            if (activeSheet == ActiveSheet.PAIR) {
                activeSheet = null
            }
            AdbPairService.clearResult()
        }
    }

    fun refreshLocalState() {
        dnsEnabled = adb.isPrivateDnsActive()
        packages = AdBlockCatalog.inspectPackages(context)
    }

    fun showMessage(msg: String) {
        scope.launch {
            snackbarHostState.showSnackbar(msg)
        }
    }

    fun launchPairingNotification() {
        onRequestNotificationPermission {
            AdbPairService.start(context)
            showMessage("Notifikasi pairing aktif. Buka Debug nirkabel.")
        }
    }

    fun openDeveloperSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val started = runCatching { context.startActivity(intent) }.isSuccess
        if (!started) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    fun runFullToggle(turnOn: Boolean) {
        if (isBusy) return
        if (!adbState.paired) {
            activeSheet = ActiveSheet.PAIR
            return
        }
        scope.launch {
            isBusy = true
            busyMessage = if (turnOn) "Mengaktifkan perlindungan…" else "Memulihkan bawaan HP…"
            val pkgIds = packages.map { it.packageName }
            val res = if (turnOn) adb.applyFullProtection(pkgIds) else adb.restoreAll(pkgIds)
            isBusy = false
            busyMessage = ""
            if (res.isSuccess) {
                dnsEnabled = turnOn
                packages = packages.map { it.copy(disabled = turnOn) }
                showMessage(
                    if (turnOn) "HP sekarang bersih dari iklan secara permanen!"
                    else "Semua pengaturan dipulihkan ke bawaan HP."
                )
            } else {
                showMessage(res.exceptionOrNull()?.message ?: "Gagal. Pastikan Debug nirkabel aktif.")
            }
        }
    }

    fun toggleDns() {
        if (isBusy) return
        if (!adbState.paired) {
            activeSheet = ActiveSheet.PAIR
            return
        }
        val target = !dnsEnabled
        scope.launch {
            isBusy = true
            busyMessage = if (target) "Mengaktifkan DNS Anti-Iklan…" else "Mengembalikan DNS…"
            val res = adb.setPrivateDns(target)
            isBusy = false
            busyMessage = ""
            if (res.isSuccess) {
                dnsEnabled = target
                showMessage(if (target) "DNS Anti-Iklan aktif permanen" else "DNS kembali otomatis")
            } else {
                showMessage(res.exceptionOrNull()?.message ?: "Gagal mengubah DNS")
            }
        }
    }

    fun toggleSinglePackage(pkgName: String, disable: Boolean) {
        if (isBusy) return
        if (!adbState.paired) {
            activeSheet = ActiveSheet.PAIR
            return
        }
        scope.launch {
            isBusy = true
            busyMessage = if (disable) "Menonaktifkan paket…" else "Memulihkan paket…"
            val res = adb.setPackageDisabled(pkgName, disable)
            isBusy = false
            busyMessage = ""
            if (res.isSuccess) {
                packages = packages.map {
                    if (it.packageName == pkgName) it.copy(disabled = disable) else it
                }
                showMessage(if (disable) "Paket dinonaktifkan" else "Paket dipulihkan")
            } else {
                showMessage(res.exceptionOrNull()?.message ?: "Gagal mengubah paket")
            }
        }
    }

    fun runOverlayScan() {
        if (isBusy) return
        if (!adbState.paired) {
            activeSheet = ActiveSheet.PAIR
            return
        }
        scope.launch {
            isBusy = true
            busyMessage = "Mencari aplikasi overlay…"
            val res = adb.scanOverlayApps()
            isBusy = false
            busyMessage = ""
            if (res.isSuccess) {
                overlays = res.getOrDefault(emptyList())
                overlaysScanned = true
                if (overlays.isEmpty()) {
                    showMessage("Bersih! Tidak ada aplikasi overlay mencurigakan.")
                }
            } else {
                showMessage(res.exceptionOrNull()?.message ?: "Gagal memindai overlay")
            }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Pixel Android 16 Top App Bar with exact 1:1 locked icon
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(12.dp)
                            )
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_adblock_logo),
                            contentDescription = "Ikon AdBlock",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Column {
                        Text(
                            text = "AdBlock",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.4).sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = AdBlockCatalog.deviceSubtitle(),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Compact ADB Status Pill
                val chipBg = if (adbState.paired) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.tertiaryContainer
                }
                val chipFg = if (adbState.paired) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onTertiaryContainer
                }
                Surface(
                    shape = CircleShape,
                    color = chipBg,
                    onClick = { activeSheet = ActiveSheet.PAIR }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    if (adbState.paired) Color(0xFF10B981) else chipFg
                                )
                        )
                        Text(
                            text = if (adbState.paired) "ADB Siap" else "Belum Siap",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = chipFg
                        )
                    }
                }
            }

            // Center Hero VPN-Style 1-Tap Button (M3E Scalloped Cookie)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                HeroProtectionButton(
                    isProtected = isProtected,
                    isBusy = isBusy,
                    onClick = { runFullToggle(!isProtected) }
                )

                Spacer(modifier = Modifier.height(16.dp))

                AnimatedContent(
                    targetState = Triple(isBusy, isProtected, busyMessage),
                    transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
                    label = "heroStatus"
                ) { (busy, active, msg) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = when {
                                busy -> msg.ifBlank { "Sedang memproses…" }
                                active -> "HP sudah bersih dari iklan"
                                else -> "Belum terlindungi"
                            },
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.3).sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = when {
                                busy -> "Mohon tunggu sebentar ya"
                                active -> "Permanen · Tanpa VPN · Tetap aman saat restart"
                                else -> "Sekali aktifkan, HP tetap bersih walau di-restart"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(
                        label = if (dnsEnabled) "DNS: AdGuard" else "DNS: Default",
                        active = dnsEnabled
                    )
                    StatusPill(
                        label = "$disabledCount paket diblokir",
                        active = disabledCount > 0
                    )
                }
            }

            // Android 16 M3E Segmented Group (24dp outer / 6dp inner / 3dp gap)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "PERLINDUNGAN PERMANEN",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp)
                )

                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    // Row 1: Private DNS
                    SegmentedActionRow(
                        shape = RoundedCornerShape(
                            topStart = 24.dp,
                            topEnd = 24.dp,
                            bottomStart = 6.dp,
                            bottomEnd = 6.dp
                        ),
                        icon = Icons.Rounded.Dns,
                        iconActive = dnsEnabled,
                        title = "DNS Anti-Iklan",
                        subtitle = if (dnsEnabled) {
                            "${AdBlockCatalog.PRIVATE_DNS_HOST} · Aktif permanen"
                        } else {
                            "${AdBlockCatalog.PRIVATE_DNS_HOST} · Nonaktif"
                        },
                        onClick = { toggleDns() },
                        trailing = {
                            Switch(
                                checked = dnsEnabled,
                                onCheckedChange = { toggleDns() },
                                thumbContent = if (dnsEnabled) {
                                    {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(SwitchDefaults.IconSize)
                                        )
                                    }
                                } else null
                            )
                        }
                    )

                    // Row 2: System Adware Packages
                    SegmentedActionRow(
                        shape = RoundedCornerShape(6.dp),
                        icon = Icons.Rounded.Apps,
                        iconActive = disabledCount > 0,
                        title = "Iklan Bawaan HP",
                        subtitle = "$disabledCount dari ${packages.size} paket ${AdBlockCatalog.brandShortName()} dinonaktifkan",
                        onClick = {
                            refreshLocalState()
                            activeSheet = ActiveSheet.PACKAGES
                        },
                        trailing = {
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    )

                    // Row 3: Overlay Popup Scanner
                    val overlayActiveCount = overlays.count { it.allowed }
                    SegmentedActionRow(
                        shape = RoundedCornerShape(
                            topStart = 6.dp,
                            topEnd = 6.dp,
                            bottomStart = 24.dp,
                            bottomEnd = 24.dp
                        ),
                        icon = Icons.Rounded.LayersClear,
                        iconActive = overlaysScanned && overlayActiveCount == 0,
                        iconWarn = overlaysScanned && overlayActiveCount > 0,
                        title = "Biang Pop-Up Layar",
                        subtitle = when {
                            !overlaysScanned -> "Ketuk untuk cek aplikasi izin tampil di atas layar"
                            overlayActiveCount > 0 -> "$overlayActiveCount aplikasi punya izin overlay"
                            else -> "Bersih · Tidak ada pop-up mencurigakan"
                        },
                        onClick = {
                            activeSheet = ActiveSheet.OVERLAYS
                            if (!overlaysScanned && adbState.paired) {
                                runOverlayScan()
                            }
                        },
                        trailing = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (overlaysScanned) {
                                    Surface(
                                        shape = CircleShape,
                                        color = if (overlayActiveCount > 0) {
                                            MaterialTheme.colorScheme.tertiaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.secondaryContainer
                                        }
                                    ) {
                                        Text(
                                            text = if (overlayActiveCount > 0) "$overlayActiveCount" else "Aman",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = if (overlayActiveCount > 0) {
                                                MaterialTheme.colorScheme.onTertiaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSecondaryContainer
                                            },
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    )
                }
            }

            // Reassurance Card
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VerifiedUser,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Tanpa VPN berjalan di latar belakang & tidak boros baterai. Semua perubahan bisa dipulihkan kapan saja.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    // Modal Bottom Sheets
    when (activeSheet) {
        ActiveSheet.PAIR -> {
            ModalBottomSheet(
                onDismissRequest = { activeSheet = null },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp)
                        .padding(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "Setup Sekali Saja",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Pairing cukup lewat notifikasi. Tidak perlu PC, Shizuku, atau split-screen.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // Step card 1
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            StepLine("1", "Ketuk Mulai Pairing agar notifikasi siap.")
                            StepLine("2", "Buka Debug nirkabel → Pasangkan dengan kode, lalu ketik 6 angka di notifikasi.")
                        }
                    }

                    // Live clean notification status pill
                    if (pairState.phase != PairPhase.IDLE) {
                        val isError = pairState.phase == PairPhase.FAILED
                        val isSuccess = pairState.phase == PairPhase.SUCCESS
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = when {
                                isError -> MaterialTheme.colorScheme.errorContainer
                                isSuccess -> MaterialTheme.colorScheme.secondaryContainer
                                else -> MaterialTheme.colorScheme.primaryContainer
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (pairState.phase == PairPhase.SEARCHING || pairState.phase == PairPhase.PROCESSING) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp
                                    )
                                }
                                Text(
                                    text = pairState.message.ifBlank { "Menunggu kode pairing…" },
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = when {
                                        isError -> MaterialTheme.colorScheme.onErrorContainer
                                        isSuccess -> MaterialTheme.colorScheme.onSecondaryContainer
                                        else -> MaterialTheme.colorScheme.onPrimaryContainer
                                    }
                                )
                            }
                        }
                    }

                    Button(
                        onClick = { launchPairingNotification() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = CircleShape
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Mulai Pairing via Notifikasi",
                            fontWeight = FontWeight.Bold
                        )
                    }

                    FilledTonalButton(
                        onClick = { openDeveloperSettings() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = CircleShape
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = "Buka Opsi Pengembang", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        ActiveSheet.PACKAGES -> {
            ModalBottomSheet(
                onDismissRequest = { activeSheet = null },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 26.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column {
                        Text(
                            text = "Iklan Bawaan HP",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Hanya paket iklan resmi yang aman dinonaktifkan (tidak menyentuh launcher atau sistem inti).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 340.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(
                            items = packages,
                            key = { it.packageName }
                        ) { pkg ->
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = pkg.label,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = pkg.packageName,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = pkg.note,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = pkg.disabled,
                                        onCheckedChange = { checked ->
                                            toggleSinglePackage(pkg.packageName, checked)
                                        },
                                        enabled = !isBusy
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { runFullToggle(false) },
                            modifier = Modifier.weight(1f),
                            shape = CircleShape,
                            enabled = !isBusy
                        ) {
                            Text("Pulihkan semua")
                        }
                        Button(
                            onClick = {
                                if (!adbState.paired) {
                                    activeSheet = ActiveSheet.PAIR
                                } else {
                                    scope.launch {
                                        isBusy = true
                                        busyMessage = "Menonaktifkan semua paket…"
                                        val res = adb.applyFullProtection(packages.map { it.packageName })
                                        isBusy = false
                                        busyMessage = ""
                                        if (res.isSuccess) {
                                            dnsEnabled = true
                                            packages = packages.map { it.copy(disabled = true) }
                                            showMessage("Semua paket iklan dinonaktifkan")
                                        } else {
                                            showMessage(res.exceptionOrNull()?.message ?: "Gagal")
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = CircleShape,
                            enabled = !isBusy
                        ) {
                            Text("Blokir semua")
                        }
                    }
                }
            }
        }

        ActiveSheet.OVERLAYS -> {
            ModalBottomSheet(
                onDismissRequest = { activeSheet = null },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 26.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Biang Pop-Up Layar",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Aplikasi pihak ketiga yang punya izin muncul tiba-tiba di atas layar.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FilledTonalButton(
                            onClick = { runOverlayScan() },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            enabled = !isBusy
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Pindai ulang",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Scan", style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    if (overlays.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (overlaysScanned) {
                                    "Bersih! Tidak ditemukan aplikasi pihak ketiga dengan izin overlay."
                                } else {
                                    "Ketuk Scan untuk memeriksa aplikasi yang memegang izin tampil di atas layar."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(18.dp),
                                textAlign = TextAlign.Center
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(
                                items = overlays,
                                key = { it.packageName }
                            ) { app ->
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = app.label,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = app.packageName,
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Button(
                                            onClick = {
                                                scope.launch {
                                                    val targetAllow = !app.allowed
                                                    val res = adb.setOverlayAllowed(app.packageName, targetAllow)
                                                    if (res.isSuccess) {
                                                        overlays = overlays.map {
                                                            if (it.packageName == app.packageName) it.copy(allowed = targetAllow) else it
                                                        }
                                                        showMessage(
                                                            if (targetAllow) "Izin ${app.label} dikembalikan"
                                                            else "Overlay ${app.label} dimatikan"
                                                        )
                                                    } else {
                                                        showMessage(res.exceptionOrNull()?.message ?: "Gagal")
                                                    }
                                                }
                                            },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (app.allowed) {
                                                    MaterialTheme.colorScheme.errorContainer
                                                } else {
                                                    MaterialTheme.colorScheme.secondaryContainer
                                                },
                                                contentColor = if (app.allowed) {
                                                    MaterialTheme.colorScheme.onErrorContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onSecondaryContainer
                                                }
                                            ),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            shape = CircleShape
                                        ) {
                                            Text(
                                                text = if (app.allowed) "Matikan" else "Izinkan",
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        null -> Unit
    }
}

@Composable
private fun HeroProtectionButton(
    isProtected: Boolean,
    isBusy: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "pressScale"
    )

    val rotation by animateFloatAsState(
        targetValue = if (isProtected) 0f else -18f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "cookieRotation"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "heroHalo")
    val haloScale by infiniteTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.07f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isBusy) 900 else 2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "haloScale"
    )

    val primaryColor = MaterialTheme.colorScheme.primary
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val offBg = MaterialTheme.colorScheme.surfaceContainerHigh
    val offBorder = MaterialTheme.colorScheme.outlineVariant
    val offFg = MaterialTheme.colorScheme.onSurface

    Box(
        modifier = Modifier
            .size(204.dp)
            .scale(pressScale),
        contentAlignment = Alignment.Center
    ) {
        if (isProtected || isBusy) {
            Box(
                modifier = Modifier
                    .size(192.dp)
                    .scale(haloScale)
                    .clip(CircleShape)
                    .background(primaryColor.copy(alpha = 0.14f))
            )
        }

        Box(
            modifier = Modifier
                .size(172.dp)
                .clip(CircleShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = !isBusy,
                    onClick = onClick
                ),
            contentAlignment = Alignment.Center
        ) {
            if (isProtected) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .rotate(rotation)
                ) {
                    val path = buildScallopedCookiePath(
                        cx = size.width / 2f,
                        cy = size.height / 2f,
                        outerRadius = size.minDimension * 0.485f,
                        innerRadius = size.minDimension * 0.425f,
                        lobes = 12
                    )
                    drawPath(path = path, color = primaryColor)
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(152.dp)
                        .clip(RoundedCornerShape(44.dp))
                        .background(offBg)
                        .border(1.5.dp, offBorder, RoundedCornerShape(44.dp))
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        color = if (isProtected) primaryContainer else primaryColor,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(38.dp)
                    )
                } else {
                    Icon(
                        imageVector = if (isProtected) Icons.Rounded.VerifiedUser else Icons.Rounded.PowerSettingsNew,
                        contentDescription = null,
                        tint = if (isProtected) primaryContainer else offFg,
                        modifier = Modifier.size(44.dp)
                    )
                }
                Text(
                    text = when {
                        isBusy -> "Memproses…"
                        isProtected -> "Aktif"
                        else -> "Aktifkan"
                    },
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (isProtected) onPrimary else offFg
                )
            }
        }
    }
}

private fun buildScallopedCookiePath(
    cx: Float,
    cy: Float,
    outerRadius: Float,
    innerRadius: Float,
    lobes: Int
): Path {
    val path = Path()
    val steps = lobes * 16
    for (i in 0..steps) {
        val angle = (2.0 * PI * i) / steps
        val wave = (cos(angle * lobes) + 1.0) * 0.5
        val r = innerRadius + (outerRadius - innerRadius) * wave.toFloat()
        val x = cx + r * cos(angle).toFloat()
        val y = cy + r * sin(angle).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    return path
}

@Composable
private fun StatusPill(label: String, active: Boolean) {
    Surface(
        shape = CircleShape,
        color = if (active) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        }
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (active) {
                MaterialTheme.colorScheme.onSecondaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun SegmentedActionRow(
    shape: Shape,
    icon: ImageVector,
    iconActive: Boolean,
    iconWarn: Boolean = false,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit
) {
    val iconBg = when {
        iconWarn -> MaterialTheme.colorScheme.tertiaryContainer
        iconActive -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val iconFg = when {
        iconWarn -> MaterialTheme.colorScheme.onTertiaryContainer
        iconActive -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }

    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(iconBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconFg,
                    modifier = Modifier.size(21.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            trailing()
        }
    }
}

@Composable
private fun StepLine(number: String, text: String) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = number,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}
