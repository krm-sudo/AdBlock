package com.app.adblock.adb

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import com.app.adblock.AdBlockApp
import com.app.adblock.MainActivity
import com.app.adblock.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class PairPhase {
    IDLE,
    SEARCHING,
    READY_FOR_CODE,
    PROCESSING,
    SUCCESS,
    FAILED
}

data class PairUiState(
    val phase: PairPhase = PairPhase.IDLE,
    val message: String = ""
)

/**
 * Simple, jargon-free notification pairing service inspired by DropX.
 * Only 4 clear user-facing messages: Menunggu kode -> Masukkan kode -> Sedang memproses -> Berhasil / Gagal.
 */
class AdbPairService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var nsdManager: NsdManager? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var discoveredPort: Int = 0
    private var discoveredHost: String = "127.0.0.1"

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopDiscovery()
                _state.value = PairUiState(PairPhase.IDLE, "")
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_SUBMIT_CODE -> {
                val results = RemoteInput.getResultsFromIntent(intent)
                val code = results?.getCharSequence(KEY_PAIR_CODE)?.toString()?.filter { it.isDigit() }.orEmpty()
                val port = intent.getIntExtra(EXTRA_PORT, discoveredPort)
                val host = intent.getStringExtra(EXTRA_HOST) ?: discoveredHost

                if (code.length != 6 || port <= 0) {
                    updateNotification(
                        title = "Kode harus 6 digit",
                        text = "Cek angka pairing di layar lalu kirim ulang.",
                        showInput = true,
                        ongoing = true
                    )
                    return START_NOT_STICKY
                }

                // Clear, simple "Processing" state
                _state.value = PairUiState(PairPhase.PROCESSING, "Sedang memproses…")
                updateNotification(
                    title = "Sedang memproses…",
                    text = "Menghubungkan HP ke AdBlock.",
                    showInput = false,
                    ongoing = true
                )

                scope.launch {
                    val adb = AdBlockAdbManager.getInstance(applicationContext)
                    val res = adb.pairDevice(port, code, host)
                    if (res.isSuccess) {
                        _state.value = PairUiState(PairPhase.SUCCESS, "Berhasil! AdBlock siap digunakan.")
                        updateNotification(
                            title = "Berhasil!",
                            text = "AdBlock sudah terhubung. Ketuk untuk kembali.",
                            showInput = false,
                            ongoing = false
                        )
                    } else {
                        _state.value = PairUiState(PairPhase.FAILED, "Gagal menghubungkan. Coba lagi ya.")
                        updateNotification(
                            title = "Gagal",
                            text = "Kode salah atau waktu habis. Coba ulangi lagi.",
                            showInput = false,
                            ongoing = false
                        )
                    }
                    stopDiscovery()
                    stopForeground(STOP_FOREGROUND_DETACH)
                    stopSelf()
                }
                return START_NOT_STICKY
            }

            else -> {
                _state.value = PairUiState(PairPhase.SEARCHING, "Buka Debug nirkabel → Pasangkan dengan kode.")
                startAsForeground(
                    buildNotification(
                        title = "Menunggu kode pairing",
                        text = "Buka Debug nirkabel → Pasangkan dengan kode.",
                        showInput = false,
                        ongoing = true
                    )
                )
                startDiscovery()
            }
        }
        return START_NOT_STICKY
    }

    private fun startAsForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startDiscovery() {
        stopDiscovery()
        val nsd = getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        nsdManager = nsd

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                _state.value = PairUiState(PairPhase.FAILED, "Gagal mencari. Pastikan Debug nirkabel aktif.")
                updateNotification(
                    title = "Gagal",
                    text = "Pastikan Debug nirkabel sudah menyala.",
                    showInput = false,
                    ongoing = false
                )
                stopSelf()
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {}
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                @Suppress("DEPRECATION")
                nsd.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(si: NsdServiceInfo, errorCode: Int) {}
                    override fun onServiceResolved(si: NsdServiceInfo) {
                        if (si.port > 0) {
                            discoveredPort = si.port
                            @Suppress("DEPRECATION")
                            discoveredHost = si.host?.hostAddress ?: "127.0.0.1"
                            _state.value = PairUiState(
                                PairPhase.READY_FOR_CODE,
                                "Masukkan 6 digit kode di notifikasi."
                            )
                            updateNotification(
                                title = "Masukkan kode pairing",
                                text = "Ketik 6 digit angka yang muncul di layar.",
                                showInput = true,
                                ongoing = true
                            )
                        }
                    }
                })
            }
        }
        discoveryListener = listener
        runCatching {
            nsd.discoverServices("_adb-tls-pairing._tcp.", NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    private fun stopDiscovery() {
        val listener = discoveryListener
        if (listener != null) {
            runCatching { nsdManager?.stopServiceDiscovery(listener) }
            discoveryListener = null
        }
    }

    private fun updateNotification(title: String, text: String, showInput: Boolean, ongoing: Boolean) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.notify(NOTIFICATION_ID, buildNotification(title, text, showInput, ongoing))
    }

    private fun buildNotification(
        title: String,
        text: String,
        showInput: Boolean,
        ongoing: Boolean
    ): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, AdBlockApp.CHANNEL_PAIR)
            .setSmallIcon(R.drawable.ic_notif_shield)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openIntent)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)

        if (showInput) {
            val remoteInput = RemoteInput.Builder(KEY_PAIR_CODE)
                .setLabel("6 digit kode")
                .build()
            val replyIntent = Intent(this, AdbPairService::class.java).apply {
                action = ACTION_SUBMIT_CODE
                putExtra(EXTRA_PORT, discoveredPort)
                putExtra(EXTRA_HOST, discoveredHost)
            }
            val replyFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val replyPending = PendingIntent.getService(this, 12, replyIntent, replyFlags)
            val replyAction = NotificationCompat.Action.Builder(
                R.drawable.ic_notif_shield,
                "Kirim Kode",
                replyPending
            ).addRemoteInput(remoteInput).build()
            builder.addAction(replyAction)
        }

        if (ongoing) {
            val stopPending = PendingIntent.getService(
                this,
                11,
                Intent(this, AdbPairService::class.java).apply { action = ACTION_STOP },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(R.drawable.ic_notif_shield, "Batal", stopPending)
        }

        return builder.build()
    }

    override fun onDestroy() {
        stopDiscovery()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val NOTIFICATION_ID = 5201
        const val ACTION_START = "com.app.adblock.action.PAIR_START"
        const val ACTION_STOP = "com.app.adblock.action.PAIR_STOP"
        const val ACTION_SUBMIT_CODE = "com.app.adblock.action.PAIR_SUBMIT"
        const val KEY_PAIR_CODE = "adblock_pair_code"
        const val EXTRA_PORT = "extra_port"
        const val EXTRA_HOST = "extra_host"

        private val _state = MutableStateFlow(PairUiState())
        val state: StateFlow<PairUiState> = _state.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, AdbPairService::class.java).apply { action = ACTION_START }
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, AdbPairService::class.java).apply { action = ACTION_STOP }
            context.startService(intent)
        }

        fun clearResult() {
            if (_state.value.phase == PairPhase.SUCCESS || _state.value.phase == PairPhase.FAILED) {
                _state.value = PairUiState()
            }
        }
    }
}
