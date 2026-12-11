/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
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
import de.bixilon.kutil.math.simple.FloatMath.clamp
import de.bixilon.kutil.primitive.FloatUtil.rad
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.camera.fov.FieldOfView
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.elements.items.RawItemElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.hud.TotemActivation
import org.libreblock.gui.rendering.gui.hud.elements.HUDBuilder
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.renderer.drawable.AsyncDrawable
import org.libreblock.protocol.network.session.play.tick.TickUtil
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.tan
import kotlin.time.TimeSource

/** Totem item activation animation (spec entity/combat-visuals behavior 29), projected onto the HUD. */
class TotemActivationElement(guiRenderer: GUIRenderer) : Element(guiRenderer), LayoutedElement, AsyncDrawable {
    override val layoutOffset: Vec2f get() = Vec2f.EMPTY
    private var wasActive = false

    override fun drawAsync() {
        val active = context.session.let { it != null && it.totemActivation.active }
        if (active || wasActive) cacheUpToDate = false
        wasActive = active
    }

    override fun forceSilentApply() {
        _size = guiRenderer.scaledSize
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val session = context.session ?: return
        val totem = session.totemActivation
        val stack = totem.item ?: return
        val world = session.world
        val live = ((TimeSource.Monotonic.markNow() - session.player.lastTickTime) / TickUtil.TIME_PER_TICK).toFloat().clamp(0.0f, 1.0f)
        val partial = TotemActivation.worldPartialTick(world.ticks.frozen, world.ticks.steps, false, live, live)
        val size = guiRenderer.scaledSize
        val transform = totem.transform(partial, size.x, size.y) ?: return
        val distance = -transform.translation.z
        if (distance <= 0.0f) return
        val halfHeight = distance * tan((FieldOfView.HAND / 2.0f).rad)
        val halfWidth = halfHeight * size.x / size.y
        val itemHeight = size.y * transform.scale / (2.0f * halfHeight)
        val itemWidth = itemHeight * abs(cos(transform.rotateYDeg.rad))
        val centerX = size.x / 2.0f * (1.0f + transform.translation.x / halfWidth)
        val centerY = size.y / 2.0f * (1.0f - transform.translation.y / halfHeight)
        RawItemElement(guiRenderer, Vec2f(itemWidth, itemHeight), stack, null)
            .render(offset + Vec2f(centerX - itemWidth / 2.0f, centerY - itemHeight / 2.0f), consumer, options)
    }

    companion object : HUDBuilder<LayoutedGUIElement<TotemActivationElement>> {
        override val identifier = libreblock("totem_activation")

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<TotemActivationElement> {
            return LayoutedGUIElement(TotemActivationElement(guiRenderer))
        }
    }
}
