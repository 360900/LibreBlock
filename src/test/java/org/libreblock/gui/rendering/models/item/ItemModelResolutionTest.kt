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

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.Registries
import org.libreblock.datafixer.DataFixer
import org.libreblock.gui.rendering.models.item.ItemTestUtil.stack
import org.libreblock.protocol.versions.Versions

class ItemModelResolutionTest {
    companion object {
        @JvmStatic
        @BeforeAll
        fun assets() {
            if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
            DataFixer.load()
        }
    }

    private val env = TestEnvironment()

    private fun models(state: ItemRenderState) = state.layers.map { it.model.toString() }

    private fun model(id: String) = """{"type":"minecraft:model","model":"$id"}"""

    private val bow = """{"model":{"type":"minecraft:condition","property":"minecraft:using_item",
        "on_true":{"type":"minecraft:range_dispatch","property":"minecraft:use_duration","scale":0.05,
          "entries":[{"threshold":0.65,"model":${model("minecraft:item/bow_pulling_1")}},{"threshold":0.9,"model":${model("minecraft:item/bow_pulling_2")}}],
          "fallback":${model("minecraft:item/bow_pulling_0")}},
        "on_false":${model("minecraft:item/bow")}}}"""

    private val bundle = """{"model":{"type":"minecraft:select","property":"minecraft:display_context","cases":[{"when":"gui","model":
        {"type":"minecraft:condition","property":"minecraft:bundle/has_selected_item",
         "on_true":{"type":"minecraft:composite","models":[${model("minecraft:item/bundle_open_back")},{"type":"minecraft:bundle/selected_item"},${model("minecraft:item/bundle_open_front")}]},
         "on_false":${model("minecraft:item/bundle")}}}],
        "fallback":${model("minecraft:item/bundle")}}}"""

    @Test
    fun `definition defaults`() {
        val definition = ItemDefinition.parse(ItemTestUtil.json("""{"model":{"type":"minecraft:empty"}}"""))
        assertTrue(definition.handAnimationOnSwap)
        assertFalse(definition.oversizedInGui)
        assertEquals(1.0f, definition.swapAnimationScale)
        assertThrows<ItemDefinitionParseException> { ItemDefinition.parse(ItemTestUtil.json("""{}""")) }
    }

    @Test
    fun `a bed is two block models and a door one flat model in every context`() {
        env.define("white_bed", """{"model":{"type":"minecraft:composite","models":[${model("minecraft:block/white_bed_head")},{"type":"minecraft:model","model":"minecraft:block/white_bed_foot","transformation":{"translation":[0,0,1]}}]}}""")
        env.define("oak_door", """{"model":${model("minecraft:item/oak_door")}}""")
        for (context in listOf(DisplayContext.FIXED, DisplayContext.GROUND, DisplayContext.GUI, DisplayContext.FIRST_PERSON_RIGHT_HAND)) {
            val bed = env.resolve(stack("white_bed"), context)
            assertEquals(listOf("minecraft:block/white_bed_head", "minecraft:block/white_bed_foot"), models(bed))
            assertEquals(1.0f, ItemTransform.transformPoint(bed.layers[1].localTransform, 0.0f, 0.0f, 0.0f).z)
            assertEquals(listOf("minecraft:item/oak_door"), models(env.resolve(stack("oak_door"), context)))
        }
    }

    @Test
    fun `vector 1 bow not in use`() {
        env.define("bow", bow)
        assertEquals(listOf("minecraft:item/bow"), models(env.resolve(stack("bow"))))
    }

    @Test
    fun `vector 2 bow pulling`() {
        env.define("bow", bow)
        val stack = stack("bow")
        val owner = TestOwner(useStack = stack)
        for ((elapsed, expected) in listOf(12 to "bow_pulling_0", 13 to "bow_pulling_1", 18 to "bow_pulling_2")) {
            owner.remainingUseTicks = 72000 - elapsed
            assertEquals(listOf("minecraft:item/$expected"), models(env.resolve(stack, owner = owner)))
        }
    }

    @Test
    fun `bow used through a copy is not in use`() {
        env.define("bow", bow)
        val stack = stack("bow")
        assertEquals(listOf("minecraft:item/bow"), models(env.resolve(stack, owner = TestOwner(useStack = stack("bow")))))
    }

    @Test
    fun `vector 3 range picks the last of equal thresholds`() {
        env.define("range", """{"model":{"type":"minecraft:range_dispatch","property":"minecraft:custom_model_data","entries":[
            {"threshold":0.0,"model":${model("minecraft:a")}},{"threshold":0.5,"model":${model("minecraft:b")}},{"threshold":0.5,"model":${model("minecraft:c")}}],
            "fallback":${model("minecraft:fallback")}}}""")
        for ((value, expected) in listOf(0.5f to "minecraft:c", 0.49f to "minecraft:a", -1.0f to "minecraft:fallback")) {
            val stack = stack("range", components = mapOf(ItemStackComponents.CUSTOM_MODEL_DATA to mapOf("floats" to listOf(value))))
            assertEquals(listOf(expected), models(env.resolve(stack)))
        }
    }

    @Test
    fun `range entry at zero wins over negative zero`() {
        env.define("range", """{"model":{"type":"minecraft:range_dispatch","property":"minecraft:custom_model_data","entries":[
            {"threshold":0.0,"model":${model("minecraft:zero")}},{"threshold":-0.0,"model":${model("minecraft:negative")}}]}}""")
        for (value in listOf(0.0f, -0.0f)) {
            assertEquals(listOf("minecraft:zero"), models(env.resolve(stack("range", components = mapOf(ItemStackComponents.CUSTOM_MODEL_DATA to mapOf("floats" to listOf(value)))))))
        }
    }

    @Test
    fun `range without entry and fallback is missing`() {
        env.define("range", """{"model":{"type":"minecraft:range_dispatch","property":"minecraft:count","normalize":false,"entries":[{"threshold":5,"model":${model("minecraft:five")}}]}}""")
        assertEquals(listOf("minecraft:builtin/missing"), models(env.resolve(stack("range", count = 2))))
        assertEquals(listOf("minecraft:five"), models(env.resolve(stack("range", count = 6))))
    }

    @Test
    fun `range with sixteen entries uses a binary search`() {
        val entries = (0 until 16).joinToString(",") { """{"threshold":$it,"model":${model("minecraft:m$it")}}""" }
        env.define("range", """{"model":{"type":"minecraft:range_dispatch","property":"minecraft:count","normalize":false,"entries":[$entries]}}""")
        assertEquals(listOf("minecraft:m7"), models(env.resolve(stack("range", count = 7))))
        assertEquals(listOf("minecraft:m15"), models(env.resolve(stack("range", count = 64))))
    }

    @Test
    fun `range value that is not a number goes to the fallback`() {
        env.define("range", """{"model":{"type":"minecraft:range_dispatch","property":"minecraft:damage","entries":[{"threshold":0,"model":${model("minecraft:a")}}],"fallback":${model("minecraft:fallback")}}}""")
        val stack = stack("range", components = mapOf(ItemStackComponents.MAX_DAMAGE to 0, ItemStackComponents.DAMAGE to 0))
        assertEquals(listOf("minecraft:fallback"), models(env.resolve(stack)))
    }

    @Test
    fun `vector 4 bundle with selected item`() {
        env.define("bundle", bundle)
        env.define("apple", """{"model":${model("minecraft:item/apple")}}""")
        val bundle = stack("bundle", components = mapOf(ItemStackComponents.BUNDLE_CONTENTS to listOf(stack("apple"))))
        bundle.bundleSelectedIndex = 0
        assertEquals(listOf("minecraft:item/bundle_open_back", "minecraft:item/apple", "minecraft:item/bundle_open_front"), models(env.resolve(bundle)))
        assertEquals(listOf("minecraft:item/bundle"), models(env.resolve(bundle, DisplayContext.GROUND)))
        bundle.bundleSelectedIndex = -1
        assertEquals(listOf("minecraft:item/bundle"), models(env.resolve(bundle)))
    }

    @Test
    fun `bundle selected item keeps its own transformation and overwrites only oversized`() {
        env.define("bundle", """{"model":{"type":"minecraft:composite","transformation":{"translation":[1,0,0]},"models":[{"type":"minecraft:bundle/selected_item"},${model("minecraft:item/bundle")}]},"swap_animation_scale":2.0}""")
        env.define("apple", """{"model":${model("minecraft:item/apple")},"oversized_in_gui":true,"swap_animation_scale":3.0}""")
        val bundle = stack("bundle", components = mapOf(ItemStackComponents.BUNDLE_CONTENTS to listOf(stack("apple"))))
        bundle.bundleSelectedIndex = 0
        val state = env.resolve(bundle)
        assertEquals(0.0f, state.layers[0].localTransform[0, 3])
        assertEquals(1.0f, state.layers[1].localTransform[0, 3])
        assertTrue(state.oversizedInGui)
        assertEquals(2.0f, state.swapAnimationScale)
    }

    @Test
    fun `hand animation on swap false is kept`() {
        env.define("instant", """{"model":${model("minecraft:item/instant")},"hand_animation_on_swap":false}""")
        assertFalse(env.resolve(stack("instant")).handAnimationOnSwap)
    }

    @Test
    fun `vector 6 no item model`() {
        env.define("stick", """{"model":${model("minecraft:item/stick")}}""")
        val state = env.resolve(stack("stick", removed = setOf(ItemStackComponents.ITEM_MODEL)))
        assertTrue(state.empty)
        assertEquals(ItemBounds.ZERO, state.bounds())
        assertTrue(env.resolve(null).empty)
    }

    @Test
    fun `item model component names the definition`() {
        env.define("custom", """{"model":${model("minecraft:item/custom")}}""")
        assertEquals(listOf("minecraft:item/custom"), models(env.resolve(stack("stick", components = mapOf(ItemStackComponents.ITEM_MODEL to "minecraft:custom")))))
    }

    @Test
    fun `select without case and fallback is missing`() {
        env.define("select", """{"model":{"type":"minecraft:select","property":"minecraft:custom_model_data","cases":[{"when":"a","model":${model("minecraft:a")}}]}}""")
        assertEquals(listOf("minecraft:builtin/missing"), models(env.resolve(stack("select"))))
    }

    @Test
    fun `a condition needs both models`() {
        fun condition(models: String) = ItemDefinition.parse(ItemTestUtil.json("""{"model":{"type":"minecraft:condition","property":"minecraft:broken",$models}}"""))
        condition(""""on_true":${model("minecraft:a")},"on_false":${model("minecraft:b")}""")
        assertThrows<ItemDefinitionParseException> { condition(""""on_true":${model("minecraft:a")}""") }
        assertThrows<ItemDefinitionParseException> { condition(""""on_false":${model("minecraft:b")}""") }
    }

    @Test
    fun `empty models have no layers, models without faces have one`() {
        val empty = """{"type":"minecraft:empty"}"""
        env.define("empty", """{"model":$empty}""")
        env.define("nested", """{"model":{"type":"minecraft:composite","models":[$empty,{"type":"minecraft:composite","models":[]}]}}""")
        env.define("mixed", """{"model":{"type":"minecraft:composite","models":[$empty,${model("minecraft:a")}]}}""")
        env.define("bundle", """{"model":{"type":"minecraft:bundle/selected_item"}}""")
        for ((item, layers) in listOf("empty" to 0, "nested" to 0, "bundle" to 0, "mixed" to 1)) assertEquals(layers, env.resolve(stack(item)).layers.size, item)
    }

    @Test
    fun `unknown definition resolves to missing`() {
        val state = env.resolve(stack("unknown"))
        assertEquals(listOf("minecraft:builtin/missing"), models(state))
        assertEquals(null, state.layers[0].display)
    }

    @Test
    fun `definition failing to bake is missing but keeps its properties`() {
        env.define("broken", """{"model":{"type":"minecraft:composite","models":[${model("minecraft:item/ok")},${model("minecraft:item/absent")}]},"swap_animation_scale":1.95}""") { if (it.path == "item/absent") null else ItemTestUtil.model(it) }
        val state = env.resolve(stack("broken"))
        assertEquals(listOf("minecraft:builtin/missing"), models(state))
        assertEquals(1.95f, state.swapAnimationScale)
    }

    @Test
    fun `a case naming a model that cannot be found is missing only in its place`() {
        env.define("map", """{"model":{"type":"minecraft:select","property":"minecraft:custom_model_data","cases":[{"when":"pack:chart","model":${model("pack:item/chart")}}],"fallback":${model("minecraft:item/map")}}}""") { if (it.namespace == "pack") env.missing else ItemTestUtil.model(it) }
        assertEquals(listOf("minecraft:item/map"), models(env.resolve(stack("map"))))
        assertEquals(listOf("minecraft:builtin/missing"), models(env.resolve(stack("map", components = mapOf(ItemStackComponents.CUSTOM_MODEL_DATA to mapOf("strings" to listOf("pack:chart")))))))
    }

    @Test
    fun `compass definition picks its sprite through range dispatch`() {
        val entries = (0..32).joinToString(",") { """{"threshold":${if (it == 0) 0.0f else it - 0.5f},"model":${model("minecraft:item/compass_%02d".format((16 + it) % 32))}}""" }
        fun range(target: String) = """{"type":"minecraft:range_dispatch","property":"minecraft:compass","target":"$target","scale":32.0,"entries":[$entries]}"""
        env.define("compass", """{"model":{"type":"minecraft:condition","property":"minecraft:has_component","component":"minecraft:lodestone_tracker","on_true":${range("lodestone")},"on_false":${range("spawn")}}}""")
        val owner = TestOwner(localPlayer = false, position = de.bixilon.kmath.vec.vec3.d.Vec3d(0.5, 64.0, 0.5))
        val level = TestLevel(spawnPosition = org.libreblock.data.world.positions.BlockPosition(10, 64, 0))
        assertEquals(listOf("minecraft:item/compass_08"), models(env.resolve(stack("compass"), DisplayContext.FIXED, owner, level)))
        owner.visualYaw = 90.0f
        assertEquals(listOf("minecraft:item/compass_00"), models(env.resolve(stack("compass"), DisplayContext.FIXED, owner, level)))
    }

    @Test
    fun `vector 7 clock in the nether`() {
        val thresholds = FloatArray(64) { if (it == 0) 0.0f else it - 0.5f }
        val time = ItemRangeProperty.Time(true, "random") { 0.25f }
        val range = ItemModelNode.RangeDispatch(time, 64.0f, thresholds, thresholds.map { ItemModelNode.Model(minecraft("item/clock_$it"), emptyList(), ItemTransform.IDENTITY) }, null, ItemTransform.IDENTITY)
        val select = ItemModelNode.Select(ItemSelectProperty.ContextDimension, mapOf(minecraft("overworld") to ItemModelNode.Empty), range, ItemTransform.IDENTITY)
        env.define("clock", ItemDefinition(select))
        val state = env.resolve(stack("clock"), level = TestLevel(dimension = minecraft("the_nether")))
        assertEquals(0.0225f, time.wobbler.rotation, 1.0E-7f)
        assertEquals(listOf("minecraft:item/clock_0.5"), models(state))
    }

    @Test
    fun `composite with one entry behaves as that entry with its transformation`() {
        env.define("one", """{"model":{"type":"minecraft:composite","transformation":{"translation":[0,2,0]},"models":[{"type":"minecraft:model","model":"minecraft:a","transformation":{"translation":[1,0,0]}}]}}""")
        val layer = env.resolve(stack("one")).layers.single()
        assertEquals(1.0f, layer.localTransform[0, 3])
        assertEquals(2.0f, layer.localTransform[1, 3])
        env.define("none", """{"model":{"type":"minecraft:composite","models":[]}}""")
        assertTrue(env.resolve(stack("none")).empty)
    }

    @Test
    fun `missing model fallback carries the transformation`() {
        env.define("select", """{"model":{"type":"minecraft:select","property":"minecraft:main_hand","transformation":{"translation":[0,0,3]},"cases":[{"when":"left","model":${model("minecraft:left")}}]}}""")
        val layer = env.resolve(stack("select")).layers.single()
        assertEquals(ItemModelResolver.MISSING, layer.model)
        assertEquals(3.0f, layer.localTransform[2, 3])
        assertEquals(listOf("minecraft:left"), models(env.resolve(stack("select"), owner = TestOwner(mainArm = org.libreblock.data.entities.entities.player.Arms.LEFT))))
    }

    @Test
    fun `select parse errors`() {
        assertThrows<ItemDefinitionParseException> { ItemModelNode.parse(ItemTestUtil.json("""{"type":"minecraft:select","property":"minecraft:display_context","cases":[]}""")) }
        assertThrows<ItemDefinitionParseException> { ItemModelNode.parse(ItemTestUtil.json("""{"type":"minecraft:select","property":"minecraft:display_context","cases":[{"when":["gui","fixed"],"model":{"type":"minecraft:empty"}},{"when":"gui","model":{"type":"minecraft:empty"}}]}""")) }
        assertThrows<ItemDefinitionParseException> { ItemModelNode.parse(ItemTestUtil.json("""{"type":"minecraft:select","property":"minecraft:display_context","cases":[{"when":[],"model":{"type":"minecraft:empty"}}]}""")) }
        assertThrows<ItemDefinitionParseException> { ItemModelNode.parse(ItemTestUtil.json("""{"type":"minecraft:unknown"}""")) }
    }

    @Test
    fun `identity lists`() {
        env.define("bow", bow)
        val stack = stack("bow")
        assertEquals(env.resolve(stack).identity, env.resolve(stack("bow")).identity)
        val owner = TestOwner(useStack = stack, remainingUseTicks = 72000 - 18)
        assertNotEquals(env.resolve(stack).identity, env.resolve(stack, owner = owner).identity)
        assertFalse(env.resolve(stack).animated)
        assertTrue(env.resolve(stack("bow", components = mapOf(ItemStackComponents.ENCHANTMENT_GLINT_OVERRIDE to true))).animated)
    }

    @Test
    fun `gui light of the first layer`() {
        env.define("flat", """{"model":${model("minecraft:item/flat")}}""") { ItemTestUtil.model(it, light = org.libreblock.gui.rendering.models.raw.light.GUILights.FRONT) }
        assertEquals(org.libreblock.gui.rendering.models.raw.light.GUILights.FRONT, env.resolve(stack("flat")).guiLight)
        assertEquals(org.libreblock.gui.rendering.models.raw.light.GUILights.FRONT, env.resolve(null).guiLight)
    }

    @Test
    fun `special model failing to bake is the missing model`() {
        env.define("head", """{"model":{"type":"minecraft:special","base":"minecraft:item/template_skull","transformation":{"translation":[0,1,0]},"model":{"type":"minecraft:head","kind":"unknown"}},"swap_animation_scale":2.0}""")
        val state = env.resolve(stack("head"))
        assertEquals(ItemModelResolver.MISSING, state.layers.single().model)
        assertEquals(1.0f, state.layers.single().localTransform[1, 3])
        assertEquals(2.0f, state.swapAnimationScale)
        env.define("skull", """{"model":{"type":"minecraft:special","base":"minecraft:item/template_skull","model":{"type":"minecraft:head","kind":"skeleton"}}}""")
        assertEquals(minecraft("head"), env.resolve(stack("skull")).layers.single().special)
        env.define("chest", """{"model":{"type":"minecraft:special","base":"minecraft:item/chest","model":{"type":"minecraft:chest"}}}""")
        assertEquals(ItemModelResolver.MISSING, env.resolve(stack("chest")).layers.single().model)
    }

    @Test
    fun `special model identity uses only the arguments it extracts`() {
        env.define("skull", """{"model":{"type":"minecraft:special","base":"minecraft:item/template_skull","model":{"type":"minecraft:head","kind":"skeleton"}}}""")
        assertEquals(
            env.resolve(stack("skull", components = mapOf(minecraft("lore") to listOf("a")))).identity,
            env.resolve(stack("skull", components = mapOf(minecraft("lore") to listOf("b")))).identity,
        )
        env.define("banner", """{"model":{"type":"minecraft:special","base":"minecraft:item/template_banner","model":{"type":"minecraft:banner","color":"white"}}}""")
        val pattern = mapOf("pattern" to "minecraft:creeper", "color" to 14)
        assertNotEquals(
            env.resolve(stack("banner")).identity,
            env.resolve(stack("banner", components = mapOf(minecraft("banner_patterns") to listOf(pattern)))).identity,
        )
        env.define("player_head", """{"model":{"type":"minecraft:special","base":"minecraft:item/template_skull","model":{"type":"minecraft:player_head"}}}""")
        assertNotEquals(
            env.resolve(stack("player_head", components = mapOf(minecraft("profile") to mapOf("name" to "a")))).identity,
            env.resolve(stack("player_head", components = mapOf(minecraft("profile") to mapOf("name" to "b")))).identity,
        )
    }

    private fun trimRegistries(vararg entries: String) = Registries(false, Versions.AUTOMATIC).apply {
        putSynced(minecraft("trim_material"), entries.map { minecraft(it) to null })
    }

    @Test
    fun `component select case values are decoded against the level registries`() {
        env.registries = Registries(false, Versions.AUTOMATIC).apply {
            putSynced(minecraft("enchantment"), listOf(minecraft("sharpness") to null))
        }
        env.define("select", """{"model":{"type":"minecraft:select","property":"minecraft:component","component":"minecraft:enchantments","cases":[{"when":{"sharpness":2},"model":${model("minecraft:enchanted")}}],"fallback":${model("minecraft:fallback")}}}""")
        val stack = stack("select", components = mapOf(ItemStackComponents.ENCHANTMENTS to mapOf(0 to 2)))
        assertEquals(listOf("minecraft:enchanted"), models(env.resolve(stack, level = TestLevel())))
    }

    @Test
    fun `registry dependent select cases are dropped and cached per level`() {
        env.define("trim", """{"model":{"type":"minecraft:select","property":"minecraft:trim_material","cases":[{"when":"minecraft:diamond","model":${model("minecraft:diamond_model")}}],"fallback":${model("minecraft:fallback")}}}""")
        val stack = stack("trim", components = mapOf(ItemStackComponents.TRIM to mapOf("material" to "minecraft:diamond")))
        val first = TestLevel()
        val second = TestLevel()
        env.registries = trimRegistries("diamond")
        assertEquals(listOf("minecraft:diamond_model"), models(env.resolve(stack, level = first)))
        env.registries = trimRegistries("gold")
        assertEquals(listOf("minecraft:fallback"), models(env.resolve(stack, level = second)))
        assertEquals(listOf("minecraft:diamond_model"), models(env.resolve(stack, level = first)))
    }

    @Test
    fun `registry dependent select cases re-decode after a registries revision change`() {
        env.define("trim", """{"model":{"type":"minecraft:select","property":"minecraft:trim_material","cases":[{"when":"minecraft:diamond","model":${model("minecraft:diamond_model")}}],"fallback":${model("minecraft:fallback")}}}""")
        val stack = stack("trim", components = mapOf(ItemStackComponents.TRIM to mapOf("material" to "minecraft:diamond")))
        val level = TestLevel()
        val registries = trimRegistries("diamond")
        env.registries = registries
        assertEquals(listOf("minecraft:diamond_model"), models(env.resolve(stack, level = level)))
        registries.putSynced(minecraft("trim_material"), listOf(minecraft("gold") to null))
        assertEquals(listOf("minecraft:fallback"), models(env.resolve(stack, level = level)))
    }

    @Test
    fun `trim material cases fail when the registry is absent or empty`() {
        env.define("trim", """{"model":{"type":"minecraft:select","property":"minecraft:trim_material","cases":[{"when":"minecraft:diamond","model":${model("minecraft:diamond_model")}}],"fallback":${model("minecraft:fallback")}}}""")
        val stack = stack("trim", components = mapOf(ItemStackComponents.TRIM to mapOf("material" to "minecraft:diamond")))
        env.registries = Registries(false, Versions.AUTOMATIC)
        assertEquals(listOf("minecraft:fallback"), models(env.resolve(stack, level = TestLevel())))
        env.registries = trimRegistries()
        assertEquals(listOf("minecraft:fallback"), models(env.resolve(stack, level = TestLevel())))
    }

    @Test
    fun `potion contents select case decodes like the stack component`() {
        env.registries = Registries(false, Versions.AUTOMATIC).apply {
            potion.addItem(minecraft("swiftness"), 0)
        }
        env.define("select", """{"model":{"type":"minecraft:select","property":"minecraft:component","component":"minecraft:potion_contents","cases":[{"when":{"potion":"minecraft:swiftness"},"model":${model("minecraft:potion")}}],"fallback":${model("minecraft:fallback")}}}""")
        val contents = mapOf("potion_id" to 0, "custom_color" to null, "custom_effects" to emptyList<Any>(), "custom_name" to null)
        val stack = stack("select", components = mapOf(ItemStackComponents.POTION_CONTENTS to contents))
        assertEquals(listOf("minecraft:potion"), models(env.resolve(stack, level = TestLevel())))
    }

    @Test
    fun `particle draw`() {
        env.define("flat", """{"model":${model("minecraft:item/flat")}}""")
        assertEquals(null, env.resolve(null).particle(java.util.Random(0)))
    }
}
