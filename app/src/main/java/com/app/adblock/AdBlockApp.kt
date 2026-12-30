package com.app.adblock

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager

class AdBlockApp : Application() {

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val pairChannel = NotificationChannel(
            CHANNEL_PAIR,
            "Pairing AdBlock",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Notifikasi untuk memasukkan kode pairing sekali saja"
            setShowBadge(false)
        }
        nm.createNotificationChannel(pairChannel)
    }

    companion object {
        const val CHANNEL_PAIR = "adblock_pair_channel"
    }
}
