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

package org.libreblock.gui.rendering.gui.hud.elements.hotbar

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.Atlas.Companion.get
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.Pollable
import org.libreblock.gui.rendering.gui.elements.primitive.AtlasImageElement
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import java.util.Random

class HotbarAirElement(guiRenderer: GUIRenderer) : Element(guiRenderer), Pollable {
    private val atlas = guiRenderer.atlas[ATLAS]
    private val airBubble = atlas["bubble"]
    private val poppingAirBubble = atlas["popping"]
    private val emptyAirBubble = atlas["empty"]

    init {
        forceSilentApply()
    }

    private var air = HudSpec.Air(0, 0, 0, 0)
    private var underwater = false
    private var shown = false
    private var guiTick = 0L

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        if (!shown) return
        val right = guiRenderer.scaledSize.x.toInt() / 2 + 91
        val random = Random(HudSpec.healthSeed(guiTick))
        for (index in 1..10) {
            val x = right - (index - 1) * 8 - 9
            var y = air.line
            var element = airBubble
            if (index <= air.full) {
                element = airBubble
            } else if (air.popping != air.full && index == air.popping && underwater) {
                element = poppingAirBubble
            } else if (index > 10 - air.empty) {
                element = emptyAirBubble
                if (air.empty == 10 && guiTick % 2 == 0L) y += random.nextInt(2)
            }
            AtlasImageElement(guiRenderer, element).render(
                Vec2f(x.toFloat(), y.toFloat()), consumer, options,
            )
        }
    }

    override fun poll(): Boolean {
        val player = guiRenderer.context.requireSession().player
        val air = player.airSupply
        val underwater = player.physics.submersion.eye is WaterFluid
        val maximum = 300
        val mount = player.attachment.vehicle
        val mountRows = if (mount is LivingEntity && mount.attributes[MinecraftAttributes.MAX_HEALTH] >= 1.0f) {
            HudSpec.ceilDiv(HudSpec.mountHearts(mount.attributes[MinecraftAttributes.MAX_HEALTH].toFloat()), 10)
        } else {
            0
        }
        val metrics = HudSpec.air(
            guiRenderer.scaledSize.y.toInt(), maximum, air, underwater, mountRows,
        )
        val shown = underwater || air < maximum
        val full = if (shown) metrics else HudSpec.Air(0, 0, 0, 0)
        if (this.air == full && this.underwater == underwater && this.shown == shown) return false
        this.air = full
        this.underwater = underwater
        this.shown = shown
        return true
    }

    override fun forceSilentApply() {
        _size = if (!shown) {
            Vec2f.EMPTY
        } else {
            Vec2f(BUBBLE_SIZE.x + 8 * 9, BUBBLE_SIZE.y)
        }
        cacheUpToDate = false
    }

    override fun tick() {
        guiTick++
        apply()
    }

    companion object {
        val ATLAS = minecraft("hud/hotbar/air")
        private val BUBBLE_SIZE = Vec2i(9, 9)
    }
}
