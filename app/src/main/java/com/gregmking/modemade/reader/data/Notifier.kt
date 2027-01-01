package com.gregmking.modemade.reader.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.gregmking.modemade.reader.MainActivity
import com.gregmking.modemade.reader.R
import com.gregmking.modemade.reader.data.db.ListedArticle
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Tells about new articles of the sites someone asked for. */
class Notifier @Inject constructor(@ApplicationContext private val context: Context, private val repository: ReaderRepository) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    val isAllowed: Boolean get() = manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    suspend fun tell(ids: List<Long>) {
        if (ids.isEmpty() || !isAllowed) return
        val articles = repository.toTell(ids)
        if (articles.isEmpty()) return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.new_articles), NotificationManager.IMPORTANCE_DEFAULT))
        // The newest stands on top, and the phone folds them into one.
        for (listed in articles.take(MOST).reversed()) manager.notify(TAG, listed.article.id.toInt(), one(listed).setGroupAlertBehavior(if (articles.size > 1) Notification.GROUP_ALERT_SUMMARY else Notification.GROUP_ALERT_ALL).build())
        if (articles.size > 1) manager.notify(TAG, ALL, all(articles))
    }

    private fun one(listed: ListedArticle): Notification.Builder = builder(MainActivity.openArticle(context, listed.article.id), listed.article.id.toInt())
        .setContentTitle(listed.article.title).setContentText(listed.article.siteName).setStyle(Notification.BigTextStyle().bigText(listed.article.siteName)).setWhen(listed.article.publishedAt).setShowWhen(true)

    private fun all(articles: List<ListedArticle>): Notification {
        val count = context.resources.getQuantityString(R.plurals.new_articles_count, articles.size, articles.size)
        val style = Notification.InboxStyle().setSummaryText(count)
        articles.take(MOST).forEach { style.addLine("${it.article.siteName}  ${it.article.title}") }
        return builder(MainActivity.open(context), ALL).setContentTitle(count).setContentText(articles.map { it.article.siteName }.distinct().joinToString(", ")).setStyle(style).setGroupSummary(true).build()
    }

    private fun builder(open: Intent, id: Int) = Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_notification).setAutoCancel(true).setGroup(TAG)
        .setContentIntent(PendingIntent.getActivity(context, id, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))

    /** These were read in the app. Null is all of them. */
    fun forget(ids: List<Long>?) {
        val shown = manager.activeNotifications.filter { it.tag == TAG }
        val going = shown.filter { ids == null || it.id.toLong() in ids }
        going.forEach { manager.cancel(TAG, it.id) }
        if (shown.all { it in going || it.id == ALL }) manager.cancel(TAG, ALL)
    }

    private companion object {
        const val CHANNEL = "new-articles"
        const val TAG = "new"
        const val ALL = -1
        const val MOST = 6
    }
}
