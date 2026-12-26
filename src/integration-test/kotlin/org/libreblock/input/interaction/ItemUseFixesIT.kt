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
package org.libreblock.input.interaction

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.camera.target.TargetHandler
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.SoundCategories
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.vehicle.Minecart
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.BlockPredicates
import org.libreblock.data.registries.item.behavior.BlockTransformerBehavior
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.registries.item.behavior.ItemTooltipGenerator
import org.libreblock.data.registries.item.behavior.ItemUseLifecycle
import org.libreblock.data.registries.item.behavior.PlayerInventoryOps
import org.libreblock.data.registries.item.behavior.UseResultKind
import org.libreblock.data.registries.misc.event.world.LevelEventTestUtil
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.audio.AbstractAudioPlayer
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPositionUtil.center
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.input.interaction.InteractionSpecUtil.create
import org.libreblock.input.interaction.InteractionSpecUtil.entity
import org.libreblock.input.interaction.InteractionSpecUtil.item
import org.libreblock.input.interaction.InteractionSpecUtil.spawn
import org.libreblock.input.interaction.InteractionSpecUtil.stone
import org.libreblock.input.interaction.InteractionSpecUtil.tags
import org.libreblock.input.interaction.use.UseHandler
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP.ParticleStatuses
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.Random
import kotlin.math.abs

/** Regression tests for the client item behavior and use-gap audit findings. */
@Test(groups = ["interaction"])
class ItemUseFixesIT {
    class Sounds : AbstractAudioPlayer {
        val played = ArrayList<Pair<ResourceLocation, Long?>>()
        override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) { played += sound to seed }
        override fun stopAll() = Unit
        override fun stop(sound: ResourceLocation) = Unit
    }
    private class CountingRandom(private val values: List<Int> = emptyList()) : Random(0L) {
        val bounds = ArrayList<Int>()
        private var index = 0
        override fun nextInt(bound: Int): Int {
            bounds += bound
            return (values.getOrNull(index++) ?: 0).coerceIn(0, bound - 1)
        }
    }
    private fun modern(pitch: Float = 0.0f) = create(pitch = pitch).apply { session.registries.parent = CreativeTestUtil.vanilla }
    private fun LocalPlayerEntity.stack(name: String, count: Int = 1, components: Map<String, Any?> = emptyMap()) =
        ItemStack(item(session, name), count, components = ItemComponents(components.mapKeys { minecraft(it.key) }))
    private fun LocalPlayerEntity.useOn(position: BlockPosition, face: Directions, hand: Hands = Hands.MAIN): UseHandler.Results {
        val target = BlockTarget(position.center + Vec3d(face.vectord.x * 0.5, face.vectord.y * 0.5, face.vectord.z * 0.5), 1.0, face, session.world[position]!!, null, position)
        return session.camera.interactions.use.predictions.useOn(target, hand, items.inventory[hand]!!)
    }
    private fun PlaySession.state(name: String, vararg properties: Pair<String, String>): BlockState {
        val block = registries.block[minecraft(name)]!!
        return block.states.first { state -> properties.all { (key, value) -> with(BlockPredicates) { state.value(key) } == value } && (properties.isNotEmpty() || state == block.states.default) }
    }

    fun `wheat seeds plant the crop but harvested wheat does not`() {
        val player = modern()
        val session = player.session
        session.tags("supports_crops" to setOf("farmland"))
        session.world.dimension = session.world.dimension.copy(light = true, skyLight = true)
        val soil = BlockPosition(0, 63, 2)
        val crop = soil + Directions.UP
        val farmland = session.state("farmland")
        session.world[soil] = farmland
        val target = BlockTarget(Vec3d(0.5, 63.9375, 2.5), 2.0, Directions.UP, farmland, null, soil)
        val use = session.camera.interactions.use

        val wheat = player.stack("wheat")
        player.items.inventory[Hands.MAIN] = wheat
        assertEquals(use.useOn(target, Hands.MAIN), UseHandler.Results.PASS)
        assertNull(session.world[crop])
        assertSame(player.items.inventory[Hands.MAIN], wheat)

        player.items.inventory[Hands.MAIN] = player.stack("wheat_seeds")
        assertEquals(use.useOn(target, Hands.MAIN), UseHandler.Results.SUCCESS)
        assertEquals(session.world[crop], session.state("wheat", "age" to "0"))
        assertNull(player.items.inventory[Hands.MAIN])
    }

    fun `bucket fluid replaceability uses the legacy solid flag`() {
        fun place(target: String): BlockState? {
            val player = modern()
            val session = player.session
            player.forceTeleport(Vec3d(0.5, 64.0, 0.5))
            player.physics.forceSetRotation(EntityRotation(0.0f, 0.0f))
            val hit = BlockPosition(0, 65, 2)
            val targetPosition = BlockPosition(0, 65, 1)
            session.world[hit] = stone(session)
            session.world[targetPosition] = session.state(target)
            val bucket = player.stack("water_bucket")
            player.items.inventory[Hands.MAIN] = bucket
            session.camera.interactions.use.predictions.useItem(Hands.MAIN, bucket)
            return session.world[targetPosition]
        }
        assertEquals(place("white_carpet")?.block?.identifier, minecraft("water"))
        assertEquals(place("oak_pressure_plate")?.block?.identifier, minecraft("oak_pressure_plate"))
    }

    fun `bucket douse smoke is forced on the minimal particle setting`() {
        val player = modern(pitch = 90f)
        val session = player.session
        // The shared test profiles must not carry Minimal into other tests.
        session::profiles.forceSet(createProfiles())
        val (particles, _) = LevelEventTestUtil.setup(session)
        session.profiles.particle.status = ParticleStatuses.MINIMAL
        val random = CountingRandom(List(20) { 1 })
        LevelEventTestUtil.setRandom(session, random)
        session.world[BlockPosition(0, 63, 0)] = session.state("campfire", "lit" to "true", "facing" to "north", "signal_fire" to "false", "waterlogged" to "false")
        val bucket = player.stack("water_bucket")
        player.items.inventory[Hands.MAIN] = bucket
        assertEquals(session.camera.interactions.use.predictions.useItem(Hands.MAIN, bucket).kind, UseResultKind.SUCCESS)
        assertEquals(random.bounds, List(20) { 10 })
        assertEquals(particles.spawns.size, 20)
        assertTrue(particles.spawns.all { it.type == minecraft("campfire_cosy_smoke") })
    }

    fun `bucket pickup of an unsurvivable drained block leaves air`() {
        val player = modern(pitch = 90f)
        val session = player.session
        val position = BlockPosition(0, 63, 0)
        session.world[position] = session.state("lantern", "hanging" to "false", "waterlogged" to "true")
        val bucket = player.stack("bucket")
        player.items.inventory[Hands.MAIN] = bucket
        val outcome = session.camera.interactions.use.predictions.useItem(Hands.MAIN, bucket)
        assertEquals(outcome.kind, UseResultKind.SUCCESS)
        assertNull(session.world[position])
    }

    fun `a glass bottle fills from every block that holds water`() {
        val blocks = listOf("seagrass" to arrayOf(), "tall_seagrass" to arrayOf("half" to "lower"), "kelp" to arrayOf("age" to "0"), "kelp_plant" to arrayOf(), "bubble_column" to arrayOf("drag" to "true"))
        for ((name, properties) in blocks) for (corner in if (name == "seagrass") listOf(false, true) else listOf(false)) {
            val label = if (corner) "$name beside its outline" else name
            val player = modern(pitch = 90f)
            if (corner) player.forceTeleport(Vec3d(0.05, 64.0, 0.05))
            val session = player.session
            val sounds = Sounds().also { session.world.audio = it }
            val position = BlockPosition(0, 63, 0)
            session.world[position] = session.state(name, *properties)
            if (corner) assertNull(session.camera.target.fluidRay(TargetHandler.FluidModes.NONE) as? BlockTarget, label)
            val bottle = player.stack("glass_bottle")
            player.items.inventory[Hands.MAIN] = bottle
            assertEquals(session.camera.interactions.use.predictions.useItem(Hands.MAIN, bottle).kind, UseResultKind.SUCCESS, label)
            val potion = player.items.inventory[Hands.MAIN]
            assertEquals(potion?.item?.identifier, minecraft("potion"), label)
            val contents = potion?.components?.get(minecraft("potion_contents")) as Map<*, *>
            assertEquals(session.registries.potion.getOrNull((contents["potion_id"] as Number).toInt()), minecraft("water"), label)
            assertEquals(contents["custom_effects"], emptyList<Any>(), label)
            assertNull(contents["custom_color"], label)
            assertEquals(sounds.played.map { it.first }, listOf(minecraft("item.bottle.fill")), label)
        }
    }

    fun `a glass bottle passes over a flowing water cell`() {
        val player = modern(pitch = 90f)
        val session = player.session
        val sounds = Sounds().also { session.world.audio = it }
        session.world[BlockPosition(0, 63, 0)] = session.state("water", "level" to "3")
        val bottle = player.stack("glass_bottle")
        player.items.inventory[Hands.MAIN] = bottle
        assertEquals(session.camera.interactions.use.predictions.useItem(Hands.MAIN, bottle).kind, UseResultKind.PASS)
        assertSame(player.items.inventory[Hands.MAIN], bottle)
        assertEquals(sounds.played, emptyList<Any>())
    }

    fun `local insertion order and damaged stack merge gate`() {
        val player = modern()
        val inventory = player.items.inventory
        player.items.hotbar = 2
        val stoneStack = ItemStack(item(player.session, "stone"), 60)
        for (slot in intArrayOf(2, 40, 0, 5)) inventory.setInventoryItem(slot, stoneStack)
        assertTrue(PlayerInventoryOps(inventory).insert(ItemStack(item(player.session, "stone"), 10), false))
        assertEquals(listOf(2, 40, 0, 5).map { inventory.getInventoryItem(it)?.count }, listOf(64, 64, 62, 60))
        val damagedPlayer = modern()
        val damagedInventory = damagedPlayer.items.inventory
        val damaged = ItemStack(
            item(damagedPlayer.session, "stone"), 1,
            components = ItemComponents(added = mapOf(minecraft("max_damage") to 10, minecraft("damage") to 1, minecraft("max_stack_size") to 10)),
        )
        damagedInventory.setInventoryItem(5, damaged)
        assertTrue(PlayerInventoryOps(damagedInventory).insert(damaged, false))
        assertEquals(listOf(5, 0).map { damagedInventory.getInventoryItem(it)?.count }, listOf(1, 1))
    }
    fun `bundle use removes selected stack`() {
        val player = modern()
        val session = player.session
        val bundle = ItemStack(
            item(session, "bundle"),
            components = ItemComponents(added = mapOf(minecraft("bundle_contents") to listOf(
                mapOf("id" to "minecraft:stone", "count" to 1), mapOf("id" to "minecraft:dirt", "count" to 1),
            ))),
        ).apply { bundleSelectedIndex = 1 }
        player.items.inventory[Hands.MAIN] = bundle
        player.itemUse.start(Hands.MAIN, bundle, 200)
        session.camera.interactions.use.predictions.tick()
        val left = ItemData.templates(player.items.inventory[Hands.MAIN]!!, "minecraft:bundle_contents")
        assertEquals(left.size, 1)
        assertEquals((left.single() as Map<*, *>)["id"], "minecraft:stone")
    }

    fun `brush uses previous rotation and skips fire particles`() {
        val player = modern(pitch = 90f)
        val session = player.session
        val (particles, _) = LevelEventTestUtil.setup(session)
        val sounds = Sounds().also { session.world.audio = it }
        val position = BlockPosition(0, 63, 0)
        val brush = player.stack("brush")
        player.items.inventory[Hands.MAIN] = brush
        player.physics.oldRotation = EntityRotation(90f, 0f)
        session.world[position] = stone(session)
        player.itemUse.start(Hands.MAIN, brush, 200)
        val predictions = session.camera.interactions.use.predictions
        repeat(5) { predictions.tick() }
        assertTrue(particles.spawns.size in 7..11)
        assertTrue(particles.spawns.any { it.velocity.z > 0.0 })
        assertEquals(sounds.played.single().first, minecraft("item.brush.brushing.generic"))
        particles.spawns.clear()
        sounds.played.clear()
        session.world[position] = session.state("fire")
        player.physics.oldRotation = EntityRotation(90f, 0f)
        player.itemUse.stop()
        player.itemUse.start(Hands.MAIN, brush, 200)
        repeat(5) { predictions.tick() }
        assertTrue(particles.spawns.isEmpty())
        assertEquals(sounds.played.single().first, minecraft("item.brush.brushing.generic"))
    }
    fun `remote living entity use captures duration and stops on hand type change`() {
        val session = modern().session
        val pig: LivingEntity = session.spawn(Pig, Vec3d(0.5, 64.0, 0.5))
        val shield = ItemStack(item(session, "shield"), components = ItemComponents(added = mapOf(minecraft("blocks_attacks") to mapOf("block_delay_seconds" to 0.25f))))
        pig.equipment[EquipmentSlots.MAIN_HAND] = shield
        pig.data[LivingEntity.LIVING_FLAGS_DATA] = 0x01
        assertEquals(pig.usingHand, Hands.MAIN)
        assertEquals(pig.usingItem?.item, shield.item)
        assertFalse(pig.isBlocking)
        repeat(5) { pig.tick() }
        assertTrue(pig.isBlocking)
        assertEquals(pig.usingTicks, 5)
        pig.equipment[EquipmentSlots.MAIN_HAND] = ItemStack(item(session, "apple"))
        pig.tick()
        assertNull(pig.usingHand)
        assertNull(pig.usingItem)
        assertEquals(pig.usingTicks, 0)
    }

    fun `remote living entity eating emits consume particles`() {
        val session = modern().session
        val (particles, _) = LevelEventTestUtil.setup(session)
        val pig: LivingEntity = session.spawn(Pig, Vec3d(0.5, 64.0, 0.5))
        pig.equipment[EquipmentSlots.MAIN_HAND] = ItemStack(item(session, "apple"))
        pig.data[LivingEntity.LIVING_FLAGS_DATA] = 0x01
        repeat(8) { pig.tick() }
        assertTrue(particles.spawns.isEmpty())
        pig.tick()
        assertEquals(particles.spawns.size, 5)
        repeat(4) { pig.tick() }
        assertEquals(particles.spawns.size, 10)
    }

    fun `another player's brush makes dust by its head yaw and no sound`() {
        val session = modern().session
        val (particles, _) = LevelEventTestUtil.setup(session)
        val sounds = Sounds().also { session.world.audio = it }
        session.world[BlockPosition(3, 63, 4)] = stone(session)
        val other = RemotePlayerEntity(session, IT.REGISTRIES.entityType[PlayerEntity]!!, EntityData(session), Vec3d(4.5, 64.0, 4.5), EntityRotation(0.0f, 60.0f), PlayerAdditional("Dummy")).apply { init() }
        session.world.entities.add(77, null, other)
        other.setHeadRotation(90.0f)
        other.oldHeadYaw = 90.0f
        other.equipment[EquipmentSlots.MAIN_HAND] = ItemStack(item(session, "brush"))
        other.data[LivingEntity.LIVING_FLAGS_DATA] = 0x01
        repeat(4) { other.tick() }
        assertTrue(particles.spawns.isEmpty())
        other.tick()
        assertTrue(particles.spawns.size in 7..11)
        assertTrue(particles.spawns.all { abs(it.velocity.x) < 1.0E-4 })
        assertTrue(particles.spawns.any { it.velocity.z > 0.0 })
        repeat(10) { other.tick() }
        assertTrue(particles.spawns.size in 14..22)
        assertTrue(sounds.played.isEmpty())
        session.world[BlockPosition(3, 63, 4)] = null
        other.tick()
        assertNull(other.usingHand)
    }

    fun `ender eye only succeeds on an empty portal frame`() {
        val player = modern()
        val session = player.session
        val position = BlockPosition(3, 64, 3)
        session.world[position] = session.state("end_portal_frame", "eye" to "false")
        player.items.inventory[Hands.MAIN] = player.stack("ender_eye")
        assertEquals(player.useOn(position, Directions.UP), UseHandler.Results.SUCCESS)
        session.world[position] = session.state("end_portal_frame", "eye" to "true")
        assertEquals(player.useOn(position, Directions.UP), UseHandler.Results.PASS)
    }

    fun `use remainder is not inserted while used stack is non-empty`() {
        val player = modern()
        val session = player.session
        session.tags("convertible_to_mud" to setOf("dirt"))
        val position = BlockPosition(3, 64, 3)
        session.world[position] = session.state("dirt")
        val potion = ItemStack(item(session, "potion"), 2, components = ItemComponents(added = mapOf(minecraft("potion_contents") to mapOf("potion_id" to 0, "custom_effects" to emptyList<Any>()))))
        player.items.inventory[Hands.MAIN] = potion
        val target = BlockTarget(position.center + Vec3d(0.0, 0.5, 0.0), 1.0, Directions.UP, session.world[position]!!, null, position)
        assertEquals(session.camera.interactions.use.useOn(target, Hands.MAIN), UseHandler.Results.SUCCESS)
        assertEquals(player.items.inventory[Hands.MAIN]?.item?.identifier, minecraft("potion"))
        assertEquals(player.items.inventory[Hands.MAIN]?.count, 1)
        assertTrue((0..45).none { player.items.inventory.items[it]?.item?.identifier == minecraft("glass_bottle") })
    }
    fun `transform sound draws from the level sound-seed source`() {
        val player = modern()
        val session = player.session
        val sounds = Sounds().also { session.world.audio = it }
        session.registries.putSynced(minecraft("block_transformer"), listOf(minecraft("shovel") to listOf(mapOf(
            "block_state_provider" to mapOf("id" to "minecraft:dirt"), "sound" to "minecraft:item.shovel.flatten",
        ))))
        val position = BlockPosition(3, 64, 3)
        session.world[position] = stone(session)
        player.items.inventory[Hands.MAIN] = player.stack("iron_shovel", components = mapOf("block_transformer" to "minecraft:shovel"))
        session.world.soundSeeds.setSeed(7L)
        assertEquals(player.useOn(position, Directions.UP), UseHandler.Results.SUCCESS)
        assertEquals(sounds.played.single().second, Random(7L).nextLong())
    }

    fun `filled map on a banner ignores its block transformer`() {
        val player = modern()
        val session = player.session
        val sounds = Sounds().also { session.world.audio = it }
        session.tags("banners" to setOf("white_banner"))
        session.registries.putSynced(minecraft("block_transformer"), listOf(minecraft("map_test") to listOf(mapOf(
            "block_state_provider" to mapOf("id" to "minecraft:dirt"), "sound" to "minecraft:item.shovel.flatten",
        ))))
        val position = BlockPosition(3, 64, 3)
        session.world[position] = session.state("white_banner")
        player.items.inventory[Hands.MAIN] = player.stack("filled_map", components = mapOf("block_transformer" to "minecraft:map_test"))
        assertEquals(player.useOn(position, Directions.UP), UseHandler.Results.SUCCESS)
        assertTrue(sounds.played.isEmpty())
        session.world[position] = stone(session)
        assertEquals(player.useOn(position, Directions.UP), UseHandler.Results.SUCCESS)
        assertEquals(sounds.played.size, 1)
    }

    fun `ender eye aimed at a portal frame is not consumed`() {
        val player = modern(pitch = 90f)
        val session = player.session
        session.world[BlockPosition(0, 63, 0)] = session.state("end_portal_frame", "eye" to "true")
        player.items.inventory[Hands.MAIN] = player.stack("ender_eye", 2)
        session.camera.interactions.use.useItem(Hands.MAIN)
        assertEquals(player.items.inventory[Hands.MAIN]?.count, 2)
        assertNull(player.using)
    }

    fun `glass bottle fills from a waterlogged block`() {
        val player = modern(pitch = 90f)
        val session = player.session
        session.world[BlockPosition(0, 63, 0)] = session.state("oak_slab", "type" to "bottom", "waterlogged" to "true")
        val bottle = player.stack("glass_bottle")
        player.items.inventory[Hands.MAIN] = bottle
        assertEquals(session.camera.interactions.use.predictions.useItem(Hands.MAIN, bottle).kind, UseResultKind.SUCCESS)
        assertEquals(player.items.inventory[Hands.MAIN]?.item?.identifier, minecraft("potion"))
    }

    fun `matching fluids uses water and lava ids with source and level properties`() {
        val session = modern().session
        val level = session.camera.interactions.use.predictions.level
        val position = BlockPosition(3, 64, 3)
        val flowing = session.state("water", "level" to "3")
        session.world[position] = flowing
        val (id, properties) = BlockPredicates.fluid(flowing)
        assertEquals(id, minecraft("water"))
        assertEquals(properties["source"]?.first, "false")
        assertEquals(properties["level"]?.first, "5")
        val predicate = mapOf("type" to "matching_fluids", "fluids" to "minecraft:water", "state" to mapOf("source" to "false", "level" to mapOf("min" to "5", "max" to "5")))
        assertEquals(BlockPredicates.test(predicate, level, position), true)
        session.world[position] = session.state("water", "level" to "0")
        assertEquals(BlockPredicates.test(mapOf("type" to "matching_fluids", "fluids" to "minecraft:water", "state" to mapOf("level" to "8")), level, position), true)
        session.world[position] = null
        assertEquals(BlockPredicates.test(mapOf("type" to "matching_fluids", "fluids" to "minecraft:empty"), level, position), true)
    }
    fun `transformer random providers draw and tag holders evaluate`() {
        val session = modern().session
        val registries = session.registries
        fun record(provider: Any?, sound: String) = mapOf("block_state_provider" to provider, "sound" to sound)
        val weighted = record(mapOf("type" to "minecraft:weighted", "entries" to listOf(
            mapOf("data" to mapOf("id" to "minecraft:dirt"), "weight" to 2), mapOf("data" to mapOf("id" to "minecraft:stone"), "weight" to 1),
        )), "a")
        val simple = record(mapOf("id" to "minecraft:dirt"), "b")
        val random = CountingRandom()
        assertEquals(BlockTransformerBehavior.match(listOf(weighted, simple), Directions.UP, registries, random = random) { true }?.sound, "a")
        assertEquals(random.bounds, listOf(3))
        val tagProvider = record(mapOf("type" to "minecraft:random_block", "blocks" to "#minecraft:test_tag"), "a")
        val tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(mapOf(minecraft("test_tag") to Tag(setOf(registries.block[minecraft("stone")]!!)))).unsafeCast()))
        val tagRandom = CountingRandom()
        assertEquals(BlockTransformerBehavior.match(listOf(tagProvider, simple), Directions.UP, registries, tags, tagRandom) { true }?.sound, "a")
        assertEquals(tagRandom.bounds, listOf(1))
        assertEquals(BlockTransformerBehavior.match(listOf(tagProvider, simple), Directions.UP, registries, TagManager(), CountingRandom()) { true }?.sound, "b")
    }
    fun `transformer int providers draw as specified`() {
        val session = modern().session
        val registries = session.registries
        fun record(provider: Any?) = mapOf("block_state_provider" to provider, "sound" to "a")
        fun randomized(values: Any?) = record(mapOf(
            "type" to "minecraft:randomized_int",
            "source" to mapOf("id" to "minecraft:dirt"),
            "property" to "age",
            "values" to values,
        ))
        fun bounds(values: Any?, draws: List<Int> = emptyList()): List<Int> {
            val random = CountingRandom(draws)
            assertEquals(BlockTransformerBehavior.match(listOf(randomized(values)), Directions.UP, registries, random = random) { true }?.sound, "a")
            return random.bounds
        }

        assertEquals(bounds(mapOf("type" to "minecraft:uniform", "min_inclusive" to 2, "max_inclusive" to 5)), listOf(4))
        assertEquals(bounds(mapOf("type" to "minecraft:biased_to_bottom", "min_inclusive" to 0, "max_inclusive" to 4), listOf(1, 0)), listOf(5, 2))
        assertEquals(bounds(mapOf("type" to "minecraft:biased_to_top", "min_inclusive" to 0, "max_inclusive" to 4), listOf(1, 0)), listOf(5, 4))
        assertEquals(bounds(mapOf(
            "type" to "minecraft:clamped",
            "min_inclusive" to 0,
            "max_inclusive" to 4,
            "source" to mapOf("type" to "minecraft:uniform", "min_inclusive" to 0, "max_inclusive" to 5),
        )), listOf(6))
        val weighted = mapOf("type" to "minecraft:weighted_list", "distribution" to listOf(
            mapOf("data" to mapOf("type" to "minecraft:uniform", "min_inclusive" to 0, "max_inclusive" to 9), "weight" to 2),
            mapOf("data" to mapOf("type" to "minecraft:uniform", "min_inclusive" to 100, "max_inclusive" to 104), "weight" to 1),
        ))
        assertEquals(bounds(weighted, listOf(0, 7)), listOf(3, 10))
        assertEquals(bounds(weighted, listOf(2, 0)), listOf(3, 5))
    }
    fun `spawner tooltip validates entity ids`() {
        val session = modern().session
        fun tooltip(id: String) = ItemTooltipGenerator.generate(
            ItemStack(item(session, "spawner"), components = ItemComponents(added = mapOf(minecraft("block_entity_data") to mapOf("SpawnData" to mapOf("entity" to mapOf("id" to id)))))),
            ItemTooltipGenerator.TooltipContext(registries = session.registries),
        ).map { it.message }
        assertTrue(tooltip("minecraft:pig").contains("entity.minecraft.pig"))
        val invalid = tooltip("minecraft:not_a_mob")
        assertTrue(invalid.contains("block.minecraft.spawner.desc1"))
        assertFalse(invalid.any { it.contains("not_a_mob") })
    }
    fun `minecart improvements overlaps existing minecart`() {
        val player = modern()
        val session = player.session
        session.features = session.features + minecraft("minecart_improvements")
        val position = BlockPosition(3, 64, 3)
        session.world[position] = session.state("rail")
        session.spawn(Minecart, Vec3d(3.5, 64.0625, 3.5)).physics.forceTeleport(Vec3d(3.5, 64.0625, 3.5))
        player.items.inventory[Hands.MAIN] = player.stack("minecart", components = mapOf("entity_data" to mapOf("id" to "minecraft:minecart")))
        assertEquals(player.useOn(position, Directions.UP), UseHandler.Results.FAIL)
    }

    fun `brush block use starts only when a fresh raycast hits a block`() {
        val player = modern()
        val session = player.session
        val position = BlockPosition(0, 65, 3)
        session.world[position] = stone(session)
        player.items.inventory[Hands.MAIN] = player.stack("brush")
        assertEquals(player.useOn(position, Directions.NORTH), UseHandler.Results.SUCCESS_NO_SWING)
        assertTrue(player.using != null)
        player.itemUse.stop()
        session.entity(AABB(0.0, 65.0, 1.0, 1.0, 66.0, 2.0))
        assertEquals(player.useOn(position, Directions.NORTH), UseHandler.Results.SUCCESS_NO_SWING)
        assertNull(player.using)
    }

    fun `bow ammo follows the synced arrows tag`() {
        val player = modern()
        val session = player.session
        fun arrows(vararg names: String) {
            session.tags = TagManager(mapOf(MinecraftTagTypes.ITEM to TagList(mapOf(minecraft("arrows") to Tag(names.map { item(session, it) }.toSet())))).unsafeCast())
        }
        val bow = player.stack("bow")
        player.items.inventory[Hands.MAIN] = bow
        player.items.inventory[Hands.OFF] = player.stack("arrow")
        arrows("spectral_arrow")
        assertEquals(session.camera.interactions.use.predictions.useItem(Hands.MAIN, bow).kind, UseResultKind.FAIL)
        assertNull(player.using)
        arrows("arrow")
        assertEquals(session.camera.interactions.use.predictions.useItem(Hands.MAIN, bow).kind, UseResultKind.CONSUME)
    }

    fun `emptying a bucket above the build height fails`() {
        val player = modern(pitch = 90f)
        val session = player.session
        val top = session.world.dimension.maxY
        session.world[BlockPosition(0, top, 0)] = stone(session)
        player.forceTeleport(Vec3d(0.5, top + 1.0, 0.5))
        val bucket = player.stack("water_bucket")
        player.items.inventory[Hands.MAIN] = bucket
        assertEquals(session.camera.interactions.use.predictions.useItem(Hands.MAIN, bucket).kind, UseResultKind.FAIL)
        assertEquals(player.items.inventory[Hands.MAIN], bucket)
    }

    fun `mud conversion takes the remainder from the stack component`() {
        fun convert(make: (PlaySession) -> ItemComponents): ItemStack? {
            val player = modern()
            val session = player.session
            val components = make(session)
            session.tags("convertible_to_mud" to setOf("dirt"))
            val position = BlockPosition(3, 64, 3)
            session.world[position] = session.state("dirt")
            val water = mapOf(minecraft("potion_contents") to mapOf("potion_id" to 0, "custom_effects" to emptyList<Any>()))
            player.items.inventory[Hands.MAIN] = ItemStack(item(session, "potion"), components = components.copy(added = components.added + water))
            val target = BlockTarget(position.center + Vec3d(0.0, 0.5, 0.0), 1.0, Directions.UP, session.world[position]!!, null, position)
            assertEquals(session.camera.interactions.use.useOn(target, Hands.MAIN), UseHandler.Results.SUCCESS)
            return player.items.inventory[Hands.MAIN]
        }
        assertEquals(convert { ItemComponents() }?.item?.identifier, minecraft("glass_bottle"))
        assertNull(convert { ItemComponents(removed = setOf(minecraft("use_remainder"))) })
        val stick = convert { ItemComponents(added = mapOf(minecraft("use_remainder") to ItemStackTemplate(it.registries.item.getId(item(it, "stick")), 1, ItemComponents()))) }
        assertEquals(stick?.item?.identifier, minecraft("stick"))
    }

    fun `an instant air use by an item handler applies the use cooldown`() {
        val player = modern()
        val book = player.stack("writable_book", components = mapOf("use_cooldown" to mapOf("seconds" to 1.0f)))
        player.items.inventory[Hands.MAIN] = book
        assertEquals(player.session.camera.interactions.use.useItem(Hands.MAIN), UseHandler.Results.SUCCESS)
        assertTrue(book in player.items.cooldown)
    }

    fun `consumption sounds draw their seed from the shared level random`() {
        val player = modern()
        val session = player.session
        val sounds = Sounds().also { session.world.audio = it }
        LevelEventTestUtil.setRandom(session, Random(7L))
        val apple = player.stack("apple")
        player.items.inventory[Hands.MAIN] = apple
        ItemUseLifecycle.finishConsumable(session.camera.interactions.use.predictions.callbacks, apple)
        val expected = Random(7L).let { random -> List(3) { random.nextLong() } }
        assertEquals(sounds.played.map { it.second }, expected)
    }
}
