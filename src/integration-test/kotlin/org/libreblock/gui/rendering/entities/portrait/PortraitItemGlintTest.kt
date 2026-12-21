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

package org.libreblock.gui.rendering.entities.portrait

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.monster.Zombie
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.createEntity
import org.libreblock.gui.rendering.glint.ItemGlint
import org.libreblock.gui.rendering.gui.mesh.DummyGuiVertexConsumer
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.gui.rendering.textures.TextureTestUtil.prepare
import org.libreblock.gui.rendering.textures.TextureTestUtil.upload
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["entities", "rendering"])
class PortraitItemGlintTest {
    fun `portrait item special foil keeps its decal uv`() {
        val entities = EntityRendererTestUtil.create()
        val session = entities.session
        val context = entities.context
        context.prepare(mapOf(
            minecraft("textures/item/clock.png") to png(16, 16, 0xFFFFFFFF.toInt()),
            minecraft("models/item/clock.json") to """{"parent":"builtin/generated","textures":{"layer0":"minecraft:item/clock"}}""".toByteArray(),
            minecraft("items/clock.json") to """{"model":{"type":"minecraft:model","model":"minecraft:item/clock"}}""".toByteArray(),
        ), mutableMapOf())
        val models = context.models.item.models
        models.load(context.requireSession().assets, session.registries)
        context.upload()
        models.bake()
        val zombie = entities.createEntity(Zombie)
        zombie.equipment[EquipmentSlots.MAIN_HAND] = ItemStack(session.registries.item[minecraft("clock")]!!, components = ItemComponents(mapOf(minecraft("enchantment_glint_override") to true)))
        val quads = EntityPortrait(entities, zombie).quads(EntityPortrait.Pose(0.0f, 0.0f, 0.0f))
        val glinted = quads.filter { it.glint and ItemGlint.SPECIAL != 0 }
        assertTrue(glinted.isNotEmpty())
        assertTrue(glinted.all { it.glintUV != null })
        val received = ArrayList<FloatArray>()
        val consumer = object : GuiVertexConsumer by DummyGuiVertexConsumer() {
            override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?, glintUV: FloatArray?) {
                if (glintUV != null) received += glintUV
            }
        }
        GuiPortrait.draw(quads, GuiPortrait.follow(0, 0, 100, 100, 30.0f, 0.9f, 0.0f), 0, 0, 100, 100, Vec2f.EMPTY, 1.0f, consumer, null)
        assertTrue(received.isNotEmpty())
    }
}
