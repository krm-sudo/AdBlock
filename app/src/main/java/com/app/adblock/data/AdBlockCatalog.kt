package com.app.adblock.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build

enum class DeviceBrand {
    TECNO,
    XIAOMI,
    OTHER
}

data class AdwarePackageInfo(
    val packageName: String,
    val label: String,
    val note: String,
    val installed: Boolean = false,
    val disabled: Boolean = false
)

data class OverlayAppInfo(
    val packageName: String,
    val label: String,
    val allowed: Boolean = true
)

object AdBlockCatalog {

    const val PRIVATE_DNS_HOST = "dns.adguard-dns.com"

    private val TECNO_PACKAGES = listOf(
        AdwarePackageInfo(
            packageName = "com.transsion.phoenix",
            label = "Phoenix Browser",
            note = "Sering kirim notif berita & pop-up iklan"
        ),
        AdwarePackageInfo(
            packageName = "com.transsion.palmstore",
            label = "Palm Store",
            note = "Rekomendasi aplikasi & notif promo"
        ),
        AdwarePackageInfo(
            packageName = "com.afmobi.palmstore",
            label = "Palm Store Service",
            note = "Layanan latar toko bawaan Tecno"
        ),
        AdwarePackageInfo(
            packageName = "com.transsion.ahagames",
            label = "AHA Games",
            note = "Pop-up game & banner iklan HiOS"
        ),
        AdwarePackageInfo(
            packageName = "com.ahagames.android",
            label = "AHA Games Engine",
            note = "Modul promosi game bawaan"
        )
    )

    private val XIAOMI_PACKAGES = listOf(
        AdwarePackageInfo(
            packageName = "com.miui.msa.global",
            label = "MSA (MIUI System Ads)",
            note = "Mesin utama iklan bawaan MIUI"
        ),
        AdwarePackageInfo(
            packageName = "com.miui.analytics",
            label = "MIUI Analytics",
            note = "Pelacak iklan & rekomendasi sistem"
        ),
        AdwarePackageInfo(
            packageName = "com.xiaomi.mipicks",
            label = "GetApps",
            note = "Notifikasi promo & iklan aplikasi"
        ),
        AdwarePackageInfo(
            packageName = "com.xiaomi.glgm",
            label = "Games (Xiaomi)",
            note = "Banner iklan di folder & game"
        ),
        AdwarePackageInfo(
            packageName = "com.miui.hybrid",
            label = "Quick Apps",
            note = "Layanan aplikasi instan beriklan"
        ),
        AdwarePackageInfo(
            packageName = "com.miui.hybrid.accessory",
            label = "Quick Apps Accessory",
            note = "Pendukung layanan Quick Apps"
        )
    )

    fun detectBrand(): DeviceBrand {
        val mfr = Build.MANUFACTURER.lowercase()
        val brand = Build.BRAND.lowercase()
        return when {
            mfr.contains("tecno") || mfr.contains("transsion") || mfr.contains("infinix") || mfr.contains("itel") ||
                brand.contains("tecno") || brand.contains("infinix") || brand.contains("itel") -> DeviceBrand.TECNO
            mfr.contains("xiaomi") || mfr.contains("redmi") || mfr.contains("poco") ||
                brand.contains("xiaomi") || brand.contains("redmi") || brand.contains("poco") -> DeviceBrand.XIAOMI
            else -> DeviceBrand.OTHER
        }
    }

    fun deviceSubtitle(): String {
        val brandLabel = when (detectBrand()) {
            DeviceBrand.TECNO -> "Tecno · HiOS"
            DeviceBrand.XIAOMI -> "Redmi · MIUI"
            DeviceBrand.OTHER -> Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        }
        return "$brandLabel · Android ${Build.VERSION.RELEASE}"
    }

    fun brandShortName(): String = when (detectBrand()) {
        DeviceBrand.TECNO -> "Tecno"
        DeviceBrand.XIAOMI -> "Redmi"
        DeviceBrand.OTHER -> "Android"
    }

    fun baseCandidates(): List<AdwarePackageInfo> = when (detectBrand()) {
        DeviceBrand.TECNO -> TECNO_PACKAGES
        DeviceBrand.XIAOMI -> XIAOMI_PACKAGES
        DeviceBrand.OTHER -> TECNO_PACKAGES + XIAOMI_PACKAGES
    }

    fun inspectPackages(context: Context, disabledSnapshot: Set<String> = emptySet()): List<AdwarePackageInfo> {
        val pm = context.packageManager
        val list = baseCandidates().map { pkg ->
            val activeInfo = runCatching { pm.getApplicationInfo(pkg.packageName, 0) }.getOrNull()
            @Suppress("DEPRECATION")
            val anyInfo = activeInfo ?: runCatching {
                pm.getApplicationInfo(pkg.packageName, PackageManager.MATCH_UNINSTALLED_PACKAGES)
            }.getOrNull()
            val present = anyInfo != null
            val isSuspended = activeInfo != null && (activeInfo.flags and ApplicationInfo.FLAG_SUSPENDED) != 0
            val blocked = disabledSnapshot.contains(pkg.packageName) ||
                (activeInfo != null && (!activeInfo.enabled || isSuspended)) ||
                (activeInfo == null && anyInfo != null)
            pkg.copy(installed = present, disabled = blocked)
        }
        // Show packages present on this device (active, disabled, or uninstalled for user 0)
        val presentOnly = list.filter { it.installed }
        return if (presentOnly.isNotEmpty()) presentOnly else list
    }

    fun resolveAppLabel(context: Context, packageName: String): String {
        val pm = context.packageManager
        return runCatching {
            val info = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(info).toString()
        }.getOrDefault(packageName)
    }

    fun isUserInstalledApp(context: Context, packageName: String): Boolean {
        if (packageName == context.packageName) return false
        return runCatching {
            val info = context.packageManager.getApplicationInfo(packageName, 0)
            (info.flags and ApplicationInfo.FLAG_SYSTEM) == 0
        }.getOrDefault(false)
    }
}
