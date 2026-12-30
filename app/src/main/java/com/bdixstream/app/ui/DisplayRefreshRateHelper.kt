package com.bdixstream.app.ui

import android.app.Activity
import android.os.Build
import android.view.Display
import kotlin.math.roundToInt

data class RefreshRateInfo(
    val activeHz: Int,
    val maxSupportedHz: Int
)

/**
 * Unlocks the highest supported display refresh rate up to 144Hz (e.g., 144Hz / 120Hz / 90Hz)
 * at the device's native physical resolution on Android devices that default apps to 60Hz.
 */
object DisplayRefreshRateHelper {

    private const val MAX_TARGET_HZ = 144.5f

    fun unlockUpTo144Hz(activity: Activity): RefreshRateInfo {
        val display = getCurrentDisplay(activity) ?: return RefreshRateInfo(60, 60)
        val currentMode = display.mode
        val supportedModes = display.supportedModes

        // Keep native resolution to avoid blurry scaling while picking highest refresh rate <= 144Hz
        val sameResModes = supportedModes.filter {
            it.physicalWidth == currentMode.physicalWidth &&
                it.physicalHeight == currentMode.physicalHeight
        }.ifEmpty { supportedModes.toList() }

        val bestMode = sameResModes
            .filter { it.refreshRate <= MAX_TARGET_HZ }
            .maxByOrNull { it.refreshRate }
            ?: sameResModes.maxByOrNull { it.refreshRate }
            ?: currentMode

        val params = activity.window.attributes
        if (params.preferredDisplayModeId != bestMode.modeId || params.preferredRefreshRate != bestMode.refreshRate) {
            params.preferredDisplayModeId = bestMode.modeId
            params.preferredRefreshRate = bestMode.refreshRate
            activity.window.attributes = params
        }

        val maxHz = sameResModes.maxOfOrNull { it.refreshRate }?.coerceAtMost(144f)?.roundToInt() ?: 60
        return RefreshRateInfo(
            activeHz = bestMode.refreshRate.roundToInt(),
            maxSupportedHz = maxHz
        )
    }

    private fun getCurrentDisplay(activity: Activity): Display? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { activity.display }.getOrNull()
        } else {
            @Suppress("DEPRECATION")
            activity.windowManager.defaultDisplay
        }
    }
}
