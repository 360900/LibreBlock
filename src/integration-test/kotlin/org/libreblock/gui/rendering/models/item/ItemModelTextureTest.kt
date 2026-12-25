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

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import org.libreblock.gui.rendering.models.raw.light.GUILights
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.gui.rendering.textures.TextureTestUtil.prepare
import org.libreblock.gui.rendering.textures.TextureTestUtil.upload
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["rendering"])
class ItemModelTextureTest {
    private class Built(val context: RenderContext, val definition: ItemDefinition, val problems: Set<String>) {
        val baked get() = (definition.model as ItemModelNode.Model).baked!!
    }

    private fun build(model: String): Built {
        val context = EntityRendererTestUtil.create().context
        context.prepare(mapOf(
            minecraft("textures/item/stick.png") to png(16, 16, 0xFFFFFFFF.toInt()),
            minecraft("textures/block/stone.png") to png(16, 16, 0xFFFFFFFF.toInt()),
            minecraft("models/item/test.json") to model.toByteArray(),
            minecraft("items/test.json") to """{"model":{"type":"minecraft:model","model":"minecraft:item/test"}}""".toByteArray(),
        ), mutableMapOf())
        val models = ItemModels(context)
        models.load(context.requireSession().assets, listOf(minecraft("test")))
        context.upload()
        models.bake()
        return Built(context, models.definition(minecraft("test"))!!, models.problems[minecraft("item/test")]?.let { it.slots + it.textures } ?: emptySet())
    }

    private fun cube(first: String, second: String) = """{"textures":{"particle":"block/stone","a":"$first"},"elements":[{"from":[0,0,0],"to":[16,16,16],"faces":{"up":{"texture":"#a"},"down":{"texture":"$second"}}}]}"""
    private fun flat(textures: String) = """{"parent":"builtin/generated","textures":{$textures}}"""

    fun `an undefined face next to the items atlas breaks the whole item`() {
        assertTrue(build(cube("item/stick", "#x")).definition.broken)
    }

    fun `an undefined face next to the blocks atlas is only that face`() {
        val built = build(cube("block/stone", "#x"))
        assertFalse(built.definition.broken)
        assertEquals(built.baked.quads.size, 2)
        assertEquals(built.baked.quads.count { it.texture === built.context.textures.debugTexture }, 1)
        assertEquals(built.problems, setOf("#x"))
    }

    fun `an empty face name breaks the whole item`() {
        assertTrue(build(cube("block/stone", "")).definition.broken)
    }

    fun `flat models stop at the first undefined layer`() {
        val built = build(flat(""""layer0":"item/stick","layer1":"#x","layer2":"item/stick""""))
        assertFalse(built.definition.broken)
        assertEquals(built.baked.quads.map { it.tintIndex }.toSet(), setOf(0))
        assertEquals(built.problems, emptySet<String>())
    }

    fun `a flat layer with a missing texture breaks the whole item`() {
        val built = build(flat(""""layer0":"item/stick","layer1":"item/none""""))
        assertTrue(built.definition.broken)
        assertEquals(built.problems, setOf("minecraft:item/none"))
    }

    fun `without layer0 only the particle is missing`() {
        val built = build(flat(""""layer1":"item/stick""""))
        assertTrue(built.baked.quads.isEmpty())
        assertSame(built.baked.particle, built.context.textures.debugTexture)
        assertEquals(built.problems, setOf("particle"))
    }

    fun `a model whose parent does not exist keeps its own display`() {
        val built = build("""{"parent":"builtin/entity","gui_light":"front","textures":{"particle":"block/stone"},"display":{"fixed":{"rotation":[0,180,0],"translation":[-2,4,-5],"scale":[0.5,0.5,0.5]}}}""")
        assertFalse(built.definition.broken)
        assertEquals(built.baked.display!![DisplayPositions.FIXED]!!.scale, Vec3f(0.5f))
        assertEquals(built.baked.guiLight, GUILights.FRONT)
        assertSame(built.baked.particle, built.context.textures.model(minecraft("textures/block/stone.png")))
        assertEquals(built.baked.quads.map { it.texture }, List(6) { built.context.textures.debugTexture })
    }

    fun `a model whose parent does not exist keeps its own elements`() {
        val built = build(cube("block/stone", "#a").replaceFirst("{", """{"parent":"item/none","""))
        assertEquals(built.baked.quads.size, 2)
        assertTrue(built.baked.quads.none { it.texture === built.context.textures.debugTexture })
    }

    fun `a model whose parents loop is not used`() {
        val built = build("""{"parent":"item/test","gui_light":"front"}""")
        assertNull((built.definition.model as ItemModelNode.Model).baked) // drawn as the missing model
    }
}
