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

package org.libreblock.gui.rendering.gui.hud.elements.hotbar.health

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.math.simple.FloatMath.rounded10
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.RGBColor.Companion.rgb
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Pollable
import org.libreblock.gui.rendering.gui.elements.primitive.AtlasImageElement
import org.libreblock.gui.rendering.gui.hud.elements.hotbar.AbstractHotbarHealthElement
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import java.lang.Float.max
import kotlin.math.ceil

class HotbarVehicleHealthElement(guiRenderer: GUIRenderer) : AbstractHotbarHealthElement(guiRenderer), Pollable {
    private val atlasManager = guiRenderer.atlas

    private val atlas = guiRenderer.atlas[HeartAtlas.ATLAS]?.let { VehicleHeartAtlas(it) }

    private var shown = false
    override var totalHealth = 0.0f
    override var totalMaxHealth = 0.0f

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        if (!shown) {
            return
        }
        if (text) {
            return super.forceRender(offset, consumer, options)
        }
        val hearts = HudSpec.mountHearts(totalMaxHealth)
        val current = ceil(totalHealth).toInt()
        val right = guiRenderer.scaledSize.x.toInt() / 2 + 91
        val base = guiRenderer.scaledSize.y.toInt() - 39
        for (index in 0 until hearts) {
            val row = index / 10
            val column = index % 10
            val x = right - column * 8 - 9
            val y = base - row * 10
            val position = Vec2f(x.toFloat(), y.toFloat())
            AtlasImageElement(guiRenderer, atlas?.getContainer(false)).render(position, consumer, options)
            val global = index * 2 + 1
            if (global < current) {
                AtlasImageElement(guiRenderer, atlas?.getHeart(false)).render(position, consumer, options)
            } else if (global == current) {
                AtlasImageElement(guiRenderer, atlas?.getHeart(true)).render(position, consumer, options)
            }
        }
    }

    override fun poll(): Boolean {
        val riddenEntity = guiRenderer.context.requireSession().player.attachment.vehicle
        if (riddenEntity == null || riddenEntity !is LivingEntity) {
            if (this.shown) {
                totalHealth = 0.0f
                totalMaxHealth = 0.0f
                this.shown = false
                return true
            }
            return false
        }

        val health = riddenEntity.health.toFloat()
        val maxHealth = max(0.0f, riddenEntity.attributes[MinecraftAttributes.MAX_HEALTH].toFloat())

        if (health == this.totalHealth && this.totalMaxHealth == maxHealth) {
            return false
        }
        this.totalHealth = health
        this.totalMaxHealth = maxHealth

        return true
    }

    override fun createText(): ChatComponent {
        return TextComponent("${totalHealth.rounded10} / ${totalMaxHealth.rounded10}").color(NORMAL_TEXT_COLOR)
    }

    override fun tick() {
        apply()
    }

    companion object {
        private val NORMAL_TEXT_COLOR = "#da662c".rgb()
    }
}
