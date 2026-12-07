package com.meshcore.relay.wear.tile

import android.content.Context
import androidx.concurrent.futures.CallbackToFutureAdapter
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DeviceParametersBuilders
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.material.ChipColors
import androidx.wear.protolayout.material.Colors
import androidx.wear.protolayout.material.CompactChip
import androidx.wear.protolayout.material.Text
import androidx.wear.protolayout.material.Typography
import androidx.wear.protolayout.material.layouts.PrimaryLayout
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import com.meshcore.relay.wear.WatchMainActivity
import com.meshcore.relay.wear.WatchRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MeshQuickTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    companion object {
        private const val RESOURCES_VERSION = "1"
        private const val ID_ADVERT = "act_advert"
        private const val ID_MUTE = "act_mute"
        private const val ID_OPEN_INBOX = "act_inbox"
    }

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        CallbackToFutureAdapter.getFuture { completer ->
            scope.launch {
                try {
                    val repo = WatchRepository.getInstance(applicationContext)
                    repo.ensureLoaded()

                    when (requestParams.currentState.lastClickableId) {
                        ID_ADVERT -> repo.sendAdvert(flood = true)
                        ID_MUTE -> {
                            val cfg = repo.snapshot.value.filters
                            repo.updateFilters(cfg.copy(muteAll = !cfg.muteAll))
                        }
                    }

                    val snap = repo.snapshot.value
                    val dev = snap.device
                    val pinned = snap.repeaters.firstOrNull { it.isPinned || it.publicKeyHex == snap.pinnedRepeaterKey }
                        ?: snap.repeaters.firstOrNull()

                    val radioStr = if (dev.bleConnected) {
                        val power = if (!dev.hasBattery) "Station" else if (dev.batteryPercent >= 0) "${dev.batteryPercent}%" else "--"
                        "${dev.selfName.ifBlank { "Radio" }} · $power"
                    } else {
                        "Radio Offline"
                    }
                    val rptStr = pinned?.let {
                        val b = if (it.batteryPercent >= 0) "${it.batteryPercent}%" else "--"
                        "${it.name.take(10)}: $b"
                    } ?: "No pinned RPT"

                    val layout = buildLayout(
                        context = applicationContext,
                        deviceParams = requestParams.deviceConfiguration,
                        radioLine = radioStr,
                        unreadCount = snap.unreadCount,
                        repeaterLine = rptStr,
                        muted = snap.filters.muteAll
                    )

                    val tile = TileBuilders.Tile.Builder()
                        .setResourcesVersion(RESOURCES_VERSION)
                        .setFreshnessIntervalMillis(60_000L)
                        .setTileTimeline(
                            TimelineBuilders.Timeline.Builder()
                                .addTimelineEntry(
                                    TimelineBuilders.TimelineEntry.Builder()
                                        .setLayout(LayoutElementBuilders.Layout.Builder().setRoot(layout).build())
                                        .build()
                                )
                                .build()
                        )
                        .build()
                    completer.set(tile)
                } catch (t: Throwable) {
                    completer.setException(t)
                }
            }
            "MeshQuickTileRequest"
        }

    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest
    ): ListenableFuture<ResourceBuilders.Resources> =
        CallbackToFutureAdapter.getFuture { completer ->
            completer.set(
                ResourceBuilders.Resources.Builder()
                    .setVersion(RESOURCES_VERSION)
                    .build()
            )
            "MeshQuickTileResources"
        }

    private fun buildLayout(
        context: Context,
        deviceParams: DeviceParametersBuilders.DeviceParameters,
        radioLine: String,
        unreadCount: Int,
        repeaterLine: String,
        muted: Boolean
    ): LayoutElementBuilders.LayoutElement {
        val colors = Colors(
            0xFF00E5A3.toInt(),
            0xFF042219.toInt(),
            0xFF16202C.toInt(),
            0xFFF1F5F9.toInt()
        )

        val openActivityAction = ActionBuilders.LaunchAction.Builder()
            .setAndroidActivity(
                ActionBuilders.AndroidActivity.Builder()
                    .setPackageName(context.packageName)
                    .setClassName(WatchMainActivity::class.java.name)
                    .build()
            )
            .build()

        val inboxClickable = ModifiersBuilders.Clickable.Builder()
            .setId(ID_OPEN_INBOX)
            .setOnClick(openActivityAction)
            .build()

        val advertClickable = ModifiersBuilders.Clickable.Builder()
            .setId(ID_ADVERT)
            .setOnClick(ActionBuilders.LoadAction.Builder().build())
            .build()

        val muteClickable = ModifiersBuilders.Clickable.Builder()
            .setId(ID_MUTE)
            .setOnClick(ActionBuilders.LoadAction.Builder().build())
            .build()

        val contentColumn = LayoutElementBuilders.Column.Builder()
            .setWidth(expand())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(
                Text.Builder(context, radioLine)
                    .setTypography(Typography.TYPOGRAPHY_TITLE3)
                    .setColor(argb(0xFF00E5A3.toInt()))
                    .build()
            )
            .addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(4f)).build())
            .addContent(
                Text.Builder(context, "$unreadCount Unread · $repeaterLine")
                    .setTypography(Typography.TYPOGRAPHY_CAPTION1)
                    .setColor(argb(0xFF94A3B8.toInt()))
                    .build()
            )
            .addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(10f)).build())
            .addContent(
                LayoutElementBuilders.Row.Builder()
                    .addContent(
                        CompactChip.Builder(context, "Advert", advertClickable, deviceParams)
                            .setChipColors(ChipColors(0xFF182230.toInt(), 0xFF38BDF8.toInt()))
                            .build()
                    )
                    .addContent(LayoutElementBuilders.Spacer.Builder().setWidth(dp(6f)).build())
                    .addContent(
                        CompactChip.Builder(context, if (muted) "Unmute" else "Mute", muteClickable, deviceParams)
                            .setChipColors(
                                ChipColors(
                                    if (muted) 0xFFF59E0B.toInt() else 0xFF182230.toInt(),
                                    if (muted) 0xFF000000.toInt() else 0xFFF1F5F9.toInt()
                                )
                            )
                            .build()
                    )
                    .build()
            )
            .build()

        return PrimaryLayout.Builder(deviceParams)
            .setResponsiveContentInsetEnabled(true)
            .setPrimaryLabelTextContent(
                Text.Builder(context, "MESHCORE")
                    .setTypography(Typography.TYPOGRAPHY_CAPTION2)
                    .setColor(argb(0xFF38BDF8.toInt()))
                    .build()
            )
            .setContent(contentColumn)
            .setPrimaryChipContent(
                CompactChip.Builder(context, "Open App", inboxClickable, deviceParams)
                    .setChipColors(ChipColors.primaryChipColors(colors))
                    .build()
            )
            .build()
    }
}
