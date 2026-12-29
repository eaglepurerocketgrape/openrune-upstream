package org.rsmod.content.quest.area.misthalin

import com.github.michaelbull.logging.InlineLogger
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import org.rsmod.api.player.cinematic.Cinematic
import org.rsmod.api.player.cinematic.MinimapState
import org.rsmod.api.player.output.ClientScripts.highlightingOff
import org.rsmod.api.player.output.ClientScripts.highlightingOn
import org.rsmod.api.player.output.runClientScript
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.vars.VarPlayerIntMapSetter
import org.rsmod.map.CoordGrid

private val logger = InlineLogger()

internal const val SceneSnapRate = 232

class SceneCamera(
    val eye: CoordGrid,
    val eyeHeight: Int,
    val lookAt: CoordGrid,
    val lookAtHeight: Int,
    val rate: Int = SceneSnapRate,
    val rate2: Int = SceneSnapRate,
)

internal const val SceneDriftRate = 10

internal const val SceneCreepRate = 5

/** Ticks to let a 50-client-cycle (1s) fade finish before closing the overlay. */
internal const val SceneFadeTicks = 2

internal const val SceneFadeDuration = 50

private const val OVERLAPPING_EXIT_FADE_TICKS = 3

private const val SCENE_AREA_SOUND_VOLUME = 25

suspend fun ProtectedAccess.lockedScene(
    vantage: CoordGrid,
    faceAt: CoordGrid,
    camera: SceneCamera,
    returnTo: CoordGrid? = null,
    underFade: suspend () -> Unit = {},
    teardown: () -> Unit = {},
    fadeOutDuration: Int = SceneFadeDuration,
    fadeInDuration: Int = SceneFadeDuration,
    reveal: (suspend ProtectedAccess.() -> Unit)? = null,
    exitCut: Boolean = false,
    afterPositioning: suspend () -> Unit = {},
    overlapFades: Boolean = false,
    overlayUp: Boolean = false,
    onReveal: () -> Unit = {},
    underFadeExit: (suspend ProtectedAccess.() -> Unit)? = null,
    arenaPacketOrder: Boolean = false,
    holdMinimapOnExit: Boolean = false,
    onExitReveal: () -> Unit = {},
    beforeTabs: () -> Unit = {},
    rooftops: Int = 1,
    body: suspend ProtectedAccess.() -> Unit,
) {
    var finished = false
    try {
        beginScene(vantage, faceAt, camera, underFade, fadeOutDuration, fadeInDuration, reveal, afterPositioning, overlapFades, overlayUp, onReveal, arenaPacketOrder, beforeTabs, rooftops)
        body()
        finished = true
    } finally {
        if (finished) {
            endScene(returnTo, teardown, fadeOutDuration, fadeInDuration, exitCut, overlapFades, underFadeExit, arenaPacketOrder, holdMinimapOnExit, onExitReveal)
        } else {
            try {
                teardown()
            } catch (t: Throwable) {
                logger.error(t) { "Scene teardown failed; continuing with scene restore." }
            }
            if (returnTo != null) telejump(returnTo)
            rebuildAppearance()
            restoreSceneState(arenaPacketOrder = arenaPacketOrder)
            closeFadeOverlayNow()
            player.delay = player.processedMapClock
        }
    }
}

internal suspend fun ProtectedAccess.beginScene(
    vantage: CoordGrid,
    faceAt: CoordGrid,
    camera: SceneCamera,
    underFade: suspend () -> Unit = {},
    fadeOutDuration: Int = SceneFadeDuration,
    fadeInDuration: Int = SceneFadeDuration,
    reveal: (suspend ProtectedAccess.() -> Unit)? = null,
    afterPositioning: suspend () -> Unit = {},
    overlapFades: Boolean = false,
    overlayUp: Boolean = false,
    onReveal: () -> Unit = {},
    arenaPacketOrder: Boolean = false,
    beforeTabs: () -> Unit = {},
    rooftops: Int = 1,
) {
    if (!overlayUp) {
        fadeOverlay(
            startColour = 0,
            startTransparency = 255,
            endColour = 0,
            endTransparency = 0,
            clientDuration = fadeOutDuration,
        )
        if (arenaPacketOrder) clearHealthHud()
        if (!overlapFades) delay(2)
    }

    // The arena writes the minimap state here; its afterPositioning sends the toggle after the track.
    if (arenaPacketOrder) {
        camModeFixed()
        hideTopLevel()
        hideEntityOps()
        writeMinimapState(MinimapState.MinimapHidden)
        hideHealthHud()
    } else {
        hideEntityOps()
        hideTopLevel()
        hideHealthHud()
        clearHealthHud()
        minimapHideMap()
        camModeClose()
    }

    if (arenaPacketOrder) writeAreaSounds(volume = SCENE_AREA_SOUND_VOLUME, override = 1)
    maxDrawDistance(enabled = true)
    if (arenaPacketOrder) writeRooftops(rooftops)

    tempDisableAcceptAid()
    if (arenaPacketOrder) {
        beforeTabs()
        camShakeResetAll()
        closeTopLevelTabsLenient(afterXpDrops = ::syncDrawDistance)
        refreshNowPlaying()
        highlightingOff(player)
    } else {
        closeTopLevelTabsLenient()

        // Run viewport-dependent camera scripts after closing the top-level tabs.
        syncDrawDistance()

        camShakeResetAll()
    }

    telejump(vantage)
    rebuildAppearance()
    afterPositioning()
    if (overlapFades) delay(SceneFadeTicks)

    camMoveToV3(camera.eye, height = camera.eyeHeight, rate = camera.rate, rate2 = camera.rate2)
    camLookAtV3(
        camera.lookAt,
        height = camera.lookAtHeight,
        rate = camera.rate,
        rate2 = camera.rate2,
    )
    faceSquare(faceAt)

    underFade()

    if (!overlapFades) delay(1)

    if (reveal != null) {
        delay(SceneFadeTicks)
        reveal()
        return
    }

    fadeOverlay(
        startColour = 0,
        startTransparency = 0,
        endColour = 0,
        endTransparency = 255,
        clientDuration = fadeInDuration,
    )
    if (arenaPacketOrder) clearHealthHud()
    onReveal()

    if (!overlapFades) {
        delay(SceneFadeTicks)
        closeFadeOverlayNow()
    }
}

// Cancellation cleanup cannot suspend again; restore camera, HUD and movement synchronously on failure.
internal suspend fun ProtectedAccess.endScene(
    returnTo: CoordGrid?,
    teardown: () -> Unit = {},
    fadeOutDuration: Int = SceneFadeDuration,
    fadeInDuration: Int = SceneFadeDuration,
    exitCut: Boolean = false,
    overlapFades: Boolean = false,
    underFadeExit: (suspend ProtectedAccess.() -> Unit)? = null,
    arenaPacketOrder: Boolean = false,
    holdMinimapOnExit: Boolean = false,
    onExitReveal: () -> Unit = {},
) {
    var teardownRan = false
    fun runTeardown() {
        if (teardownRan) {
            return
        }
        teardownRan = true
        try {
            teardown()
        } catch (t: Throwable) {
            logger.error(t) { "Scene teardown failed; continuing with scene restore." }
        }
    }
    try {
        fadeOverlay(
            startColour = 0,
            startTransparency = if (exitCut) 0 else 255,
            endColour = 0,
            endTransparency = 0,
            clientDuration = if (exitCut) 0 else fadeOutDuration,
        )
        if (arenaPacketOrder) clearHealthHud()
        if (holdMinimapOnExit) {
            delay(1)
            // Toggle only: writing the unchanged state would resend its varp.
            toggleMinimap()
            delay(1)
        } else if (!overlapFades) {
            delay(if (exitCut) 1 else SceneFadeTicks)
        }

        runTeardown()

        if (returnTo != null) {
            telejump(returnTo)
        }
        rebuildAppearance()
        // An exit that keeps working under the black screen closes its own chat box and sends
        // its own minimap state, which has to follow the camera and tabs. With a held minimap
        // it also writes the restored state, before closing the box.
        restoreSceneState(
            closeInterfaces = !overlapFades && underFadeExit == null,
            restoreMinimap = underFadeExit == null,
            arenaPacketOrder = arenaPacketOrder,
            holdMinimap = holdMinimapOnExit,
        )
        underFadeExit?.invoke(this)

        if (exitCut) {
            delay(1)
        }

        fadeOverlay(
            startColour = 0,
            startTransparency = 0,
            endColour = 0,
            endTransparency = 255,
            clientDuration = fadeInDuration,
        )
        if (arenaPacketOrder) clearHealthHud()
        onExitReveal()
        if (holdMinimapOnExit) toggleMinimap()

        delay(if (overlapFades) OVERLAPPING_EXIT_FADE_TICKS else SceneFadeTicks)
        if (!overlapFades) closeFadeOverlayNow()
    } catch (cancelled: Throwable) {
        runTeardown()
        if (returnTo != null) {
            telejump(returnTo)
        }
        rebuildAppearance()
        restoreSceneState(arenaPacketOrder = arenaPacketOrder)
        closeFadeOverlayNow()
        player.delay = player.processedMapClock
        throw cancelled
    }
}

internal fun ProtectedAccess.refreshNowPlaying() {
    player.runClientScript("clientscript.[proc,script3932]".asRSCM(RSCMType.CLIENTSCRIPT))
}

/** Writes the varbit alone, for the arena scenes that send the toggle later. */
internal fun ProtectedAccess.writeMinimapState(state: MinimapState) {
    VarPlayerIntMapSetter.set(player, "varbit.minimap_state", state.varValue)
}

internal fun ProtectedAccess.writeRooftops(value: Int) {
    VarPlayerIntMapSetter.set(player, "varbit.option_hide_rooftops_override", value)
}

private fun ProtectedAccess.writeAreaSounds(volume: Int, override: Int) {
    VarPlayerIntMapSetter.set(player, "varp.option_areasounds_override", volume)
    VarPlayerIntMapSetter.set(player, "varp.areasounds_override", override)
}

internal fun ProtectedAccess.toggleMinimap() {
    Cinematic.syncMinimapState(player)
}

private fun ProtectedAccess.restoreSceneState(
    closeInterfaces: Boolean = true,
    restoreMinimap: Boolean = true,
    arenaPacketOrder: Boolean = false,
    holdMinimap: Boolean = false,
) {
    if (closeInterfaces) ifClose()

    if (arenaPacketOrder) writeRooftops(0)
    showEntityOps()
    restoreLastAcceptAid()
    if (!arenaPacketOrder) maxDrawDistance(enabled = false)

    // An arena scene that defers the toggle still writes the state here.
    val writeOnly = arenaPacketOrder && !restoreMinimap
    if (restoreMinimap) minimapReset()
    if (writeOnly) writeMinimapState(MinimapState.Normal)
    camModeReset()
    showTopLevel()
    if (arenaPacketOrder) writeAreaSounds(volume = 0, override = 0)
    showHealthHud()
    if (arenaPacketOrder) maxDrawDistance(enabled = false)
    if (writeOnly && holdMinimap) writeMinimapState(MinimapState.MinimapHidden)
    if (arenaPacketOrder) {
        openTopLevelTabs(
            afterXpDrops = {
                syncDrawDistance()
                camUnlock(false)
                camReset()
            }
        )
        refreshNowPlaying()
        highlightingOn(player)
    } else {
        camReset()
        openTopLevelTabs()

        syncDrawDistance()
    }
}
