package com.app.adblock.adb

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.app.adblock.data.AdBlockCatalog
import com.app.adblock.data.OverlayAppInfo
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

data class AdbState(
    val paired: Boolean = false,
    val busy: Boolean = false,
    val statusText: String = "Belum terhubung"
)

data class DiscoveredEndpoint(
    val host: String,
    val port: Int
)

/**
 * Reuses DropX's proven Wireless ADB stack:
 * - libadb-android 3.1.1 + Conscrypt TLS 1.3 (no BouncyCastle)
 * - Pure-Kotlin RFC 5280 self-signed X.509 v3 DER certificate builder
 * - Short "shell:" stream (6 bytes) to avoid 104-byte BufferOverflowException (Issue #26)
 * - NO background daemon: executes permanent commands directly and disconnects cleanly
 */
class AdBlockAdbManager private constructor(
    private val appContext: Context
) : AbsAdbConnectionManager() {

    private val prefs = appContext.getSharedPreferences("adblock_adb_prefs", Context.MODE_PRIVATE)
    private var cachedPrivateKey: PrivateKey? = null
    private var cachedCertificate: Certificate? = null

    private val _state = MutableStateFlow(
        AdbState(
            paired = prefs.getBoolean(KEY_PAIRED, false),
            statusText = if (prefs.getBoolean(KEY_PAIRED, false)) "ADB Siap" else "Belum terhubung"
        )
    )
    val state: StateFlow<AdbState> = _state.asStateFlow()

    init {
        setApi(Build.VERSION.SDK_INT)
    }

    override fun getPrivateKey(): PrivateKey = ensureKeys().first

    override fun getCertificate(): Certificate = ensureKeys().second

    override fun getDeviceName(): String = "AdBlock"

    @Synchronized
    private fun ensureKeys(): Pair<PrivateKey, Certificate> {
        val pk = cachedPrivateKey
        val ct = cachedCertificate
        if (pk != null && ct != null) return pk to ct

        val keyFile = File(appContext.filesDir, "adblock_adb_private.pk8")
        val certFile = File(appContext.filesDir, "adblock_adb_cert.der")

        if (keyFile.exists() && certFile.exists()) {
            val loaded = runCatching {
                val kf = KeyFactory.getInstance("RSA")
                val priv = kf.generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
                val cf = CertificateFactory.getInstance("X.509")
                val cert = cf.generateCertificate(certFile.inputStream())
                priv to cert
            }.getOrNull()
            if (loaded != null) {
                cachedPrivateKey = loaded.first
                cachedCertificate = loaded.second
                return loaded
            }
        }

        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val kp = kpg.generateKeyPair()

        val certDer = buildSelfSignedX509Der(kp, commonName = "AdBlock")
        val cf = CertificateFactory.getInstance("X.509")
        val cert = cf.generateCertificate(ByteArrayInputStream(certDer))

        keyFile.writeBytes(kp.private.encoded)
        certFile.writeBytes(certDer)
        cachedPrivateKey = kp.private
        cachedCertificate = cert
        return kp.private to cert
    }

    private fun buildSelfSignedX509Der(keyPair: KeyPair, commonName: String): ByteArray {
        val nowMs = System.currentTimeMillis()
        val notBefore = Date(nowMs - 86_400_000L)
        val notAfter = Date(nowMs + 10L * 365L * 86_400_000L)

        val sha256WithRsaAlgId = derSequence(
            byteArrayOf(
                0x06, 0x09,
                0x2A, 0x86.toByte(), 0x48, 0x86.toByte(), 0xF7.toByte(), 0x0D, 0x01, 0x01, 0x0B,
                0x05, 0x00
            )
        )
        val versionV3 = derExplicitTag(0, derInteger(BigInteger.valueOf(2)))
        val serial = derInteger(BigInteger.valueOf(nowMs and 0x7FFF_FFFF_FFFF_FFFFL))

        val cnBytes = commonName.toByteArray(Charsets.UTF_8)
        val cnAttr = derSequence(
            byteArrayOf(0x06, 0x03, 0x55, 0x04, 0x03) + derTag(0x0C, cnBytes)
        )
        val name = derSequence(derTag(0x31, cnAttr))
        val validity = derSequence(derTime(notBefore) + derTime(notAfter))
        val spki = keyPair.public.encoded

        val tbsCert = derSequence(
            versionV3 + serial + sha256WithRsaAlgId + name + validity + name + spki
        )

        val sig = Signature.getInstance("SHA256withRSA")
        sig.initSign(keyPair.private)
        sig.update(tbsCert)
        val sigBytes = sig.sign()
        val sigBitString = derTag(0x03, byteArrayOf(0x00) + sigBytes)

        return derSequence(tbsCert + sha256WithRsaAlgId + sigBitString)
    }

    private fun derSequence(content: ByteArray): ByteArray = derTag(0x30, content)
    private fun derExplicitTag(tagNumber: Int, content: ByteArray): ByteArray = derTag(0xA0 or tagNumber, content)
    private fun derInteger(value: BigInteger): ByteArray = derTag(0x02, value.toByteArray())

    private fun derTime(date: Date): ByteArray {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US).apply { time = date }
        val year = cal.get(Calendar.YEAR)
        return if (year in 1950..2049) {
            val fmt = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            derTag(0x17, fmt.format(date).toByteArray(Charsets.US_ASCII))
        } else {
            val fmt = SimpleDateFormat("yyyyMMddHHmmss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            derTag(0x18, fmt.format(date).toByteArray(Charsets.US_ASCII))
        }
    }

    private fun derTag(tag: Int, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(content.size + 6)
        out.write(tag)
        val len = content.size
        when {
            len < 0x80 -> out.write(len)
            len <= 0xFF -> {
                out.write(0x81)
                out.write(len)
            }
            len <= 0xFFFF -> {
                out.write(0x82)
                out.write((len shr 8) and 0xFF)
                out.write(len and 0xFF)
            }
            else -> {
                out.write(0x83)
                out.write((len shr 16) and 0xFF)
                out.write((len shr 8) and 0xFF)
                out.write(len and 0xFF)
            }
        }
        out.write(content)
        return out.toByteArray()
    }

    suspend fun pairDevice(
        pairPort: Int,
        pairingCode: String,
        pairHost: String = "127.0.0.1"
    ): Result<Unit> = withContext(Dispatchers.IO) {
        _state.value = _state.value.copy(busy = true, statusText = "Sedang memproses…")
        try {
            val hostsToTry = listOf(pairHost, "127.0.0.1").distinct().filter { it.isNotBlank() }
            var pairedOk = false
            for (h in hostsToTry) {
                try {
                    if (pair(h, pairPort, pairingCode.trim())) {
                        pairedOk = true
                        break
                    }
                } catch (t: Throwable) {
                    Log.w("AdBlockAdb", "pair($h:$pairPort) failed", t)
                }
            }
            if (!pairedOk) {
                _state.value = _state.value.copy(busy = false, statusText = "Kode salah atau waktu habis")
                return@withContext Result.failure(IllegalStateException("Kode pairing tidak cocok"))
            }

            prefs.edit().putBoolean(KEY_PAIRED, true).apply()
            _state.value = AdbState(paired = true, busy = false, statusText = "Berhasil terhubung")
            delay(650L)
            Result.success(Unit)
        } catch (t: Throwable) {
            Log.w("AdBlockAdb", "pairDevice error", t)
            _state.value = _state.value.copy(busy = false, statusText = "Gagal menghubungkan")
            Result.failure(t)
        }
    }

    fun closeSession() {
        runCatching { disconnect() }
    }

    private suspend fun ensureConnected(forceReconnect: Boolean = false): Result<Unit> = withContext(Dispatchers.IO) {
        if (!forceReconnect && isConnected) {
            return@withContext Result.success(Unit)
        }
        // 1. Try native TLS auto-discovery first
        val autoOk = try {
            runCatching { disconnect() }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                connectTls(appContext, 5000L)
            } else {
                autoConnect(appContext, 5000L)
            }
        } catch (t: Throwable) {
            Log.w("AdBlockAdb", "connectTls failed", t)
            false
        }
        if (autoOk) return@withContext Result.success(Unit)

        // 2. Fallback: manual NSD discovery + saved port
        val endpoint = discoverConnectEndpoint(3500L)
        val targetPort = endpoint?.port ?: prefs.getInt(KEY_LAST_PORT, 0)
        val targetHost = endpoint?.host ?: prefs.getString(KEY_LAST_HOST, "127.0.0.1") ?: "127.0.0.1"
        if (targetPort <= 0) {
            return@withContext Result.failure(
                IllegalStateException("Aktifkan Debug nirkabel dulu ya")
            )
        }

        val hosts = listOf(targetHost, "127.0.0.1").distinct().filter { it.isNotBlank() }
        for (h in hosts) {
            runCatching { disconnect() }
            try {
                if (connect(h, targetPort)) {
                    prefs.edit()
                        .putInt(KEY_LAST_PORT, targetPort)
                        .putString(KEY_LAST_HOST, h)
                        .apply()
                    return@withContext Result.success(Unit)
                }
            } catch (t: Throwable) {
                Log.w("AdBlockAdb", "connect($h:$targetPort) failed", t)
            }
        }
        Result.failure(IllegalStateException("Gagal tersambung ke Debug nirkabel"))
    }

    suspend fun runShell(commands: List<String>): Result<String> = withContext(Dispatchers.IO) {
        val marker = "__ADBLOCK_DONE__"
        val script = buildString {
            append("stty -echo 2>/dev/null\n")
            commands.forEach { cmd ->
                append(cmd.trim())
                append('\n')
            }
            append("echo \"__ADBLOCK\"\"_DONE__\"\n")
            append("exit\n")
        }

        // Reuse existing ADB connection so Android doesn't spam "Wireless debugging connected" on every toggle.
        // If the cached socket went stale, transparently reconnect once.
        for (attempt in 1..2) {
            val conn = ensureConnected(forceReconnect = (attempt == 2))
            if (conn.isFailure) {
                return@withContext Result.failure(conn.exceptionOrNull() ?: IllegalStateException("Gagal terhubung"))
            }

            var stream: io.github.muntashirakon.adb.AdbStream? = null
            try {
                stream = openStream("shell:")
                val out = stream.openOutputStream()
                out.write(script.toByteArray(Charsets.UTF_8))
                out.flush()

                val inp = stream.openInputStream()
                val buf = ByteArray(4096)
                val collected = StringBuilder()
                val deadline = System.currentTimeMillis() + 8000L

                while (System.currentTimeMillis() < deadline) {
                    val avail = runCatching { inp.available() }.getOrDefault(0)
                    if (avail > 0) {
                        val read = inp.read(buf, 0, minOf(avail, buf.size))
                        if (read <= 0) break
                        collected.append(String(buf, 0, read, Charsets.UTF_8))
                        if (collected.contains(marker)) break
                    } else {
                        delay(60L)
                    }
                }

                val clean = collected.toString().substringBefore(marker).trim()
                return@withContext Result.success(clean)
            } catch (t: Throwable) {
                Log.w("AdBlockAdb", "runShell attempt $attempt failed", t)
                runCatching { disconnect() }
                if (attempt == 2) {
                    return@withContext Result.failure(IllegalStateException("Gagal menjalankan perintah ADB"))
                }
            } finally {
                runCatching { stream?.close() }
            }
        }
        Result.failure(IllegalStateException("Gagal menjalankan perintah ADB"))
    }

    fun isDeveloperOptionsEnabled(): Boolean {
        return runCatching {
            Settings.Global.getInt(
                appContext.contentResolver,
                Settings.Global.DEVELOPMENT_SETTINGS_ENABLED,
                0
            ) == 1
        }.getOrDefault(false)
    }

    fun isWirelessDebuggingEnabled(): Boolean {
        return runCatching {
            Settings.Global.getInt(
                appContext.contentResolver,
                "adb_wifi_enabled",
                0
            ) == 1
        }.getOrDefault(false)
    }

    fun isPrivateDnsActive(): Boolean {
        return runCatching {
            val mode = Settings.Global.getString(appContext.contentResolver, "private_dns_mode")
            val host = Settings.Global.getString(appContext.contentResolver, "private_dns_specifier")
            mode == "hostname" && host == AdBlockCatalog.PRIVATE_DNS_HOST
        }.getOrDefault(false)
    }

    suspend fun setPrivateDns(enabled: Boolean): Result<Unit> {
        val cmds = if (enabled) {
            listOf(
                "settings put global private_dns_mode hostname",
                "settings put global private_dns_specifier ${AdBlockCatalog.PRIVATE_DNS_HOST}"
            )
        } else {
            listOf(
                "settings put global private_dns_mode opportunistic",
                "settings delete global private_dns_specifier"
            )
        }
        return runShell(cmds).map { Unit }
    }

    private fun buildBlockCommand(pkg: String): String {
        // 3-tier blocker:
        // 1. pm disable-user --user 0
        // 2. pm uninstall -k --user 0 (reversible via install-existing)
        // 3. pm suspend --user 0 + appops background block (works on MIUI 14 / HyperOS protected packages like com.miui.analytics)
        return "((pm disable-user --user 0 $pkg 2>&1 | grep -qi 'disabled') || " +
            "(pm uninstall -k --user 0 $pkg 2>&1 | grep -qi 'Success') || " +
            "((pm suspend --user 0 $pkg 2>&1 | grep -qi 'true') && { " +
            "cmd appops set $pkg RUN_IN_BACKGROUND ignore >/dev/null 2>&1; " +
            "cmd appops set $pkg RUN_ANY_IN_BACKGROUND ignore >/dev/null 2>&1; true; })) && " +
            "echo \"__O\"\"K__\" || echo \"__FA\"\"IL__\""
    }

    private fun buildRestoreCommand(pkg: String): String {
        return "cmd package install-existing $pkg >/dev/null 2>&1; " +
            "pm unsuspend --user 0 $pkg >/dev/null 2>&1; " +
            "pm enable $pkg >/dev/null 2>&1; " +
            "cmd appops set $pkg RUN_IN_BACKGROUND allow >/dev/null 2>&1; " +
            "cmd appops set $pkg RUN_ANY_IN_BACKGROUND allow >/dev/null 2>&1; " +
            "echo \"__O\"\"K__\""
    }

    suspend fun setPackageDisabled(packageName: String, disabled: Boolean): Result<Unit> {
        val cmd = if (disabled) buildBlockCommand(packageName) else buildRestoreCommand(packageName)
        return runShell(listOf(cmd)).mapCatching { out ->
            if (!out.contains("__OK__")) {
                throw IllegalStateException("Sistem mengunci paket ini")
            }
        }
    }

    suspend fun applyFullProtection(packages: List<String>): Result<Unit> {
        val cmds = mutableListOf(
            "settings put global private_dns_mode hostname",
            "settings put global private_dns_specifier ${AdBlockCatalog.PRIVATE_DNS_HOST}"
        )
        packages.forEach { pkg ->
            cmds.add(buildBlockCommand(pkg))
        }
        return runShell(cmds).map { Unit }
    }

    suspend fun restoreAll(packages: List<String>): Result<Unit> {
        val cmds = mutableListOf(
            "settings put global private_dns_mode opportunistic",
            "settings delete global private_dns_specifier"
        )
        packages.forEach { pkg ->
            cmds.add(buildRestoreCommand(pkg))
        }
        return runShell(cmds).map { Unit }
    }

    suspend fun scanOverlayApps(): Result<List<OverlayAppInfo>> = withContext(Dispatchers.IO) {
        val res = runShell(listOf("cmd appops query-op SYSTEM_ALERT_WINDOW allow"))
        res.map { output ->
            output.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.contains(" ") && it.contains(".") }
                .distinct()
                .filter { AdBlockCatalog.isUserInstalledApp(appContext, it) }
                .map { pkg ->
                    OverlayAppInfo(
                        packageName = pkg,
                        label = AdBlockCatalog.resolveAppLabel(appContext, pkg),
                        allowed = true
                    )
                }
                .sortedBy { it.label.lowercase() }
                .toList()
        }
    }

    suspend fun setOverlayAllowed(packageName: String, allowed: Boolean): Result<Unit> {
        val mode = if (allowed) "allow" else "ignore"
        return runShell(listOf("cmd appops set $packageName SYSTEM_ALERT_WINDOW $mode")).map { Unit }
    }

    fun markPaired(paired: Boolean) {
        prefs.edit().putBoolean(KEY_PAIRED, paired).apply()
        _state.value = AdbState(
            paired = paired,
            busy = false,
            statusText = if (paired) "ADB Siap" else "Belum terhubung"
        )
    }

    private suspend fun discoverConnectEndpoint(timeoutMs: Long): DiscoveredEndpoint? =
        withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                val nsd = appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
                if (nsd == null) {
                    cont.resume(null)
                    return@suspendCancellableCoroutine
                }
                val done = AtomicBoolean(false)
                lateinit var discoveryListener: NsdManager.DiscoveryListener

                fun finish(endpoint: DiscoveredEndpoint?) {
                    if (done.compareAndSet(false, true)) {
                        runCatching { nsd.stopServiceDiscovery(discoveryListener) }
                        if (cont.isActive) cont.resume(endpoint)
                    }
                }

                discoveryListener = object : NsdManager.DiscoveryListener {
                    override fun onDiscoveryStarted(regType: String) {}
                    override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = finish(null)
                    override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
                    override fun onDiscoveryStopped(serviceType: String) {}
                    override fun onServiceLost(serviceInfo: NsdServiceInfo) {}
                    override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                        @Suppress("DEPRECATION")
                        nsd.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(si: NsdServiceInfo, errorCode: Int) {}
                            override fun onServiceResolved(si: NsdServiceInfo) {
                                if (si.port > 0) {
                                    @Suppress("DEPRECATION")
                                    val hostAddr = si.host?.hostAddress ?: "127.0.0.1"
                                    finish(DiscoveredEndpoint(host = hostAddr, port = si.port))
                                }
                            }
                        })
                    }
                }

                try {
                    nsd.discoverServices("_adb-tls-connect._tcp.", NsdManager.PROTOCOL_DNS_SD, discoveryListener)
                } catch (_: Throwable) {
                    finish(null)
                }

                cont.invokeOnCancellation {
                    if (done.compareAndSet(false, true)) {
                        runCatching { nsd.stopServiceDiscovery(discoveryListener) }
                    }
                }
            }
        }

    companion object {
        private const val KEY_PAIRED = "adb_paired"
        private const val KEY_LAST_PORT = "adb_last_port"
        private const val KEY_LAST_HOST = "adb_last_host"

        @Volatile
        private var instance: AdBlockAdbManager? = null

        fun getInstance(context: Context): AdBlockAdbManager {
            return instance ?: synchronized(this) {
                instance ?: AdBlockAdbManager(context.applicationContext).also { instance = it }
            }
        }
    }
}
