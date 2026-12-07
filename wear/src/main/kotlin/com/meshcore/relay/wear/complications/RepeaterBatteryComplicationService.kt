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

class RepeaterBatteryComplicationService : SuspendingComplicationDataSourceService() {

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val repo = WatchRepository.getInstance(applicationContext)
        repo.ensureLoaded()
        val snap = repo.snapshot.value
        val pinned = snap.repeaters.firstOrNull { it.isPinned || it.publicKeyHex == snap.pinnedRepeaterKey }
            ?: snap.repeaters.firstOrNull()
        return buildData(
            request.complicationType,
            pinned?.batteryPercent ?: -1,
            pinned?.name ?: "No RPT"
        )
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        buildData(type, 76, "HilltopRPT")

    private fun buildData(type: ComplicationType, percent: Int, name: String): ComplicationData? {
        val tapIntent = PendingIntent.getActivity(
            applicationContext,
            103,
            Intent(applicationContext, WatchMainActivity::class.java).apply {
                putExtra("route", "repeaters")
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val icon = MonochromaticImage.Builder(
            Icon.createWithResource(applicationContext, R.drawable.ic_complication_mesh)
        ).build()

        val textValue = if (percent >= 0) "$percent%" else "--"
        val shortLabel = name.take(6).ifBlank { "RPT" }

        return when (type) {
            ComplicationType.RANGED_VALUE -> RangedValueComplicationData.Builder(
                value = percent.coerceIn(0, 100).toFloat(),
                min = 0f,
                max = 100f,
                contentDescription = PlainComplicationText.Builder("$name battery $textValue").build()
            )
                .setText(PlainComplicationText.Builder(textValue).build())
                .setTitle(PlainComplicationText.Builder(shortLabel).build())
                .setMonochromaticImage(icon)
                .setTapAction(tapIntent)
                .build()

            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(
                text = PlainComplicationText.Builder(textValue).build(),
                contentDescription = PlainComplicationText.Builder("$name battery $textValue").build()
            )
                .setTitle(PlainComplicationText.Builder(shortLabel).build())
                .setMonochromaticImage(icon)
                .setTapAction(tapIntent)
                .build()

            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(
                text = PlainComplicationText.Builder("$name: $textValue").build(),
                contentDescription = PlainComplicationText.Builder("$name battery $textValue").build()
            )
                .setMonochromaticImage(icon)
                .setTapAction(tapIntent)
                .build()

            else -> null
        }
    }
}
