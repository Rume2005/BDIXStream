package com.bdixstream.app.ui

import android.app.Activity
import android.os.Build
import android.view.Display
import kotlin.math.abs
import kotlin.math.roundToInt

data class RefreshRateInfo(
    val activeHz: Int,
    val maxSupportedHz: Int,
    val supportedHzOptions: List<Int> = listOf(60)
)

/**
 * Applies the user's chosen display refresh rate (Auto Max up to 144Hz, or 60/90/120/144Hz)
 * at the device's native physical resolution.
 */
object DisplayRefreshRateHelper {

    private const val MAX_TARGET_HZ = 144.5f

    fun unlockUpTo144Hz(activity: Activity): RefreshRateInfo =
        applyRefreshRate(activity, preferredHz = 0)

    fun applyRefreshRate(activity: Activity, preferredHz: Int): RefreshRateInfo = runCatching {
        val display = getCurrentDisplay(activity) ?: return@runCatching RefreshRateInfo(60, 60, listOf(60))
        val currentMode = display.mode
        val supportedModes = display.supportedModes

        val sameResModes = supportedModes.filter {
            it.physicalWidth == currentMode.physicalWidth &&
                it.physicalHeight == currentMode.physicalHeight
        }.ifEmpty { supportedModes.toList() }

        val eligibleModes = sameResModes.filter { it.refreshRate <= MAX_TARGET_HZ }
            .ifEmpty { sameResModes }

        val chosenMode = if (preferredHz <= 0) {
            eligibleModes.maxByOrNull { it.refreshRate } ?: currentMode
        } else {
            eligibleModes.minByOrNull { abs(it.refreshRate - preferredHz.toFloat()) } ?: currentMode
        }

        val params = activity.window?.attributes
        if (params != null &&
            (params.preferredDisplayModeId != chosenMode.modeId || params.preferredRefreshRate != chosenMode.refreshRate)
        ) {
            params.preferredDisplayModeId = chosenMode.modeId
            params.preferredRefreshRate = chosenMode.refreshRate
            activity.window.attributes = params
        }

        val distinctRates = eligibleModes
            .map { it.refreshRate.roundToInt() }
            .distinct()
            .sorted()
            .ifEmpty { listOf(60) }

        val maxHz = distinctRates.maxOrNull()?.coerceAtMost(144) ?: 60
        RefreshRateInfo(
            activeHz = chosenMode.refreshRate.roundToInt(),
            maxSupportedHz = maxHz,
            supportedHzOptions = distinctRates
        )
    }.getOrDefault(RefreshRateInfo(60, 60, listOf(60)))

    private fun getCurrentDisplay(activity: Activity): Display? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { activity.display }.getOrNull()
        } else {
            @Suppress("DEPRECATION")
            runCatching { activity.windowManager.defaultDisplay }.getOrNull()
        }
    }
}
