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

package org.libreblock.data.registries.item.behavior

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.Test
import org.libreblock.data.SoundCategories
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.chunk.light.engine.CheckSet
import org.libreblock.data.world.positions.BlockPosition
import java.util.Random
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PerItemPredictionsTest {

    private class TestItem(id: String, defaults: Map<String, Any?> = emptyMap()) : Item(minecraft(id)) {
        init {
            this.defaults = defaults
        }
    }

    private class CountingRandom(seed: Long = 42L) : Random(seed) {
        var floatDraws = 0
        var doubleDraws = 0
        var intDraws = 0

        override fun nextFloat(): Float {
            floatDraws++
            return super.nextFloat()
        }

        override fun nextDouble(): Double {
            doubleDraws++
            return super.nextDouble()
        }

        override fun nextInt(bound: Int): Int {
            intDraws++
            return super.nextInt(bound)
        }
    }

    @Test
    fun `bow power and release random draws test vectors`() {
        assertEquals(0.07f, PerItemPredictions.bowPower(2), 1e-6f)
        assertEquals(0.1075f, PerItemPredictions.bowPower(3), 1e-6f)
        assertEquals(1.0f, PerItemPredictions.bowPower(20), 1e-6f)

        val rng = CountingRandom()
        assertFalse(PerItemPredictions.releaseBow(heldTicks = 2, hasAmmo = true, levelRandom = rng))
        assertEquals(0, rng.floatDraws)

        assertTrue(PerItemPredictions.releaseBow(heldTicks = 20, hasAmmo = true, levelRandom = rng))
        assertEquals(1, rng.floatDraws)

        assertFalse(PerItemPredictions.releaseBow(heldTicks = 20, hasAmmo = false, levelRandom = rng))
        assertEquals(1, rng.floatDraws)
    }

    @Test
    fun `crossbow quick charge durations and zero charge time edge case`() {
        assertEquals(25, PerItemPredictions.crossbowChargeDuration(0))
        assertEquals(20, PerItemPredictions.crossbowChargeDuration(1))
        assertEquals(15, PerItemPredictions.crossbowChargeDuration(2))
        assertEquals(10, PerItemPredictions.crossbowChargeDuration(3))
        assertEquals(5, PerItemPredictions.crossbowChargeDuration(4))
        assertEquals(0, PerItemPredictions.crossbowChargeDuration(5))

        val crossbow = TestItem("crossbow")
        val qc5Loaded = ItemStack(
            crossbow,
            components = ItemComponents(
                added = mapOf(
                    minecraft("enchantments") to mapOf("minecraft:quick_charge" to 5),
                    minecraft("charged_projectiles") to listOf(mapOf("id" to "minecraft:arrow", "count" to 1)),
                ),
            ),
        )
        // Edge case: 0 / 0.0f = NaN -> false; 1 / 0.0f = +Inf -> true
        val random = Random(0)
        assertFalse(PerItemPredictions.releaseCrossbow(qc5Loaded, remainingTicks = 72000, random = random))
        assertTrue(PerItemPredictions.releaseCrossbow(qc5Loaded, remainingTicks = 71999, random = random))
    }

    @Test
    fun `trident riptide spin strength and launch test vectors`() {
        assertEquals(1.5f, PerItemPredictions.riptideSpinStrength(1))
        assertEquals(2.25f, PerItemPredictions.riptideSpinStrength(2))
        assertEquals(3.0f, PerItemPredictions.riptideSpinStrength(3))

        val trident = TestItem("trident", mapOf("minecraft:max_damage" to 250, "minecraft:damage" to 0))
        val launch = PerItemPredictions.releaseTrident(
            stack = ItemStack(trident),
            remainingTicks = 71990,
            riptideStrength = 3.0f,
            inWaterOrRain = true,
            ridingVehicle = false,
            onGround = true,
            yaw = 0.0f,
            pitch = 0.0f,
        )
        assertNotNull(launch)
        assertEquals(20, launch.spinTicks)
        assertEquals(8.0f, launch.spinDamage)
        assertEquals(1.1999999f.toDouble(), launch.groundLiftY)
        assertEquals(3.0, launch.velocityDelta.z, 1e-4)

        // Held < 10 ticks -> null
        assertNull(PerItemPredictions.releaseTrident(ItemStack(trident), 71991, 3.0f, true, false, false, 0f, 0f))
    }

    @Test
    fun `brush stroke ticks and dust particles test vector`() {
        val strokes = (200 downTo 170).filter { PerItemPredictions.isBrushStrokeTick(it) }
        assertEquals(listOf(196, 186, 176), strokes)

        val rng = CountingRandom(7L)
        val particles = PerItemPredictions.brushDustParticles(
            hitPoint = Vec3d(1.0, 65.0, 2.0),
            face = Directions.WEST,
            brushingHand = Hands.MAIN,
            mainArm = Arms.RIGHT,
            prevPitch = 0.0f,
            prevYaw = 0.0f,
            levelRandom = rng,
        )
        assertTrue(particles.size in 7..11)
        assertEquals(1, rng.intDraws)
        assertEquals(particles.size * 2, rng.doubleDraws)
        assertEquals(1.0 - 1.0E-6f.toDouble(), particles[0].position.x)
    }

    @Test
    fun `bundle drop ticks and offhand swing and extra random draw test vector`() {
        val dropTicks = (200 downTo 182).filter { PerItemPredictions.isBundleDropTick(it) }
        assertEquals(listOf(200, 188, 186, 184, 182), dropTicks)

        val bundleItem = TestItem("bundle")
        val stack = ItemStack(
            bundleItem,
            components = ItemComponents(
                added = mapOf(
                    minecraft("bundle_contents") to listOf(
                        mapOf("id" to "minecraft:stone", "count" to 1),
                        mapOf("id" to "minecraft:dirt", "count" to 1),
                        mapOf("id" to "minecraft:sand", "count" to 1),
                    ),
                ),
            ),
        )
        val rng = CountingRandom(99L)
        val sounds = mutableListOf<Triple<ResourceLocation, Float, Float>>()
        var mainHandSwings = 0

        val afterFirst = PerItemPredictions.tickBundle(
            stack = stack,
            remainingTicks = 200,
            selectedIndex = -1,
            levelRandom = rng,
            playRemoveSound = { s, v, p -> sounds += Triple(s, v, p) },
            swingMainHandDefault = { mainHandSwings++ },
        )
        assertNotNull(afterFirst)
        assertEquals(2, ItemData.templates(afterFirst, "minecraft:bundle_contents").size)
        assertEquals(1, sounds.size)
        assertEquals(minecraft("item.bundle.remove_one"), sounds[0].first)
        assertEquals(0.8f, sounds[0].second)
        assertEquals(1, mainHandSwings)
        // 1 draw for remove_one pitch + 1 extra draw for drop_contents
        assertEquals(2, rng.floatDraws)

        // Non-drop tick r = 199: nothing removed, no draws, no swing
        assertNull(
            PerItemPredictions.tickBundle(afterFirst, 199, -1, rng, { s, v, p -> sounds += Triple(s, v, p) }, { mainHandSwings++ }),
        )
        assertEquals(2, rng.floatDraws)
        assertEquals(1, mainHandSwings)
    }

    @Test
    fun `mace smash bonus test vectors`() {
        assertEquals(0.0f, PerItemPredictions.maceSmashBonus(1.5f, isFallFlying = false))
        assertEquals(12.0f, PerItemPredictions.maceSmashBonus(3.0f, isFallFlying = false))
        assertEquals(16.0f, PerItemPredictions.maceSmashBonus(5.0f, isFallFlying = false))
        assertEquals(24.0f, PerItemPredictions.maceSmashBonus(10.0f, isFallFlying = false))
        assertEquals(0.0f, PerItemPredictions.maceSmashBonus(10.0f, isFallFlying = true))
    }

    @Test
    fun `kinetic hit feedback throttle`() {
        assertTrue(PerItemPredictions.shouldPlayKineticHitFeedback(0L, Int.MIN_VALUE.toLong()))
        assertFalse(PerItemPredictions.shouldPlayKineticHitFeedback(10L, 0L))
        assertTrue(PerItemPredictions.shouldPlayKineticHitFeedback(11L, 0L))
    }

    @Test
    fun `per item prediction test vectors end crystal knowledge book name tag hanging armor stand minecart boat lily pad map snowball fishing rod`() {
        val endCrystal = TestItem("end_crystal")
        val ecRes1 = PerItemPredictions.useEndCrystalOnBlock(ItemStack(endCrystal, 2), "obsidian", aboveIsAir = true, entityInClearanceBox = false)
        assertEquals(UseResultKind.SUCCESS, ecRes1.kind)
        assertEquals(1, ecRes1.stack?.count)
        assertEquals(UseResultKind.FAIL, PerItemPredictions.useEndCrystalOnBlock(ItemStack(endCrystal, 1), "obsidian", aboveIsAir = true, entityInClearanceBox = true).kind)
        assertEquals(UseResultKind.FAIL, PerItemPredictions.useEndCrystalOnBlock(ItemStack(endCrystal, 1), "stone", aboveIsAir = true, entityInClearanceBox = false).kind)

        val knowledgeBook = TestItem("knowledge_book")
        val kbRes = PerItemPredictions.useKnowledgeBookAir(ItemStack(knowledgeBook, 1), infiniteMaterials = false)
        assertEquals(UseResultKind.FAIL, kbRes.kind)
        assertNull(kbRes.stack)

        val nameTag = TestItem("name_tag")
        val namedTag = ItemStack(nameTag, components = ItemComponents(added = mapOf(minecraft("custom_name") to "Moo")))
        assertEquals(UseResultKind.SUCCESS, PerItemPredictions.interactLivingEntity(namedTag, minecraft("cow"), true, { false }, { false }).kind)
        assertEquals(UseResultKind.PASS, PerItemPredictions.interactLivingEntity(namedTag, minecraft("player"), true, { false }, { false }).kind)
        assertEquals(UseResultKind.PASS, PerItemPredictions.interactLivingEntity(ItemStack(nameTag), minecraft("cow"), true, { false }, { false }).kind)

        val painting = TestItem("painting")
        val itemFrame = TestItem("item_frame")
        assertEquals(UseResultKind.FAIL, PerItemPredictions.useHangingEntityOnBlock(ItemStack(painting, 1), BlockPosition(0, 65, 0), Directions.UP, -64, 319, { true }) { true }.kind)
        val frameRes = PerItemPredictions.useHangingEntityOnBlock(ItemStack(itemFrame, 2), BlockPosition(0, 65, 0), Directions.UP, -64, 319, { true }) { true }
        assertEquals(UseResultKind.SUCCESS, frameRes.kind)
        assertEquals(1, frameRes.stack?.count)

        val armorStand = TestItem("armor_stand")
        assertEquals(UseResultKind.FAIL, PerItemPredictions.useArmorStandOnBlock(ItemStack(armorStand, 1), Directions.DOWN, obstructed = false).kind)
        val minecart = TestItem("minecart")
        assertEquals(UseResultKind.FAIL, PerItemPredictions.useMinecartOnBlock(ItemStack(minecart, 1), clickedIsRail = false, isMinecartEntityType = true).kind)

        val boat = TestItem("oak_boat")
        val boatRes = PerItemPredictions.useBoatAir(ItemStack(boat, 1), Vec3d(0.5, 62.9, 0.5), eyeInsidePickableEntity = false, isBoatEntityType = true, boatBoxCollides = false)
        assertEquals(UseResultKind.SUCCESS, boatRes.kind)
        assertEquals(1, boatRes.stack?.count)

        val lilyHit = PerItemPredictions.waterSurfacePlacementTarget(BucketBehavior.BlockHit(BlockPosition(0, 62, 0), Directions.UP))
        assertEquals(BlockPosition(0, 63, 0), lilyHit.position)

        assertEquals(UseResultKind.SUCCESS, PerItemPredictions.useEmptyMap().kind)

        // Snowball count 4 survival -> 1 float draw, hand count 3, success
        val snowball = TestItem("snowball")
        val snowRng = CountingRandom(1L)
        val handMap = mutableMapOf<Hands, ItemStack?>(Hands.MAIN to ItemStack(snowball, 4))
        val minimalCb = object : ItemUseCallbacks {
            override val state = ItemUseState()
            override val invulnerable = false
            override val infiniteMaterials = false
            override val foodLevel = 20
            override val saturation = 0.0f
            override val eyePosition = Vec3d.EMPTY
            override val pitch = 0.0f
            override val yaw = 0.0f
            override val playerRandom = Random(1L)
            override val inventory = SlotArrayInventoryOps(arrayOfNulls(4))
            override fun getHandStack(hand: Hands) = handMap[hand]
            override fun setHandStack(hand: Hands, stack: ItemStack?) { handMap[hand] = stack }
            override fun getEquipment(slot: EquipmentSlots) = null
            override fun setEquipment(slot: EquipmentSlots, stack: ItemStack?) = Unit
            override fun swingMainHandDefault() = Unit
            override fun playPlayerSound(sound: ResourceLocation, volume: Float, pitch: Float, category: SoundCategories) = Unit
            override fun playPlayerBoundSound(sound: ResourceLocation, volume: Float, pitch: Float, category: SoundCategories) = Unit
            override fun spawnConsumeParticle(particle: ConsumeParticle) = Unit
            override fun updateFood(food: Int, saturation: Float) = Unit
            override fun addEffect(effect: LocalStatusEffect) = Unit
            override fun addCooldown(group: ResourceLocation, ticks: Int) = Unit
            override fun resolveTemplate(template: ItemData.Template) = null
        }
        val snowRes = PerItemPredictions.useThrowable(minimalCb, Hands.MAIN, handMap[Hands.MAIN]!!, snowRng)
        assertEquals(UseResultKind.SUCCESS, snowRes.kind)
        assertEquals(1, snowRng.floatDraws)
        assertEquals(3, handMap[Hands.MAIN]?.count)

        for (name in listOf("egg", "blue_egg", "brown_egg")) {
            val random = CountingRandom(1L)
            handMap[Hands.OFF] = ItemStack(TestItem(name), 4)
            assertEquals(UseResultKind.SUCCESS, PerItemPredictions.useThrowable(minimalCb, Hands.OFF, handMap[Hands.OFF]!!, random).kind, name)
            assertEquals(1, random.floatDraws, name)
            assertEquals(3, handMap[Hands.OFF]?.count, name)
        }

        // Fishing rod -> 1 float draw, success
        val rodRng = CountingRandom(2L)
        assertEquals(UseResultKind.SUCCESS, PerItemPredictions.useFishingRod(rodRng).kind)
        assertEquals(1, rodRng.floatDraws)
    }


    @Test
    fun `lodestone tracker stores packed global position as long`() {
        val compass = TestItem("compass")
        val inventory = SlotArrayInventoryOps(arrayOfNulls(4))
        val result = PerItemPredictions.useCompassOnLodestone(
            stack = ItemStack(compass),
            dimension = minecraft("overworld"),
            position = BlockPosition(10, 64, -3),
            infiniteMaterials = false,
            inventory = inventory,
            swingMainHandDefault = {},
        )!!
        val tracker = result.components.added[minecraft("lodestone_tracker")] as Map<*, *>
        assertEquals(CheckSet.pack(10, 64, -3), tracker["position"])
        assertEquals(NeedleAngleCalculator.TargetPosition(minecraft("overworld"), BlockPosition(10, 64, -3)), NeedleAngleCalculator.lodestoneTarget(result))
    }

    @Test
    fun `armour lock follows the prevent_armor_change effect and falls back to binding by id`() {
        fun enchanted(id: String) = ItemStack(TestItem("iron_helmet"), components = ItemComponents(added = mapOf(minecraft("enchantments") to mapOf(id to 1))))
        assertTrue(PerItemPredictions.preventsArmorChange(enchanted("minecraft:binding_curse"), null))
        assertFalse(PerItemPredictions.preventsArmorChange(enchanted("minecraft:sticky"), null))
        assertFalse(PerItemPredictions.preventsArmorChange(ItemStack(TestItem("iron_helmet")), null))

        val data = mapOf<ResourceLocation, Any?>(
            minecraft("sticky") to mapOf("effects" to mapOf("minecraft:prevent_armor_change" to emptyMap<String, Any>())),
            minecraft("binding_curse") to mapOf("effects" to emptyMap<String, Any>()),
        )
        val ids = mapOf(7 to minecraft("sticky"), 8 to minecraft("binding_curse"))
        assertTrue(PerItemPredictions.preventsArmorChange(enchanted("minecraft:sticky"), data, ids::get))
        assertFalse(PerItemPredictions.preventsArmorChange(enchanted("minecraft:binding_curse"), data, ids::get))
        val byNetworkId = ItemStack(TestItem("iron_helmet"), components = ItemComponents(added = mapOf(minecraft("enchantments") to mapOf(7 to 1))))
        assertTrue(PerItemPredictions.preventsArmorChange(byNetworkId, data, ids::get))
        assertFalse(PerItemPredictions.preventsArmorChange(byNetworkId, null) { null })
        assertTrue(PerItemPredictions.preventsArmorChange(byNetworkId.copy(components = ItemComponents(added = mapOf(minecraft("enchantments") to mapOf(8 to 1)))), null, ids::get))
    }

    @Test
    fun `lodestone compass with infinite materials always inserts a single locked compass`() {
        val compass = TestItem("compass")
        val slots = arrayOfNulls<ItemStack>(4)
        val inventory = SlotArrayInventoryOps(slots)
        val stack = ItemStack(compass)
        repeat(2) {
            assertEquals(stack, PerItemPredictions.useCompassOnLodestone(stack, minecraft("overworld"), BlockPosition(1, 2, 3), infiniteMaterials = true, inventory = inventory, swingMainHandDefault = {}))
        }
        assertEquals(2, slots.filterNotNull().filter { minecraft("lodestone_tracker") in it.components.added }.sumOf { it.count })
    }

    @Test
    fun `hanging entity prerequisite then secondary order`() {
        val painting = TestItem("painting")
        val itemFrame = TestItem("item_frame")
        var secondaryCalls = 0
        var candidateCalls = 0
        fun check(stack: ItemStack, adjacent: BlockPosition, face: Directions, mayUse: Boolean = true, canPlace: Boolean = true): ItemUseOutcome =
            PerItemPredictions.useHangingEntityOnBlock(stack, adjacent, face, -64, 319, { secondaryCalls++; mayUse }) { candidateCalls++; canPlace }

        assertEquals(UseResultKind.FAIL, check(ItemStack(painting), BlockPosition(0, 65, 0), Directions.UP).kind)
        assertEquals(0, secondaryCalls)
        assertEquals(0, candidateCalls)

        assertEquals(UseResultKind.FAIL, check(ItemStack(itemFrame), BlockPosition(0, 320, 0), Directions.UP).kind)
        assertEquals(0, secondaryCalls)
        assertEquals(0, candidateCalls)

        assertEquals(UseResultKind.FAIL, check(ItemStack(itemFrame), BlockPosition(0, 65, 0), Directions.UP, mayUse = false).kind)
        assertEquals(1, secondaryCalls)
        assertEquals(0, candidateCalls)

        val consumed = check(ItemStack(itemFrame, 2), BlockPosition(0, 65, 0), Directions.UP, canPlace = false)
        assertEquals(UseResultKind.CONSUME, consumed.kind)
        assertEquals(2, consumed.stack?.count)

        val placed = check(ItemStack(itemFrame, 2), BlockPosition(0, 65, 0), Directions.UP)
        assertEquals(UseResultKind.SUCCESS, placed.kind)
        assertEquals(1, placed.stack?.count)
    }

    @Test
    fun `hanging entity boxes`() {
        val frame = PerItemPredictions.hangingBox(BlockPosition(0, 64, 0), Directions.NORTH)
        assertEquals(AABB(0.125, 64.125, 0.5 + 0.46875 - 0.03125, 0.875, 64.875, 1.0), frame)
        assertEquals(AABB(0.125, 64.0, 0.125, 0.875, 64.0625, 0.875), PerItemPredictions.hangingBox(BlockPosition(0, 64, 0), Directions.UP))

        val wide = PerItemPredictions.hangingBox(BlockPosition(0, 64, 0), Directions.NORTH, 2, 2)
        assertEquals(AABB(-1.0, 64.0, 0.9375, 1.0, 66.0, 1.0), wide)
        assertEquals(AABB(0.0, 64.0, 0.0, 1.0, 65.0, 0.0625), PerItemPredictions.hangingBox(BlockPosition(0, 64, 0), Directions.SOUTH, 1, 1))
        assertEquals(AABB(0.0, 64.0, -1.0, 0.0625, 65.0, 1.0), PerItemPredictions.hangingBox(BlockPosition(0, 64, 0), Directions.EAST, 2, 1))

        assertEquals(listOf(BlockPosition(-1, 64, 1), BlockPosition(-1, 65, 1), BlockPosition(0, 64, 1), BlockPosition(0, 65, 1)), PerItemPredictions.paintingSupport(wide, Directions.NORTH))
    }
}
