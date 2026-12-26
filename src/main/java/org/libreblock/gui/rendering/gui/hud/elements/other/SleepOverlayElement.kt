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

package org.libreblock.gui.rendering.gui.hud.elements.other

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.elements.HUDBuilder
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer

/** Sleep fill (spec ui/hud statement 67), drawn even with the HUD hidden. */
class SleepOverlayElement(guiRenderer: GUIRenderer) : Element(guiRenderer), LayoutedElement {
    private var timer = 0
    override val layoutOffset: Vec2f get() = Vec2f.EMPTY

    override fun forceSilentApply() {
        _size = guiRenderer.scaledSize
        cacheUpToDate = false
    }

    override fun tick() {
        super.tick()
        val timer = context.session?.player?.sleepTimer?.value ?: 0
        if (this.timer == timer) return
        this.timer = timer
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        if (timer <= 0) return
        val canvas = HudCanvas(guiRenderer, offset, consumer, options)
        canvas.fill(0, 0, canvas.width, canvas.height, HudSpec.sleepColor(timer.toFloat()))
    }

    companion object : HUDBuilder<LayoutedGUIElement<SleepOverlayElement>> {
        override val identifier = libreblock("sleep_overlay")

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<SleepOverlayElement> {
            return LayoutedGUIElement(SleepOverlayElement(guiRenderer))
        }
    }
}
