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

package org.libreblock.gui.rendering.models.block.state

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.models.ModelTestUtil
import org.libreblock.gui.rendering.models.ModelTestUtil.createAssets
import org.libreblock.gui.rendering.models.block.BlockModel
import org.libreblock.gui.rendering.models.block.state.apply.SingleBlockStateApply
import org.libreblock.gui.rendering.models.block.state.builder.BuilderApply
import org.libreblock.gui.rendering.models.block.state.builder.condition.AndCondition
import org.libreblock.gui.rendering.models.block.state.variant.SingleVariantBlockModel
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.Assert.expectThrows
import org.testng.annotations.Test

/** Blockstate files (rendering/terrain rules 1 to 7) */
@Test(groups = ["models"])
class BlockStateFileTest {
    private val furnace by lazy { IT.REGISTRIES.block[minecraft("furnace")]!! }

    private fun load(block: Block, json: String): DirectBlockModel {
        val loader = ModelTestUtil.createLoader()
        val assets = loader.createAssets(mapOf("block/a" to """{"ambientocclusion":false}""", "block/b" to """{"ambientocclusion":true}"""))
        assets.push(minecraft("blockstates/test.json"), json)
        return DirectBlockModel.deserialize(loader.block, block, assets.getOrNull(minecraft("blockstates/test.json"))!!.readJsonObject())
    }

    private fun Block.state(facing: String, lit: Boolean): BlockState = states.first { state -> state.properties.entries.all { (key, value) -> if (key.name == "facing") value.toString().lowercase() == facing else if (key.name == "lit") value == lit else true } }

    private fun DirectBlockModel.model(state: BlockState) = choose(state.properties)?.unsafeCast<SingleBlockStateApply>()?.model?.ambientOcclusion

    fun `overlapping selectors`() {
        val model = load(furnace, """{"variants":{"facing=north":{"model":"block/a"},"facing=north,lit=true":{"model":"block/b"}}}""")
        assertEquals(model.model(furnace.state("north", true)), true)
        assertEquals(model.model(furnace.state("north", false)), false)
        assertNull(model.choose(furnace.state("east", false).properties))
    }

    fun `empty selector matches every state`() {
        val model = load(furnace, """{"variants":{"":{"model":"block/a"}}}""")
        assertTrue(model is SingleVariantBlockModel)
    }

    fun `unknown selectors are skipped`() {
        val model = load(furnace, """{"variants":{"color=red":{"model":"block/a"},"lit=true":{"model":"block/b"}}}""")
        assertEquals(model.model(furnace.state("south", true)), true)
        assertNull(model.choose(furnace.state("south", false).properties))
    }

    fun `variant angles`() {
        val model = load(furnace, """{"variants":{"facing=north":{"model":"block/a","x":450,"y":-90},"facing=south":{"model":"block/a","x":180,"y":270,"uvlock":true}}}""")
        val north = model.choose(furnace.state("north", false).properties).unsafeCast<SingleBlockStateApply>()
        assertEquals(north.x, 1)
        assertEquals(north.y, 3)
        val south = model.choose(furnace.state("south", false).properties).unsafeCast<SingleBlockStateApply>()
        assertEquals(south.x, 2)
        assertEquals(south.y, 3)
        assertTrue(south.uvLock)
        expectThrows(IllegalArgumentException::class.java) { load(furnace, """{"variants":{"":{"model":"block/a","x":45}}}""") }
    }

    fun `neither variants nor multipart is an error`() {
        expectThrows(IllegalArgumentException::class.java) { load(furnace, """{}""") }
    }

    fun `negated terms`() {
        val condition = AndCondition.deserialize(furnace, mapOf("lit" to "!true|!false"))
        for (state in furnace.states) assertTrue(condition.matches(state.properties))
    }

    fun `or conditions`() {
        val condition = AndCondition.deserialize(furnace, mapOf("OR" to listOf(mapOf("lit" to "true"), mapOf("facing" to "east|west"))))
        assertTrue(condition.matches(furnace.state("west", false).properties))
        assertTrue(condition.matches(furnace.state("north", true).properties))
        assertFalse(condition.matches(furnace.state("north", false).properties))
    }

    fun `boolean condition values`() {
        val condition = AndCondition.deserialize(furnace, mapOf("lit" to true))
        assertTrue(condition.matches(furnace.state("north", true).properties))
        assertFalse(condition.matches(furnace.state("north", false).properties))
    }

    fun `unknown condition properties are errors`() {
        expectThrows(IllegalArgumentException::class.java) { AndCondition.deserialize(furnace, mapOf("color" to "red")) }
        expectThrows(IllegalArgumentException::class.java) { AndCondition.deserialize(furnace, mapOf("lit" to "maybe")) }
        expectThrows(IllegalArgumentException::class.java) { AndCondition.deserialize(furnace, mapOf("lit" to "true|")) }
    }

    fun `multiple packs merge blockstate assignments in pack order`() {
        val context = EntityRendererTestUtil.createContext()
        context.textures.loadDefaultTextures()
        val lower = MemoryAssetsManager()
        lower.push(minecraft("blockstates/furnace.json"), """{"variants":{"facing=north":{"model":"block/a"},"facing=south":{"model":"block/a"}}}""")
        lower.push(minecraft("models/block/a.json"), """{"ambientocclusion":false}""")
        lower.push(minecraft("models/block/b.json"), """{"ambientocclusion":true}""")
        val upper = MemoryAssetsManager()
        upper.push(minecraft("blockstates/furnace.json"), """{"variants":{"facing=north":{"model":"block/b"}}}""")
        context.models.block::assets.forceSet(PriorityAssetsManager(upper, lower))
        val prototype = context.models.block.loadState(furnace, minecraft("blockstates/furnace.json"))!!
        fun ambient(facing: String) = (prototype.model.choose(furnace.state(facing, false).properties) as SingleBlockStateApply).model.ambientOcclusion
        assertEquals(ambient("north"), true)
        assertEquals(ambient("south"), false)
    }

    fun `multiple packs merge multipart assignments in pack order`() {
        val context = EntityRendererTestUtil.createContext()
        context.textures.loadDefaultTextures()
        val lower = MemoryAssetsManager()
        lower.push(minecraft("blockstates/furnace.json"), """{"multipart":[{"apply":{"model":"block/a"}}]}""")
        lower.push(minecraft("models/block/a.json"), """{"ambientocclusion":false}""")
        lower.push(minecraft("models/block/b.json"), """{"ambientocclusion":true}""")
        val upper = MemoryAssetsManager()
        upper.push(minecraft("blockstates/furnace.json"), """{"variants":{"facing=north":{"model":"block/b"}}}""")
        context.models.block::assets.forceSet(PriorityAssetsManager(upper, lower))
        val prototype = context.models.block.loadState(furnace, minecraft("blockstates/furnace.json"))!!
        fun ambient(facing: String): Boolean = when (val apply = prototype.model.choose(furnace.state(facing, false).properties)) {
            is SingleBlockStateApply -> apply.model.ambientOcclusion
            is BuilderApply -> (apply.applies.single() as SingleBlockStateApply).model.ambientOcclusion
            else -> error("Unexpected apply $apply")
        }
        assertEquals(ambient("north"), true)
        assertEquals(ambient("south"), false)
    }

    /** The furnace with [files] as blockstate file of each pack, the highest first; model `a` has no ambient occlusion, `b` has. */
    private fun packs(vararg files: String, models: Map<String, String> = emptyMap()): DirectBlockModel {
        val context = EntityRendererTestUtil.createContext()
        context.textures.loadDefaultTextures()
        val packs = files.map { file -> MemoryAssetsManager().apply { push(minecraft("blockstates/furnace.json"), file) } }
        packs.last().push(minecraft("models/block/a.json"), """{"ambientocclusion":false}""")
        packs.last().push(minecraft("models/block/b.json"), """{"ambientocclusion":true}""")
        for ((name, model) in models) packs.last().push(minecraft("models/block/$name.json"), model)
        context.models.block::assets.forceSet(PriorityAssetsManager(*packs.toTypedArray()))
        return context.models.block.loadState(furnace, minecraft("blockstates/furnace.json"))!!.model
    }

    fun `an unreadable blockstate file leaves the other packs alone`() {
        val north = """{"variants":{"facing=north":{"model":"block/b"}}}"""
        val all = """{"variants":{"":{"model":"block/a"}}}"""
        val broken = listOf(
            """{"variants":""",
            """{}""",
            """{"variants":{}}""",
            """{"variants":{"":{"model":"block/b","x":45}}}""",
            """{"variants":{"":{"model":"block/b"}},"multipart":[{"when":{"color":"red"},"apply":{"model":"block/b"}}]}""",
        )
        for (file in broken) {
            for (packs in listOf(arrayOf(file, north, all), arrayOf(north, file, all), arrayOf(north, all, file))) {
                val model = packs(*packs)
                assertEquals(model.model(furnace.state("north", false)), true, file)
                assertEquals(model.model(furnace.state("south", false)), false, file)
            }
        }
    }

    fun `only unreadable blockstate files give the missing model`() {
        val model = packs("""{"variants":""", """{}""")
        for (state in furnace.states) assertNull(model.choose(state.properties))
    }

    fun `an unreadable model file only affects the states that use it`() {
        val lower = """{"variants":{"":{"model":"block/a"}}}"""
        val upper = """{"variants":{"facing=north":{"model":"block/broken"},"facing=south":{"model":"block/b"},"facing=east":{"model":"block/child"}}}"""
        for (broken in listOf("""{"elements":""", """{"elements":[{"from":[0,0,0],"to":[48,16,16],"faces":{"up":{"texture":"#all"}}}]}""")) {
            val model = packs(upper, lower, models = mapOf("broken" to broken, "child" to """{"parent":"block/broken","ambientocclusion":false}"""))
            fun of(facing: String) = (model.choose(furnace.state(facing, false).properties) as SingleBlockStateApply).model
            assertEquals(of("north").elements, BlockModel.MISSING.elements)
            assertEquals(of("east").elements, BlockModel.MISSING.elements)
            assertNull(of("south").elements)
            assertTrue(of("south").ambientOcclusion)
            assertNull(of("west").elements)
            assertFalse(of("west").ambientOcclusion)
        }
    }

    fun `multipart only assigns states without variant`() {
        val model = load(furnace, """{"variants":{"lit=true":{"model":"block/b"}},"multipart":[{"apply":{"model":"block/a"}},{"when":{"facing":"north"},"apply":{"model":"block/b"}}]}""")
        assertEquals(model.model(furnace.state("north", true)), true)
        val parts = model.choose(furnace.state("north", false).properties).unsafeCast<BuilderApply>().applies
        assertEquals(parts.size, 2)
        assertEquals(model.choose(furnace.state("east", false).properties).unsafeCast<BuilderApply>().applies.size, 1)
    }
}
