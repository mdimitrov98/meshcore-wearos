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

class DeviceBatteryComplicationService : SuspendingComplicationDataSourceService() {

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val repo = WatchRepository.getInstance(applicationContext)
        repo.ensureLoaded()
        val dev = repo.snapshot.value.device
        return buildData(request.complicationType, dev.batteryPercent, dev.bleConnected, dev.hasBattery, dev.selfName)
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        buildData(type, 84, true, true, "MeshNode")

    private fun buildData(
        type: ComplicationType,
        percent: Int,
        connected: Boolean,
        hasBattery: Boolean,
        name: String
    ): ComplicationData? {
        val tapIntent = PendingIntent.getActivity(
            applicationContext,
            102,
            Intent(applicationContext, WatchMainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val icon = MonochromaticImage.Builder(
            Icon.createWithResource(applicationContext, R.drawable.ic_complication_mesh)
        ).build()

        val textValue = when {
            !hasBattery -> if (connected) "PWR" else "OFF"
            !connected && percent < 0 -> "OFF"
            percent < 0 -> "--"
            else -> "$percent%"
        }
        val clamped = if (hasBattery) percent.coerceIn(0, 100).toFloat() else if (connected) 100f else 0f

        return when (type) {
            ComplicationType.RANGED_VALUE -> RangedValueComplicationData.Builder(
                value = clamped,
                min = 0f,
                max = 100f,
                contentDescription = PlainComplicationText.Builder("MeshCore status $textValue").build()
            )
                .setText(PlainComplicationText.Builder(textValue).build())
                .setTitle(PlainComplicationText.Builder(if (connected) "Radio" else "Link!").build())
                .setMonochromaticImage(icon)
                .setTapAction(tapIntent)
                .build()

            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(
                text = PlainComplicationText.Builder(textValue).build(),
                contentDescription = PlainComplicationText.Builder("MeshCore status $textValue").build()
            )
                .setTitle(PlainComplicationText.Builder("Radio").build())
                .setMonochromaticImage(icon)
                .setTapAction(tapIntent)
                .build()

            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(
                text = PlainComplicationText.Builder(
                    "${name.ifBlank { "Radio" }}: $textValue (${if (connected) "BLE OK" else "Disconnected"})"
                ).build(),
                contentDescription = PlainComplicationText.Builder("MeshCore status $textValue").build()
            )
                .setMonochromaticImage(icon)
                .setTapAction(tapIntent)
                .build()

            else -> null
        }
    }
}
