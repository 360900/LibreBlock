/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.reload

import kotlin.math.pow

class LoadingOverlayState(
    val fadeIn: Boolean,
    private val onComplete: (Throwable?) -> Unit = {},
    private val onScreenReinit: () -> Unit = {},
) {
    var displayedProgress = 0.0
        private set
    var fadeInStartMs = -1L
        private set
    var fadeOutStartMs = -1L
        private set
    var barAlpha = if (fadeIn) 0.0f else 1.0f
        private set
    var screenAlpha = if (fadeIn) 0.0f else 1.0f
        private set
    var cleared = false
        private set

    fun update(nowMs: Long, actualProgress: Double, realtimeDelta: Float, done: Boolean, error: Throwable? = null): Boolean {
        if (cleared) return false

        val alpha = 1.0 - PROGRESS_RETENTION.pow(realtimeDelta.toDouble())
        displayedProgress = (displayedProgress + alpha * (actualProgress - displayedProgress)).coerceIn(0.0, 1.0)

        if (fadeIn && fadeInStartMs < 0L) {
            fadeInStartMs = nowMs
        }

        val fadeInOpacity = if (fadeIn) ((nowMs - fadeInStartMs).toDouble() / FADE_IN_MS).coerceIn(0.0, 1.0) else 1.0
        val fadeOutAllowed = !fadeIn || (nowMs - fadeInStartMs >= FADE_IN_HOLD_MS)

        if (fadeOutStartMs < 0L && done && fadeOutAllowed) {
            fadeOutStartMs = nowMs
            onComplete(error)
            onScreenReinit()
        }

        if (fadeOutStartMs >= 0L) {
            val fadeOut = (nowMs - fadeOutStartMs).toDouble() / FADE_OUT_UNIT_MS
            barAlpha = (1.0 - fadeOut.coerceIn(0.0, 1.0)).toFloat()
            screenAlpha = (1.0 - (fadeOut - 1.0).coerceIn(0.0, 1.0)).toFloat()
            if (fadeOut >= FADE_OUT_COMPLETE) {
                cleared = true
                return false
            }
        } else {
            barAlpha = fadeInOpacity.toFloat()
            screenAlpha = fadeInOpacity.toFloat()
        }

        return true
    }

    companion object {
        const val PROGRESS_RETENTION = 0.85
        const val FADE_IN_MS = 500.0
        const val FADE_IN_HOLD_MS = 1000L
        const val FADE_OUT_UNIT_MS = 1000.0
        const val FADE_OUT_COMPLETE = 2.0
    }
}
