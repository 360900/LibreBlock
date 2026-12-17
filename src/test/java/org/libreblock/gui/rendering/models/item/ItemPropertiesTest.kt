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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.models.item.ItemTestUtil.json
import org.libreblock.gui.rendering.models.item.ItemTestUtil.stack
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.libreblock.data.container.stack.ItemComponents

class ItemPropertiesTest {
    private val env = TestEnvironment()

    private fun ctx(stack: ItemStack, owner: ItemOwnerView? = TestOwner(), context: DisplayContext = DisplayContext.GUI, level: ItemLevelView? = TestLevel(), seed: Int = 0) = ItemResolveContext(stack, context, level, owner, seed, env)

    private fun condition(text: String) = ItemConditionProperty.parse(json(text))
    private fun select(text: String) = ItemSelectProperty.parse(json(text))
    private fun range(text: String) = ItemRangeProperty.parse(json(text))

    private fun damaged(damage: Int, max: Int = 10, unbreakable: Boolean = false) = stack("tool", components = mapOf(ItemStackComponents.DAMAGE to damage, ItemStackComponents.MAX_DAMAGE to max) + if (unbreakable) mapOf(ItemStackComponents.UNBREAKABLE to Unit) else emptyMap())

    @Test
    fun `broken and damaged`() {
        val broken = condition("""{"property":"minecraft:broken"}""")
        val damaged = condition("""{"property":"minecraft:damaged"}""")
        assertTrue(broken.test(ctx(damaged(9))))
        assertFalse(broken.test(ctx(damaged(8))))
        assertFalse(broken.test(ctx(damaged(9, unbreakable = true))))
        assertFalse(damaged.test(ctx(damaged(0))))
        assertTrue(damaged.test(ctx(damaged(1))))
        assertFalse(damaged.test(ctx(stack("stick"))))
    }

    @Test
    fun `custom model data flags`() {
        val property = condition("""{"property":"minecraft:custom_model_data","index":1}""")
        assertTrue(property.test(ctx(stack("a", components = mapOf(ItemStackComponents.CUSTOM_MODEL_DATA to mapOf("flags" to listOf(false, true)))))))
        assertFalse(property.test(ctx(stack("a", components = mapOf(ItemStackComponents.CUSTOM_MODEL_DATA to mapOf("flags" to listOf(true)))))))
        assertThrows<ItemDefinitionParseException> { condition("""{"property":"minecraft:custom_model_data","index":-1}""") }
    }

    @Test
    fun `has component`() {
        val present = condition("""{"property":"minecraft:has_component","component":"minecraft:dyed_color"}""")
        val patched = condition("""{"property":"minecraft:has_component","component":"minecraft:dyed_color","ignore_default":true}""")
        assertTrue(present.test(ctx(stack("a", components = mapOf(ItemStackComponents.DYED_COLOR to 1)))))
        assertFalse(present.test(ctx(stack("a"))))
        assertTrue(patched.test(ctx(stack("a", removed = setOf(ItemStackComponents.DYED_COLOR)))))
        assertFalse(patched.test(ctx(stack("a"))))
    }

    @Test
    fun `identity conditions`() {
        val stack = stack("rod")
        assertTrue(condition("""{"property":"minecraft:selected"}""").test(ctx(stack, TestOwner(selected = stack))))
        assertFalse(condition("""{"property":"minecraft:selected"}""").test(ctx(stack, TestOwner(selected = stack("rod")))))
        assertFalse(condition("""{"property":"minecraft:selected"}""").test(ctx(stack, TestOwner(selected = stack, localPlayer = false))))
        assertTrue(condition("""{"property":"minecraft:carried"}""").test(ctx(stack, TestOwner(carried = stack))))
        assertTrue(condition("""{"property":"minecraft:using_item"}""").test(ctx(stack, TestOwner(useStack = stack))))
        assertFalse(condition("""{"property":"minecraft:using_item"}""").test(ctx(stack, TestOwner(useStack = stack, living = false))))
    }

    @Test
    fun `fishing rod cast uses the casting hand`() {
        val cast = condition("""{"property":"minecraft:fishing_rod/cast"}""")
        val main = stack("fishing_rod")
        val off = stack("fishing_rod")
        assertTrue(cast.test(ctx(main, TestOwner(fishing = true, mainHand = main, offHand = off))))
        assertFalse(cast.test(ctx(off, TestOwner(fishing = true, mainHand = main, offHand = off))))
        assertTrue(cast.test(ctx(off, TestOwner(fishing = true, mainHand = stack("stick"), offHand = off))))
        assertFalse(cast.test(ctx(main, TestOwner(fishing = false, mainHand = main))))
    }

    @Test
    fun `extended view needs the gui context`() {
        val property = condition("""{"property":"minecraft:extended_view"}""")
        env.shift = true
        assertTrue(property.test(ctx(stack("a"))))
        assertFalse(property.test(ctx(stack("a"), context = DisplayContext.GROUND)))
        env.shift = false
        assertFalse(property.test(ctx(stack("a"))))
    }

    @Test
    fun `keybind down`() {
        val property = condition("""{"property":"minecraft:keybind_down","keybind":"key.use"}""")
        assertFalse(property.test(ctx(stack("a"))))
        env.keys += "key.use"
        assertTrue(property.test(ctx(stack("a"))))
        assertThrows<ItemDefinitionParseException> { condition("""{"property":"minecraft:keybind_down","keybind":"key.unknown"}""") }
    }

    @Test
    fun `view entity`() {
        val property = condition("""{"property":"minecraft:view_entity"}""")
        assertTrue(property.test(ctx(stack("a"), owner = null)))
        assertFalse(property.test(ctx(stack("a"))))
        env.camera = true
        assertTrue(property.test(ctx(stack("a"), TestOwner(camera = true))))
        assertFalse(property.test(ctx(stack("a"), TestOwner(camera = false))))
        assertFalse(property.test(ctx(stack("a"), owner = null)))
        env.camera = false
        env.local = true
        assertTrue(property.test(ctx(stack("a"), TestOwner(localPlayer = true))))
    }

    @Test
    fun `select properties`() {
        val cmd = stack("a", components = mapOf(ItemStackComponents.CUSTOM_MODEL_DATA to mapOf("strings" to listOf("x", "y"))))
        assertEquals("y", select("""{"property":"minecraft:custom_model_data","index":1}""").get(ctx(cmd)))
        assertEquals(null, select("""{"property":"minecraft:custom_model_data","index":2}""").get(ctx(cmd)))
        assertEquals("right", select("""{"property":"minecraft:main_hand"}""").get(ctx(cmd)))
        assertEquals(null, select("""{"property":"minecraft:main_hand"}""").get(ctx(cmd, owner = null)))
        assertEquals("ground", select("""{"property":"minecraft:display_context"}""").get(ctx(cmd, context = DisplayContext.GROUND)))
        assertEquals(minecraft("the_end"), select("""{"property":"minecraft:context_dimension"}""").get(ctx(cmd, level = TestLevel(dimension = minecraft("the_end")))))
        assertEquals(null, select("""{"property":"minecraft:context_dimension"}""").get(ctx(cmd, level = null)))
        val states = stack("a", components = mapOf(ItemStackComponents.BLOCK_STATE to listOf(mapOf("name" to "facing", "value" to "north"))))
        assertEquals("north", select("""{"property":"minecraft:block_state","block_state_property":"facing"}""").get(ctx(states)))
        assertEquals(null, select("""{"property":"minecraft:block_state","block_state_property":"half"}""").get(ctx(states)))
        assertThrows<ItemDefinitionParseException> { select("""{"property":"minecraft:component","component":"minecraft:creative_slot_lock"}""") }
    }

    @Test
    fun `charge type`() {
        val property = select("""{"property":"minecraft:charge_type"}""")
        assertEquals("none", property.get(ctx(stack("crossbow"))))
        assertEquals("none", property.get(ctx(stack("crossbow", components = mapOf(ItemStackComponents.CHARGED_PROJECTILES to emptyList<Any>())))))
        val arrow = mapOf("id" to "minecraft:arrow")
        val rocket = mapOf("id" to "minecraft:firework_rocket")
        assertEquals("arrow", property.get(ctx(stack("crossbow", components = mapOf(ItemStackComponents.CHARGED_PROJECTILES to listOf(arrow))))))
        assertEquals("rocket", property.get(ctx(stack("crossbow", components = mapOf(ItemStackComponents.CHARGED_PROJECTILES to listOf(arrow, rocket))))))
        assertEquals("arrow", property.get(ctx(stack("crossbow", components = mapOf(ItemStackComponents.CHARGED_PROJECTILES to listOf(ItemStackTemplate(0, 1, ItemComponents.EMPTY)))))))
    }

    @Test
    fun `local time refreshes once per second`() {
        val property = ItemSelectProperty.LocalTime("HH:mm", "", "UTC")
        assertEquals("", property.getAt(0, 60_000))
        assertEquals("", property.getAt(-1, 60_000))
        assertEquals("00:01", property.getAt(1, 60_000))
        assertEquals("00:01", property.getAt(1001, 120_000))
        assertEquals("00:02", property.getAt(1002, 120_000))
        assertThrows<ItemDefinitionParseException> { ItemSelectProperty.LocalTime("HH", "", "Not/AZone") }
        assertThrows<ItemDefinitionParseException> { ItemSelectProperty.LocalTime("{{", "", null) }
    }

    @Test
    fun `damage and count ranges`() {
        assertEquals(0.5f, range("""{"property":"minecraft:damage"}""").get(ctx(damaged(5))))
        assertEquals(1.0f, range("""{"property":"minecraft:damage"}""").get(ctx(damaged(20))))
        assertEquals(10.0f, range("""{"property":"minecraft:damage","normalize":false}""").get(ctx(damaged(20))))
        assertTrue(range("""{"property":"minecraft:damage"}""").get(ctx(damaged(0, 0))).isNaN())
        assertEquals(0.0f, range("""{"property":"minecraft:damage","normalize":false}""").get(ctx(damaged(0, 0))))
        assertEquals(0.5f, range("""{"property":"minecraft:count"}""").get(ctx(stack("a", count = 32))))
        assertEquals(16.0f, range("""{"property":"minecraft:count","normalize":false}""").get(ctx(stack("a", count = 32, components = mapOf(ItemStackComponents.MAX_STACK_SIZE to 16)))))
        assertEquals(0.25f, range("""{"property":"minecraft:custom_model_data"}""").get(ctx(stack("a", components = mapOf(ItemStackComponents.CUSTOM_MODEL_DATA to mapOf("floats" to listOf(0.25f)))))))
        assertEquals(0.0f, range("""{"property":"minecraft:custom_model_data","index":3}""").get(ctx(stack("a"))))
    }

    @Test
    fun `use ranges`() {
        val stack = stack("crossbow")
        val owner = TestOwner(useStack = stack, remainingUseTicks = 72000 - 10)
        assertEquals(10.0f, range("""{"property":"minecraft:use_duration"}""").get(ctx(stack, owner)))
        assertEquals(71990.0f, range("""{"property":"minecraft:use_duration","remaining":true}""").get(ctx(stack, owner)))
        assertEquals(0.0f, range("""{"property":"minecraft:use_duration"}""").get(ctx(stack("crossbow"), owner)))
        assertEquals(71990.0f % 7.0f, range("""{"property":"minecraft:use_cycle","period":7}""").get(ctx(stack, owner)))
        assertThrows<ItemDefinitionParseException> { range("""{"property":"minecraft:use_cycle","period":0}""") }
        val pull = range("""{"property":"minecraft:crossbow/pull"}""")
        assertEquals(0.4f, pull.get(ctx(stack, owner)))
        assertEquals(0.4f, pull.get(ctx(stack("crossbow"), owner)))
        assertEquals(0.0f, pull.get(ctx(stack, owner = null)))
        assertEquals(0.0f, pull.get(ctx(stack("crossbow", components = mapOf(ItemStackComponents.CHARGED_PROJECTILES to listOf(mapOf("id" to "minecraft:arrow")))), owner)))
    }

    @Test
    fun `cooldown range needs a player owner`() {
        val property = range("""{"property":"minecraft:cooldown"}""")
        assertEquals(0.5f, property.get(ctx(stack("a"), TestOwner(cooldown = 0.5f))))
        assertEquals(0.0f, property.get(ctx(stack("a"), TestOwner(cooldown = 0.5f, player = false))))
    }

    @Test
    fun `bundle fullness`() {
        val property = range("""{"property":"minecraft:bundle/fullness"}""")
        assertEquals(0.5f, property.get(ctx(stack("bundle", components = mapOf(ItemStackComponents.BUNDLE_CONTENTS to listOf(stack("apple", count = 32)))))))
        assertEquals(0.0f, property.get(ctx(stack("bundle"))))
    }

    @Test
    fun `shelf seeds`() {
        assertEquals(1, BlockEntityRenderLogic.shelfSeed(BlockPosition(0, 0, 0), 1))
        assertEquals(12356, BlockEntityRenderLogic.shelfSeed(BlockPosition(1, 2, 3), 2))
        assertEquals(-64, BlockEntityRenderLogic.shelfSeed(BlockPosition(-1, 0, 0), 0))
    }

    @Test
    fun `daytime sun angle`() {
        assertEquals(0.78436f, ClientItemLevel.ease(0.75f), 1.0E-4f)
        assertEquals(0.21564f, ClientItemLevel.ease(0.25f), 1.0E-4f)
        assertEquals(0.0f, ClientItemLevel.sunAngle(6000), 1.0E-3f)
        assertEquals(180.0f, ClientItemLevel.sunAngle(18000), 1.0E-3f)
        assertEquals(282.4f, ClientItemLevel.sunAngle(0), 0.05f)
        assertEquals(77.6f, ClientItemLevel.sunAngle(12000), 0.05f)
        assertEquals(325.4f, ClientItemLevel.sunAngle(3000), 0.05f)
    }

    @Test
    fun `wobbler`() {
        val wobbler = ItemWobbler(0.9f, true)
        assertFalse(wobbler.due(0))
        assertTrue(wobbler.due(1))
        wobbler.update(1, 0.25f)
        assertEquals(0.0225f, wobbler.velocity, 1.0E-7f)
        assertEquals(0.0225f, wobbler.rotation, 1.0E-7f)
        assertFalse(wobbler.due(1))
        val direct = ItemWobbler(0.8f, false)
        assertTrue(direct.due(0))
        direct.update(0, 0.7f)
        assertEquals(0.7f, direct.rotation)
    }

    @Test
    fun `time sources`() {
        val owner = TestOwner()
        assertEquals(0.0f, ItemRangeProperty.Time(false, "daytime").get(ctx(stack("clock"), owner = null)))
        assertEquals(0.0f, ItemRangeProperty.Time(false, "daytime").get(ctx(stack("clock"), owner, level = null)))
        assertEquals(0.5f, ItemRangeProperty.Time(false, "daytime").get(ctx(stack("clock"), owner, level = TestLevel(sun = 180.0f))))
        assertEquals(0.375f, ItemRangeProperty.Time(false, "moon_phase").get(ctx(stack("clock"), owner, level = TestLevel(moonPhase = 3))))
        var draws = 0
        val random = ItemRangeProperty.Time(false, "random") { draws++; 0.1f }
        random.get(ctx(stack("clock"), owner))
        random.get(ctx(stack("clock"), owner))
        assertEquals(2, draws)
    }

    @Test
    fun `vector 22 and 23 compass without a target`() {
        val compass = ItemRangeProperty.Compass(false, "none") { 0.0f }
        assertEquals(0.618034f, compass.get(ctx(stack("compass"), seed = 1)), 1.0E-6f)
        assertEquals(0.236068f, compass.get(ctx(stack("compass"), seed = 2)), 1.0E-6f)
        assertEquals(0.0f, compass.get(ctx(stack("compass"), owner = null, seed = 1)))
    }

    @Test
    fun `compass towards a target`() {
        val compass = ItemRangeProperty.Compass(false, "spawn") { 0.0f }
        val owner = TestOwner(localPlayer = false, position = Vec3d(0.5, 64.0, 0.5))
        val level = TestLevel(spawnPosition = BlockPosition(10, 64, 0))
        assertEquals(0.75f, compass.get(ctx(stack("compass"), owner, level = level)), 1.0E-6f)
        owner.visualYaw = 90.0f
        assertEquals(0.5f, compass.get(ctx(stack("compass"), owner, level = level)), 1.0E-6f)
        val near = TestLevel(spawnPosition = BlockPosition(0, 64, 0))
        owner.position = Vec3d(0.5, 64.5, 0.5)
        assertEquals(ItemWobbler.posmod(ItemRangeProperty.Compass.hash(3), 1.0f), compass.get(ctx(stack("compass"), owner, level = near, seed = 3)), 1.0E-6f)
    }

    @Test
    fun `item frame visual yaw`() {
        assertEquals(-180.0f, frameYaw(Directions.SOUTH, 0))
        assertEquals(-90.0f, frameYaw(Directions.WEST, 0))
        assertEquals(0.0f, frameYaw(Directions.NORTH, 0))
        assertEquals(90.0f, frameYaw(Directions.EAST, 0))
        assertEquals(135.0f, frameYaw(Directions.EAST, 1))
        assertEquals(-135.0f, frameYaw(Directions.UP, 1))
        assertEquals(45.0f, frameYaw(Directions.DOWN, 1))
    }

    @Test
    fun `lodestone in another dimension is no target`() {
        val compass = ItemRangeProperty.Compass(false, "lodestone") { 0.0f }
        val tracker = mapOf("has_global_position" to true, "dimension" to minecraft("the_nether"), "position" to BlockPosition(10, 64, 0))
        val stack = stack("compass", components = mapOf(ItemStackComponents.LODESTONE_TRACKER to tracker))
        val owner = TestOwner(localPlayer = false, position = Vec3d(0.5, 64.0, 0.5))
        assertEquals(ItemWobbler.posmod(ItemRangeProperty.Compass.hash(1), 1.0f), compass.get(ctx(stack, owner, seed = 1)), 1.0E-6f)
        assertEquals(0.75f, compass.get(ctx(stack, owner, level = TestLevel(dimension = minecraft("the_nether")), seed = 1)), 1.0E-6f)
    }

    @Test
    fun `range parse errors`() {
        assertThrows<ItemDefinitionParseException> { range("""{"property":"minecraft:time","source":"sundial"}""") }
        assertThrows<ItemDefinitionParseException> { range("""{"property":"minecraft:compass"}""") }
        assertThrows<ItemDefinitionParseException> { range("""{"property":"minecraft:unknown"}""") }
    }
}
