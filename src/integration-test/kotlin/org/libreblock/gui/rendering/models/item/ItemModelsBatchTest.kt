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

package org.libreblock.gui.rendering.models.item

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.pack.DefinitionAssets
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.glint.GlintManager
import org.libreblock.gui.rendering.models.loader.ItemLoader
import org.libreblock.gui.rendering.models.loader.ModelLoader
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.gui.rendering.textures.TextureTestUtil.prepare
import org.libreblock.gui.rendering.textures.TextureTestUtil.upload
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertThrows
import org.testng.annotations.Test

@Test(groups = ["rendering"])
class ItemModelsBatchTest {
    private val apple = mapOf(
        minecraft("textures/item/apple.png") to png(16, 16, 0xFFFFFFFF.toInt()),
        minecraft("models/item/apple.json") to """{"parent":"builtin/generated","textures":{"layer0":"minecraft:item/apple"}}""".toByteArray(),
        minecraft("items/apple.json") to """{"model":{"type":"minecraft:model","model":"minecraft:item/apple"}}""".toByteArray(),
    )

    fun `a later batch keeps the models baked before`() {
        val context = EntityRendererTestUtil.create().context
        context.prepare(listOf("apple", "stick").flatMap { name ->
            listOf(
                minecraft("textures/item/$name.png") to png(16, 16, 0xFFFFFFFF.toInt()),
                minecraft("models/item/$name.json") to """{"parent":"builtin/generated","textures":{"layer0":"minecraft:item/$name"}}""".toByteArray(),
                minecraft("items/$name.json") to """{"model":{"type":"minecraft:model","model":"minecraft:item/$name"}}""".toByteArray(),
            )
        }.toMap(), mutableMapOf())
        val models = ItemModels(context)
        fun baked(name: String) = (models.definition(minecraft(name))!!.model as ItemModelNode.Model).baked
        val assets = context.requireSession().assets
        models.load(assets, listOf(minecraft("apple")))
        context.upload()
        models.bake()
        val apple = baked("apple")
        assertNotNull(apple)
        models.load(assets, listOf(minecraft("stick")))
        context.textures.static.load(null)
        context.textures.static.upload(null)
        models.bake()
        assertSame(baked("apple"), apple)
        assertNotNull(baked("stick"))
    }

    /** Runs [action] on an interrupted thread; the flag is taken by whoever stops */
    private fun interrupted(action: () -> Unit) {
        Thread.currentThread().interrupt()
        try {
            assertThrows(InterruptedException::class.java) { action() }
        } finally {
            Thread.interrupted()
        }
    }

    fun `a cancelled reload loads and bakes no more items`() {
        val context = EntityRendererTestUtil.create().context
        context.prepare(apple, mutableMapOf())
        val models = ItemModels(context)
        val assets = context.requireSession().assets
        interrupted { models.load(assets, listOf(minecraft("apple"))) }
        assertNull(models.definition(minecraft("apple")))

        models.load(assets, listOf(minecraft("apple")))
        context.upload()
        interrupted { models.bake() }
        fun baked() = (models.definition(minecraft("apple"))!!.model as ItemModelNode.Model).baked
        assertNull(baked())
        models.bake()
        assertNotNull(baked())
    }

    fun `a cancelled reload keeps the drawn items`() {
        val context = EntityRendererTestUtil.create().context
        context.prepare(apple, mutableMapOf())
        context::glint.forceSet(GlintManager(context))
        val loader = ItemLoader(ModelLoader(context))
        val definitions = DefinitionAssets(context.requireSession().assets)
        val drawn = loader.models
        interrupted { loader.load(definitions, null) }
        loader.load(definitions, null)
        context.upload()
        interrupted { loader.bake(null) }
        assertSame(loader.models, drawn)
    }

    fun `malformed files break only their own item`() {
        val context = EntityRendererTestUtil.create().context
        fun item(name: String) = minecraft("items/$name.json") to """{"model":{"type":"minecraft:model","model":"minecraft:item/$name"}}""".toByteArray()
        context.prepare(mapOf(
            minecraft("items/apple.json") to "{".toByteArray(),
            item("bowl"),
            minecraft("models/item/bowl.json") to "{".toByteArray(),
            item("stick"),
            minecraft("textures/item/stick.png") to png(16, 16, 0xFFFFFFFF.toInt()),
            minecraft("models/item/stick.json") to """{"parent":"builtin/generated","textures":{"layer0":"minecraft:item/stick"}}""".toByteArray(),
        ), mutableMapOf())
        val models = ItemModels(context)
        fun baked(name: String) = (models.definition(minecraft(name))!!.model as ItemModelNode.Model).baked
        models.load(context.requireSession().assets, listOf(minecraft("apple"), minecraft("bowl"), minecraft("stick")))
        context.upload()
        models.bake()
        assertNull(models.definition(minecraft("apple")))
        assertFalse(models.definition(minecraft("bowl"))!!.broken)
        assertNull(baked("bowl"))
        assertNotNull(baked("stick"))
    }
}
