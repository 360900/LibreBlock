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

package org.libreblock.gui.rendering.particle

import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.particle.data.ItemParticleData
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.RenderTestUtil.setRenderingCurrent
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.particle.types.ItemPieceParticle
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.gui.rendering.textures.TextureTestUtil.argb
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.gui.rendering.textures.TextureTestUtil.prepare
import org.libreblock.gui.rendering.textures.TextureTestUtil.upload
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** The item particle sprite is one engine-source draw over the model layers. */
@Test(groups = ["particle"])
class ItemParticleSpriteTest {

    private fun model(id: String) = """{"parent":"builtin/generated","textures":{"layer0":"$id"}}""".toByteArray()

    fun `item particle picks a model layer with the engine source`() {
        val red = 0xFFFF0000.toInt()
        val blue = 0xFF0000FF.toInt()
        val context = EntityRendererTestUtil.createContext()
        context.prepare(mapOf(
            minecraft("textures/item/a.png") to png(16, 16, red),
            minecraft("textures/item/b.png") to png(16, 16, blue),
            minecraft("items/apple.json") to """{"model":{"type":"minecraft:composite","models":[{"type":"minecraft:model","model":"minecraft:item/a"},{"type":"minecraft:model","model":"minecraft:item/b"}]}}""".toByteArray(),
            minecraft("models/item/a.json") to model("item/a"),
            minecraft("models/item/b.json") to model("item/b"),
        ), mutableMapOf<ResourceLocation, ByteArray>())
        val models = context.models.item.models
        models.load(context.requireSession().assets, context.requireSession().registries)
        context.upload()
        models.bake()

        val session = ParticleTestUtil.session()
        val apple = session.registries.item[minecraft("apple")]!!
        val type = ParticleTestUtil.type(session, "item")
        val data = ItemParticleData(ItemStackTemplate(session.registries.item.getId(apple), 1, ItemComponents.EMPTY), ItemStack(apple), type)
        val engine = ParticleTestUtil.Scripted(1)
        val previous = Rendering.current
        try {
            setRenderingCurrent(context)
            val particle = ParticleTestUtil.create(session, "item", 0.5, 64.5, 0.5, data = data, engine = engine) as ItemPieceParticle
            assertEquals(engine.draws, 1)
            assertEquals((particle.texture as Texture).argb(0, 0), blue)
        } finally {
            setRenderingCurrent(previous)
        }
    }
    fun `missing item sprite uses the items atlas missing sprite`() {
        val context = EntityRendererTestUtil.createContext()
        context.prepare(mapOf(minecraft("textures/item/a.png") to png(16, 16, 0xFFFFFFFF.toInt())), mutableMapOf<ResourceLocation, ByteArray>())
        context.textures.static.sprite(TextureAtlasType.ITEMS, MissingTexture.ID)
        context.upload()
        val session = ParticleTestUtil.session()
        val previous = Rendering.current
        try {
            setRenderingCurrent(context)
            val texture = ParticleWorld.itemSprite(session, null, null, ParticleTestUtil.Scripted()) as Texture
            assertEquals(texture.atlas, TextureAtlasType.ITEMS)
            assertEquals(texture.sprite?.id, MissingTexture.ID)
            assertEquals(texture.sprite, context.textures.atlases!![TextureAtlasType.ITEMS]!!.missingSprite)
        } finally {
            setRenderingCurrent(previous)
        }
    }

    fun `a selected item layer without a particle sprite uses the items atlas fallback`() {
        val context = EntityRendererTestUtil.createContext()
        val session = context.requireSession()
        context.prepare(mapOf(
            minecraft("textures/item/a.png") to png(16, 16, 0xFFFFFFFF.toInt()),
            minecraft("items/apple.json") to """
                {"model":{"type":"minecraft:composite","models":[
                    {"type":"minecraft:model","model":"minecraft:item/a"},
                    {"type":"minecraft:model","model":"minecraft:item/no_particle"},
                    {"type":"minecraft:model","model":"minecraft:item/missing_particle"},
                    {"type":"minecraft:model","model":"minecraft:item/missing_model"}
                ]}}
            """.trimIndent().toByteArray(),
            minecraft("models/item/a.json") to model("item/a"),
            minecraft("models/item/no_particle.json") to """{"elements":[]}""".toByteArray(),
            minecraft("models/item/missing_particle.json") to """{"elements":[],"textures":{"particle":"item/unavailable"}}""".toByteArray(),
        ), mutableMapOf())
        context.textures.static.sprite(TextureAtlasType.ITEMS, MissingTexture.ID)
        val models = context.models.item.models
        models.load(session.assets, listOf(minecraft("apple")))
        context.upload()
        models.bake()

        val stack = ItemStack(session.registries.item[minecraft("apple")]!!)
        val previous = Rendering.current
        try {
            setRenderingCurrent(context)
            val missing = context.textures.atlases!![TextureAtlasType.ITEMS]!!.missingSprite
            for (layer in 1..3) {
                val engine = ParticleTestUtil.Scripted(layer)
                val texture = ParticleWorld.itemSprite(session, stack.item, stack, engine) as Texture
                assertEquals(engine.draws, 1, "layer $layer")
                assertEquals(texture.atlas, TextureAtlasType.ITEMS, "layer $layer")
                assertEquals(texture.sprite, missing, "layer $layer")
            }
        } finally {
            setRenderingCurrent(previous)
        }
    }

}
