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
import org.libreblock.data.registries.effects.other.OtherEffect
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.Atlas
import org.libreblock.gui.rendering.gui.atlas.Atlas.Companion.get
import org.libreblock.gui.rendering.gui.atlas.AtlasElement
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.Pollable
import org.libreblock.gui.rendering.gui.elements.primitive.AtlasImageElement
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import java.util.Random

class HotbarHungerElement(guiRenderer: GUIRenderer) : Element(guiRenderer), Pollable {
    private val atlas = HungerAtlas(guiRenderer.atlas[ATLAS])

    private var hungerEffect = false
    private var guiTick = 0L

    private var hunger = 0
    private var saturation = 0.0f


    init {
        _size = Vec2f(HUNGER_CONTAINERS, 1) * HUNGER_SIZE + Vec2f(1, 0)
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val right = guiRenderer.scaledSize.x.toInt() / 2 + 91
        val base = guiRenderer.scaledSize.y.toInt() - 39
        val random = Random(HudSpec.healthSeed(guiTick))
        for (icon in 0 until 10) {
            val y = base + HudSpec.foodShake(random, saturation, hunger, guiTick)
            val x = right - icon * 8 - 9
            val position = Vec2f(x.toFloat(), y.toFloat())
            AtlasImageElement(guiRenderer, atlas.getContainer(hungerEffect)).render(position, consumer, options)
            val full = 2 * icon + 1 < hunger
            val half = 2 * icon + 1 == hunger
            if (full || half) {
                AtlasImageElement(guiRenderer, atlas.getHunger(half, hungerEffect)).render(position, consumer, options)
            }
        }
    }

    override fun forceSilentApply() {
        cacheUpToDate = false
    }

    override fun tick() {
        guiTick++
        apply()
    }

    override fun poll(): Boolean {
        val healthCondition = guiRenderer.context.requireSession().player.healthCondition

        val hunger = healthCondition.hunger
        val saturation = healthCondition.saturation

        val hungerEffect = guiRenderer.context.requireSession().player.effects[OtherEffect.Hunger] != null

        if (this.hunger == hunger && this.saturation == saturation && this.hungerEffect == hungerEffect) {
            return false
        }

        this.hunger = hunger
        this.saturation = saturation
        this.hungerEffect = hungerEffect

        return true
    }

    private class HungerAtlas(atlas: Atlas?) {
        private val container = arrayOf(atlas["container"], atlas["container_hunger"])
        private val saturation = arrayOf(atlas["container_saturation_half"], atlas["container_saturation_full"])
        private val hunger = arrayOf(arrayOf(atlas["full"], atlas["half"]), arrayOf(atlas["full_hunger"], atlas["half_hunger"]))

        fun getHunger(half: Boolean, hunger: Boolean): AtlasElement? = this.hunger[if (hunger) 1 else 0][if (half) 1 else 0]
        fun getContainer(hunger: Boolean): AtlasElement? = container[if (hunger) 1 else 0]
        fun getSaturationContainer(half: Boolean): AtlasElement? = saturation[if (half) 0 else 1]
    }

    companion object {
        val ATLAS = libreblock("hud/hotbar/hunger")
        const val MAX_HUNGER = 20
        private const val HUNGER_CONTAINERS = MAX_HUNGER / 2
        private val HUNGER_SIZE = Vec2i(8, 9)
    }
}
