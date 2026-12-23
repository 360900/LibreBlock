/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.title

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.Screen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenBackground
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.protocol.network.session.play.tick.FrameTicks
import kotlin.math.ceil

/** The resource reload overlay on the title's dark background with LibreBlock's cube icon instead of the studio logo (spec ui/title-loading, statements 14 to 19). */
class ReloadOverlay(
    guiRenderer: GUIRenderer,
    fadeIn: Boolean,
    private val progress: () -> Float,
    private val complete: () -> Boolean,
    private val finish: () -> Unit,
) : Screen(guiRenderer) {
    val state = State(fadeIn)
    val element = LayoutedGUIElement(this)

    /** Runs once a frame of the overlay hiding the screen below was drawn. */
    var covered: (() -> Unit)? = null
    private var hidden = false
    private val ticks = FrameTicks()

    /** The reload is done and the fade-out has started. */
    val finished get() = state.fadeOutStart >= 0

    /** If the screen below is not drawn this frame. */
    val hidesScreen get() = !state.frame(TitleSpec.millis()).screen

    /** What the overlay does to the screen below this frame. */
    fun phase(): Phases = state.phase(TitleSpec.millis())

    /** The screen below shows while fading in, is not drawn while covered and shows again, without hover, while fading out. */
    enum class Phases { FADE_IN, COVERED, FADE_OUT }

    /** Advances the overlay by one rendered frame and checks for completion when a client tick is due, returns false once it removed itself. */
    fun update(): Boolean {
        val now = TitleSpec.millis()
        if (ticks.due() > 0 && state.tick(now, complete())) finish()
        if (!state.update(now, progress(), context.realtime.realtimeDelta)) return false
        if (hidesScreen) {
            if (hidden) covered?.let { covered = null; it() }
            hidden = true
        }
        cacheUpToDate = false
        return true
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val width = size.x.toInt()
        val height = size.y.toInt()
        val frame = state.frame(TitleSpec.millis())
        val canvas = HudCanvas(guiRenderer, offset, consumer, options)
        val background = TitleSpec.reloadBackground(context.environmentOrNull?.profiles?.gui?.accessibility?.monochromeLogo == true)
        canvas.fill(0, 0, width, height, HudCanvas.alpha(frame.backgroundAlpha, background))

        ScreenBackground.loadingIcon(canvas, frame.logoOpacity)
        if (frame.barAlpha < 0) return
        val bar = TitleSpec.ReloadBar(width, height, TitleSpec.ReloadLogo(width, height).halfWidth, state.displayed)
        val color = HudCanvas.alpha(frame.barAlpha)
        canvas.fill(bar.inner.x, bar.inner.y, bar.inner.x + bar.inner.width, bar.inner.y + bar.inner.height, color)
        canvas.fill(bar.x0 + 1, bar.y0, bar.x1 - 1, bar.y0 + 1, color)
        canvas.fill(bar.x0 + 1, bar.y1 - 1, bar.x1 - 1, bar.y1, color)
        canvas.fill(bar.x0, bar.y0, bar.x0 + 1, bar.y1, color)
        canvas.fill(bar.x1 - 1, bar.y0, bar.x1, bar.y1, color)
    }

    /** What one frame draws: whether the screen below shows, the background alpha byte, the logo opacity and the bar alpha byte (-1 without bar). */
    data class Frame(val screen: Boolean, val backgroundAlpha: Int, val logoOpacity: Float, val barAlpha: Int)

    /** Fade timings and displayed progress in monotonic milliseconds (statements 17 and 19). */
    class State(val fadeIn: Boolean) {
        var fadeInStart = -1L
            private set
        var fadeOutStart = -1L
            private set
        var displayed = 0.0f
            private set

        fun fadeIn(now: Long) = if (fadeInStart < 0) -1.0f else (now - fadeInStart) / 500.0f
        fun fadeOut(now: Long) = if (fadeOutStart < 0) -1.0f else (now - fadeOutStart) / 1000.0f

        /** Frame update with actual progress [actual] and the realtime delta in ticks [delta], returns false once the overlay removes itself. */
        fun update(now: Long, actual: Float, delta: Float): Boolean {
            if (fadeIn && fadeInStart < 0) fadeInStart = now
            displayed = TitleSpec.reloadProgress(displayed, actual, delta)
            return fadeOut(now) < 2.0f
        }

        /** Client tick, returns true when the fade-out starts and the finish callback runs. */
        fun tick(now: Long, complete: Boolean): Boolean {
            if (fadeOutStart >= 0 || !complete) return false
            if (fadeIn && (fadeInStart < 0 || now - fadeInStart < 1000L)) return false
            fadeOutStart = now
            return true
        }

        fun phase(now: Long) = when {
            !frame(now).screen -> Phases.COVERED
            fadeOut(now) >= 1.0f -> Phases.FADE_OUT
            else -> Phases.FADE_IN
        }

        fun frame(now: Long): Frame {
            val fo = fadeOut(now)
            val bar = if (fo < 1.0f) TitleSpec.barAlpha(fo) else -1
            if (fo >= 1.0f) {
                val opacity = 1.0f - (fo - 1.0f).coerceIn(0.0f, 1.0f)
                return Frame(true, ceil(opacity * 255.0f).toInt(), opacity, bar)
            }
            if (fadeIn) {
                val fi = fadeIn(now)
                return Frame(fi < 1.0f, ceil(fi.coerceIn(0.15f, 1.0f) * 255.0f).toInt(), fi.coerceIn(0.0f, 1.0f), bar)
            }
            return Frame(false, 255, 1.0f, bar)
        }
    }
}
