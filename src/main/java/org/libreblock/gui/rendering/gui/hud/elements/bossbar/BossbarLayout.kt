/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.hud.elements.bossbar

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.bossbar.Bossbar
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.elements.HUDBuilder
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.mesh.DrawnState
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.renderer.drawable.AsyncDrawable
import java.util.IdentityHashMap

/** Boss bars (spec ui/hud statements 45 to 47), read from the session so bars received before the HUD existed show too. */
class BossbarLayout(guiRenderer: GUIRenderer) : Element(guiRenderer), LayoutedElement, AsyncDrawable {
    private val manager = context.requireSession().bossbarManager
    private val smoothed: MutableMap<Bossbar, Smoothed> = IdentityHashMap()

    override val layoutOffset: Vec2f get() = Vec2f.EMPTY

    private val drawn = DrawnState()

    override fun drawAsync() {
        val drawn = drawn.begin()
        val bars = manager.ordered()
        smoothed.keys.retainAll(bars.toSet())
        val now = System.currentTimeMillis()
        for (bar in bars) {
            drawn.add(bar)
            drawn.text(bar.title)
            drawn.add(bar.color.ordinal)
            drawn.add(bar.notches.ordinal)
            drawn.add(progressWidth(bar, now))
        }
        if (drawn.changed()) cacheUpToDate = false
    }

    override fun forceSilentApply() {
        _size = guiRenderer.scaledSize
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val bars = manager.ordered()
        if (bars.isEmpty()) return
        val canvas = HudCanvas(guiRenderer, offset, consumer, options)
        val now = System.currentTimeMillis()
        val left = canvas.width / 2 - 91
        var y = 12
        for (bar in bars) {
            val color = COLORS[bar.color.ordinal]
            val notches = NOTCHES[bar.notches.ordinal]
            val width = progressWidth(bar, now)
            draw(canvas, left, y, 182, color, notches, "background")
            if (width > 0) draw(canvas, left, y, width, color, notches, "progress")
            val name = bar.title
            canvas.text(name, canvas.width / 2 - canvas.width(name) / 2, y - 9, wrap = false)
            y += 19
            if (y >= canvas.height / 3) break
        }
    }

    private fun progressWidth(bar: Bossbar, now: Long) = HudSpec.bossProgressWidth(smoothed.getOrPut(bar) { Smoothed(bar.progress) }.value(bar.progress, now))

    private fun draw(canvas: HudCanvas, x: Int, y: Int, width: Int, color: String, notches: String?, part: String) {
        canvas.sprite("boss_bar/${color}_$part", 182, 5, 0, 0, x, y, width, 5)
        if (notches != null) canvas.sprite("boss_bar/${notches}_$part", 182, 5, 0, 0, x, y, width, 5)
    }

    private class Smoothed(progress: Float) {
        private val lerp = HudSpec.BossLerp().apply { reset(progress) }
        private var target = progress

        fun value(progress: Float, now: Long): Float {
            if (progress != target) {
                target = progress
                lerp.set(progress, now)
            }
            return lerp.value(now)
        }
    }

    companion object : HUDBuilder<LayoutedGUIElement<BossbarLayout>> {
        private val COLORS = arrayOf("pink", "blue", "red", "green", "yellow", "purple", "white")
        private val NOTCHES = arrayOf(null, "notched_6", "notched_10", "notched_12", "notched_20")
        override val identifier = libreblock("bossbar")

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<BossbarLayout> {
            return LayoutedGUIElement(BossbarLayout(guiRenderer))
        }
    }
}
