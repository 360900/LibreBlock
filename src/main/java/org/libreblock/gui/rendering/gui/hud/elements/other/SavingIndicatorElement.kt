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

package org.libreblock.gui.rendering.gui.hud.elements.other

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.elements.HUDBuilder
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GuiAnimation
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.singleplayer.SingleplayerSessions

/** The saving indicator (spec ui/hud statement 69, other/gaps-6 statement 50): ticked paused or not, drawn even with the HUD hidden. */
class SavingIndicatorElement(guiRenderer: GUIRenderer) : Element(guiRenderer), LayoutedElement {
    val indicator = HudSpec.SavingIndicator()
    override val layoutOffset: Vec2f get() = Vec2f.EMPTY

    override fun forceSilentApply() {
        _size = guiRenderer.scaledSize
        cacheUpToDate = false
    }

    override fun tick() {
        super.tick()
        val drawn = indicator.current > 0.0f || indicator.previous > 0.0f
        indicator.tick(context.session?.let { SingleplayerSessions.manager(it) }?.saving == true)
        if (drawn || indicator.current > 0.0f) cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        if (!indicator.drawn(context.environment.profiles.gui.hud.autosaveIndicator)) return
        GuiAnimation.mark()
        val alpha = indicator.alpha(context.realtime.realtimeDelta)
        if (alpha <= 0) return
        val session = context.session ?: return
        val canvas = HudCanvas(guiRenderer, offset, consumer, options)
        val text = session.language.forceTranslate(KEY)
        val width = canvas.width(text)
        canvas.textWithBackdrop(text, canvas.width - width - 5, canvas.height - 14, width, HudCanvas.alpha(alpha))
    }

    companion object : HUDBuilder<LayoutedGUIElement<SavingIndicatorElement>> {
        private val KEY = minecraft("menu.savingLevel")
        override val identifier = libreblock("saving_indicator")

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<SavingIndicatorElement> {
            return LayoutedGUIElement(SavingIndicatorElement(guiRenderer))
        }
    }
}
