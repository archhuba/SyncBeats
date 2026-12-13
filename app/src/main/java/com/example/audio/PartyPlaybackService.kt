package com.example.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R

class PartyPlaybackService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val partyName = intent?.getStringExtra(EXTRA_PARTY_NAME) ?: "TrailSync Party"
        val trackTitle = intent?.getStringExtra(EXTRA_TRACK_TITLE) ?: "Ready to sync headphones"
        val roleLabel = intent?.getStringExtra(EXTRA_ROLE_LABEL) ?: "Offline LAN"

        ensureChannel()
        val notification = buildNotification(partyName, trackTitle, roleLabel)

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }
        return START_STICKY
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(
        partyName: String,
        trackTitle: String,
        roleLabel: String
    ): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("$partyName • $roleLabel")
            .setContentText(trackTitle)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(pendingIntent)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "trailsync_playback_channel"
        private const val NOTIFICATION_ID = 4561
        private const val ACTION_START = "com.example.action.START_PARTY_SERVICE"
        private const val ACTION_STOP = "com.example.action.STOP_PARTY_SERVICE"
        private const val EXTRA_PARTY_NAME = "extra_party_name"
        private const val EXTRA_TRACK_TITLE = "extra_track_title"
        private const val EXTRA_ROLE_LABEL = "extra_role_label"

        fun startOrUpdate(
            context: Context,
            partyName: String,
            trackTitle: String,
            roleLabel: String
        ) {
            runCatching {
                val intent = Intent(context, PartyPlaybackService::class.java).apply {
                    action = ACTION_START
                    putExtra(EXTRA_PARTY_NAME, partyName)
                    putExtra(EXTRA_TRACK_TITLE, trackTitle)
                    putExtra(EXTRA_ROLE_LABEL, roleLabel)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stop(context: Context) {
            runCatching {
                val intent = Intent(context, PartyPlaybackService::class.java).apply {
                    action = ACTION_STOP
                }
                context.startService(intent)
            }
        }
    }
}
