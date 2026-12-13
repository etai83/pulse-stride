package com.harpaz.pulsestride.tile

import androidx.concurrent.futures.ResolvableFuture
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.tiles.EventBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import com.harpaz.pulsestride.R
import com.harpaz.pulsestride.model.WorkoutPhase

/**
 * "PulseStride Cadence" tile: the PRD cadence layout rendered with ProtoLayout.
 * Data comes from [LiveWorkoutStore] (the running workout in this process).
 */
class CadenceTileService : TileService() {

    override fun onCreate() {
        super.onCreate()
        // The system may start our process just to render the tile; bring up the workout
        // bridge so an in-progress walk is re-attached and published to LiveWorkoutStore.
        runCatching { com.harpaz.pulsestride.ui.AppContainer.get(applicationContext) }
    }

    override fun onTileEnterEvent(requestParams: EventBuilders.TileEnterEvent) {
        super.onTileEnterEvent(requestParams)
        LiveWorkoutStore.setTileVisible(true)
        val state = LiveWorkoutStore.state.value
        val active = state != null &&
            state.phase != WorkoutPhase.IDLE &&
            state.phase != WorkoutPhase.COMPLETED
        if (!active) return
        // Immediately replace any cached tile snapshot on return and flush buffered Health
        // Services cadence samples when a walk is actively tracking. Never runs while idle.
        runCatching {
            TileService.getUpdater(this).requestUpdate(CadenceTileService::class.java)
        }
        if (state.phase == WorkoutPhase.ACTIVE) {
            runCatching {
                com.harpaz.pulsestride.ui.AppContainer.get(applicationContext).flushActiveWalk()
            }
        }
    }

    override fun onTileLeaveEvent(requestParams: EventBuilders.TileLeaveEvent) {
        super.onTileLeaveEvent(requestParams)
        LiveWorkoutStore.setTileVisible(false)
    }

    override fun onTileRequest(
        requestParams: RequestBuilders.TileRequest,
    ): ListenableFuture<TileBuilders.Tile> {
        val state = LiveWorkoutStore.state.value
        val model = CadenceTileModel.from(state)
        val layout = CadenceTileLayout.build(
            context = this,
            model = model,
            deviceParams = requestParams.deviceConfiguration,
        )
        val running = state != null &&
            (state.phase == WorkoutPhase.ACTIVE || state.phase == WorkoutPhase.PAUSED)
        val tile = TileBuilders.Tile.Builder()
            .setResourcesVersion(RESOURCES_VERSION)
            // While walking the app pushes updates and refreshes on enter; idle refreshes rarely.
            .setFreshnessIntervalMillis(if (running) 20_000L else 15 * 60_000L)
            .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(layout))
            .build()
        return ResolvableFuture.create<TileBuilders.Tile>().apply { set(tile) }
    }

    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest,
    ): ListenableFuture<ResourceBuilders.Resources> {
        val resources = ResourceBuilders.Resources.Builder()
            .setVersion(RESOURCES_VERSION)
            .addIdToImageMapping(ID_HEART, image(R.drawable.ic_tile_heart))
            .addIdToImageMapping(ID_HEART_BROKEN, image(R.drawable.ic_tile_heart_broken))
            .build()
        return ResolvableFuture.create<ResourceBuilders.Resources>().apply { set(resources) }
    }

    private fun image(resId: Int) = ResourceBuilders.ImageResource.Builder()
        .setAndroidResourceByResId(
            ResourceBuilders.AndroidImageResourceByResId.Builder().setResourceId(resId).build(),
        )
        .build()

    companion object {
        const val RESOURCES_VERSION = "1"
        const val ID_HEART = "heart"
        const val ID_HEART_BROKEN = "heart_broken"
    }
}
