/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.mozilla.fenix.HomeActivity
import org.mozilla.fenix.R
import org.mozilla.fenix.ext.components

/**
 * Manages user Interests for personalized homepage topic pills and optional digest notifications.
 */
object ZenoInterests {
    private const val WORK_NAME = "zeno_interests_digest"
    private const val CHANNEL_ID = "zeno_interests_channel"
    private const val NOTIFICATION_ID = 7401

    val suggestedTopics =
        listOf(
            "AI & ML",
            "Design",
            "Privacy & Security",
            "Gaming",
            "Finance",
            "World News",
            "Movies & Music",
            "Space",
            "Sports",
        )

    /** Returns the saved list of interest topics. */
    fun getTopics(context: Context): List<String> {
        val raw = context.components.settings.zenoInterestsJson
        return parseTopics(raw)
    }

    internal fun parseTopics(raw: String): List<String> =
        runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val value = array.optString(i).trim()
                    if (value.isNotEmpty() && !contains(value)) add(value)
                }
            }
        }.getOrDefault(emptyList())

    /** Persists [topics] and refreshes scheduled notifications if enabled. */
    fun saveTopics(context: Context, topics: List<String>) {
        val clean = topics.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val array = JSONArray()
        clean.forEach { array.put(it) }
        context.components.settings.zenoInterestsJson = array.toString()
    }

    fun addTopic(context: Context, topic: String) {
        val trimmed = topic.trim()
        if (trimmed.isEmpty()) return
        saveTopics(context, getTopics(context) + trimmed)
    }

    fun removeTopic(context: Context, topic: String) {
        saveTopics(context, getTopics(context).filterNot { it.equals(topic, ignoreCase = true) })
    }

    /** Returns a news search URL tailored for [topic]. */
    fun newsUrlFor(topic: String): String {
        val encoded = URLEncoder.encode("$topic latest news", "UTF-8")
        return "https://www.google.com/search?q=$encoded&tbm=nws"
    }

    /** Schedules or cancels the periodic interest digest notification worker. */
    fun setNotificationsEnabled(context: Context, enabled: Boolean) {
        context.components.settings.zenoInterestsNotifications = enabled
        val wm = WorkManager.getInstance(context.applicationContext)
        if (enabled) {
            val request =
                PeriodicWorkRequestBuilder<InterestDigestWorker>(12, TimeUnit.HOURS)
                    .build()
            wm.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
            postDigestNotification(context.applicationContext)
        } else {
            wm.cancelUniqueWork(WORK_NAME)
        }
    }

    internal fun postDigestNotification(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val topics = getTopics(context)
        if (topics.isEmpty()) return
        val topic = topics.random()
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel =
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.zeno_interests_title),
                NotificationManager.IMPORTANCE_DEFAULT,
            )
        manager.createNotificationChannel(channel)

        val intent =
            Intent(Intent.ACTION_VIEW, newsUrlFor(topic).toUri(), context, HomeActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        val pendingIntent =
            PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        val notification =
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.zeno_ic_settings_entry_24)
                .setContentTitle("Zeno · $topic")
                .setContentText("Tap to explore the latest stories on $topic")
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()
        manager.notify(NOTIFICATION_ID, notification)
    }

    class InterestDigestWorker(
        appContext: Context,
        params: WorkerParameters,
    ) : CoroutineWorker(appContext, params) {
        override suspend fun doWork(): Result {
            if (applicationContext.components.settings.zenoInterestsNotifications) {
                postDigestNotification(applicationContext)
            }
            return Result.success()
        }
    }
}
