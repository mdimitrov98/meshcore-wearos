package com.meshcore.relay.wear.complications

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import com.meshcore.relay.R
import com.meshcore.relay.wear.WatchMainActivity
import com.meshcore.relay.wear.WatchRepository

class UnreadCountComplicationService : SuspendingComplicationDataSourceService() {

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val repo = WatchRepository.getInstance(applicationContext)
        repo.ensureLoaded()
        val unread = repo.snapshot.value.unreadCount
        return buildData(request.complicationType, unread)
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        buildData(type, 3)

    private fun buildData(type: ComplicationType, unread: Int): ComplicationData? {
        val tapIntent = PendingIntent.getActivity(
            applicationContext,
            101,
            Intent(applicationContext, WatchMainActivity::class.java).apply {
                putExtra("route", "inbox")
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val icon = MonochromaticImage.Builder(
            Icon.createWithResource(applicationContext, R.drawable.ic_complication_mesh)
        ).build()

        return when (type) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(
                text = PlainComplicationText.Builder("$unread").build(),
                contentDescription = PlainComplicationText.Builder("$unread unread mesh messages").build()
            )
                .setTitle(PlainComplicationText.Builder("Mesh").build())
                .setMonochromaticImage(icon)
                .setTapAction(tapIntent)
                .build()

            ComplicationType.RANGED_VALUE -> RangedValueComplicationData.Builder(
                value = unread.coerceAtMost(20).toFloat(),
                min = 0f,
                max = 20f,
                contentDescription = PlainComplicationText.Builder("$unread unread mesh messages").build()
            )
                .setText(PlainComplicationText.Builder("$unread").build())
                .setTitle(PlainComplicationText.Builder("Unread").build())
                .setMonochromaticImage(icon)
                .setTapAction(tapIntent)
                .build()

            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(
                text = PlainComplicationText.Builder(
                    if (unread == 0) "Mesh: All caught up" else "Mesh: $unread unread"
                ).build(),
                contentDescription = PlainComplicationText.Builder("$unread unread mesh messages").build()
            )
                .setMonochromaticImage(icon)
                .setTapAction(tapIntent)
                .build()

            else -> null
        }
    }
}
