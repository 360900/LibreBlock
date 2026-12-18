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
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.BlockProperty
import org.libreblock.data.registries.blocks.properties.primitives.BooleanProperty
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.versions.Version
import org.libreblock.protocol.versions.VersionTypes
import java.util.Random
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BucketBehaviorTest {

    private class TestItem(id: String, defaults: Map<String, Any?> = emptyMap()) : Item(minecraft(id)) {
        init {
            this.defaults = defaults
        }
    }

    private class TestBlock(id: String) : Block(
        minecraft(id),
        BlockSettings(
            Version("26.4", 778, 778, VersionTypes.RELEASE, lazy { error("") }),
        ),
    )

    private class ScriptedRandom(
        private val floats: List<Float> = emptyList(),
        private val doubles: List<Double> = emptyList(),
        private val booleans: List<Boolean> = emptyList(),
    ) : Random(0L) {
        var floatDraws = 0
        var doubleDraws = 0
        var boolDraws = 0

        override fun nextFloat(): Float = floats[floatDraws++ % floats.size]
        override fun nextDouble(): Double = doubles[doubleDraws++ % doubles.size]
        override fun nextBoolean(): Boolean = booleans[boolDraws++ % booleans.size]
    }

    private val bucketItem = TestItem("bucket", mapOf("minecraft:max_stack_size" to 16))
    private val waterBucketItem = TestItem("water_bucket", mapOf("minecraft:max_stack_size" to 1))
    private val lavaBucketItem = TestItem("lava_bucket", mapOf("minecraft:max_stack_size" to 1))
    private val powderSnowBucketItem = TestItem("powder_snow_bucket", mapOf("minecraft:max_stack_size" to 1))
    private val stoneItem = TestItem("stone", mapOf("minecraft:max_stack_size" to 64))

    private val items = mapOf(
        minecraft("bucket") to bucketItem,
        minecraft("water_bucket") to waterBucketItem,
        minecraft("lava_bucket") to lavaBucketItem,
        minecraft("powder_snow_bucket") to powderSnowBucketItem,
    )

    private data class SetOp(val pos: BlockPosition, val kind: String, val flags: Int, val waterlogged: Boolean? = null, val lit: Boolean? = null)

    private inner class FakeWorld(
        override val gamemode: Gamemodes = Gamemodes.SURVIVAL,
        override val infiniteMaterials: Boolean = false,
        override val mayBuild: Boolean = true,
        override val sneaking: Boolean = false,
        override val levelRandom: Random = Random(1L),
        slots: Array<ItemStack?> = arrayOfNulls(36),
        private val hit: BucketBehavior.BlockHit? = null,
        private val blocks: MutableMap<BlockPosition, BlockState> = mutableMapOf(),
        private val waterloggables: Set<String> = emptySet(),
        private val replaceables: Set<String> = emptySet(),
        private val evaporating: Boolean = false,
        private val survivesDrain: Boolean = true,
    ) : BucketBehavior.WorldAccess {
        override val minY = -64
        override val maxY = 319
        override val inventory = SlotArrayInventoryOps(slots)

        val setOps = mutableListOf<SetOp>()
        val sounds = mutableListOf<Triple<ResourceLocation, Float, Float>>()
        val playerSounds = mutableListOf<Triple<ResourceLocation, Float, Float>>()
        val survivalTested = mutableListOf<BlockState>()
        val destroyed = mutableListOf<BlockState>()
        val particles = mutableListOf<BucketBehavior.SpawnedParticle>()
        var swings = 0

        override fun raycast(mode: BucketBehavior.RayFluidMode) = hit
        override fun blockAt(position: BlockPosition) = blocks[position]
        override fun isAir(state: BlockState?) = state == null || state.block.identifier.path == "air"
        override fun isReplaceableByFluid(state: BlockState?) = state == null || state.block.identifier.path in replaceables
        override fun isWaterloggable(state: BlockState?) = state != null && state.block.identifier.path in waterloggables
        override fun isWaterlogged(state: BlockState?) = state?.properties?.entries?.firstOrNull { it.key.name == "waterlogged" }?.value == true
        override fun fluidSourceLevel(state: BlockState?) = state?.properties?.entries?.firstOrNull { it.key.name == "level" }?.value as? Int
        override fun isWaterSource(state: BlockState?) = state?.block?.identifier?.path == "water" && (fluidSourceLevel(state) ?: 0) == 0
        override fun isLavaSource(state: BlockState?) = state?.block?.identifier?.path == "lava" && (fluidSourceLevel(state) ?: 0) == 0
        override fun isWaterEvaporating(position: BlockPosition) = evaporating

        override fun setFluidSource(position: BlockPosition, content: BucketBehavior.FluidContent, flags: Int): Boolean {
            setOps += SetOp(position, content.name, flags)
            return true
        }

        override fun setAir(position: BlockPosition, flags: Int): Boolean {
            blocks.remove(position)
            setOps += SetOp(position, "AIR", flags)
            return true
        }

        override fun setWaterlogged(position: BlockPosition, state: BlockState, waterlogged: Boolean, lit: Boolean?, flags: Int): Boolean {
            setOps += SetOp(position, "WATERLOG", flags, waterlogged, lit)
            blocks[position] = stateOf(state.block.identifier.path, state.properties + (BlockProperties.WATERLOGGED to waterlogged))
            return true
        }

        override fun canSurviveAfterDrain(position: BlockPosition, state: BlockState): Boolean {
            survivalTested += state
            return survivesDrain
        }

        override fun destroyUnsurvivable(position: BlockPosition, state: BlockState) {
            destroyed += state
        }

        override fun playSound(sound: ResourceLocation, position: Vec3d, category: SoundCategories, volume: Float, pitch: Float) {
            sounds += Triple(sound, volume, pitch)
        }

        override fun playPlayerSound(sound: ResourceLocation, volume: Float, pitch: Float) {
            playerSounds += Triple(sound, volume, pitch)
        }

        override fun spawnParticle(particle: BucketBehavior.SpawnedParticle) {
            particles += particle
        }

        override fun createItem(id: ResourceLocation) = items[id]?.let { ItemStack(it, 1) }
        override fun swingMainHandDefault() {
            swings++
        }

        override fun mayUseItemAt(held: ItemStack, position: BlockPosition, face: Directions) = mayBuild
    }

    private fun stateOf(path: String, props: Map<BlockProperty<*>, Any> = emptyMap()) =
        BlockState(TestBlock(path), props, de.bixilon.kutil.enums.inline.IntInlineSet())

    @Test
    fun `water bucket on stone sets water source at adjacent position with flags 11`() {
        val world = FakeWorld(
            hit = BucketBehavior.BlockHit(BlockPosition(0, 64, 0), Directions.UP),
            blocks = mutableMapOf(BlockPosition(0, 64, 0) to stateOf("stone")),
        )
        val res = BucketBehavior.useAir(ItemStack(waterBucketItem, 1), world)
        assertEquals(UseResultKind.SUCCESS, res.kind)
        assertEquals(bucketItem, res.stack?.item)
        assertEquals(listOf(SetOp(BlockPosition(0, 65, 0), "WATER", 11)), world.setOps)
        assertEquals(listOf(Triple(minecraft("item.bucket.empty"), 1.0f, 1.0f)), world.sounds)
    }

    @Test
    fun `water bucket on bottom slab sneak down retries adjacent air while sneak up uses container`() {
        val slab = stateOf("stone_slab", mapOf(BlockProperties.WATERLOGGED to false))

        // Sneak down -> refuses slab, retries adjacent air
        val worldSneak = FakeWorld(
            sneaking = true,
            hit = BucketBehavior.BlockHit(BlockPosition(0, 64, 0), Directions.EAST),
            blocks = mutableMapOf(BlockPosition(0, 64, 0) to slab),
            waterloggables = setOf("stone_slab"),
        )
        val resSneak = BucketBehavior.useAir(ItemStack(waterBucketItem, 1), worldSneak)
        assertEquals(UseResultKind.SUCCESS, resSneak.kind)
        assertEquals(bucketItem, resSneak.stack?.item)
        assertEquals(listOf(SetOp(BlockPosition(1, 64, 0), "WATER", 11)), worldSneak.setOps)

        // Sneak up -> slab accepts as container, no local block change, empty sound plays
        val worldStand = FakeWorld(
            sneaking = false,
            hit = BucketBehavior.BlockHit(BlockPosition(0, 64, 0), Directions.EAST),
            blocks = mutableMapOf(BlockPosition(0, 64, 0) to slab),
            waterloggables = setOf("stone_slab"),
        )
        val resStand = BucketBehavior.useAir(ItemStack(waterBucketItem, 1), worldStand)
        assertEquals(UseResultKind.SUCCESS, resStand.kind)
        assertEquals(bucketItem, resStand.stack?.item)
        assertTrue(worldStand.setOps.isEmpty())
        assertEquals(listOf(Triple(minecraft("item.bucket.empty"), 1.0f, 1.0f)), worldStand.sounds)
    }

    @Test
    fun `water bucket on lit campfire spawns 20 rounds of exact douse smoke and sets waterlogged lit false flags 3`() {
        val random = ScriptedRandom(
            doubles = listOf(0.75, 0.5, 0.25, 0.375, 0.5, 0.25),
            booleans = listOf(true, false, false, true),
        )
        val signalFireProp = BooleanProperty("signal_fire")
        val campfire = stateOf(
            "campfire",
            mapOf<BlockProperty<*>, Any>(BlockProperties.LIT to true, signalFireProp to false, BlockProperties.WATERLOGGED to false),
        )
        val world = FakeWorld(
            levelRandom = random,
            hit = BucketBehavior.BlockHit(BlockPosition(0, 64, 0), Directions.NORTH),
            blocks = mutableMapOf(BlockPosition(0, 64, 0) to campfire),
            waterloggables = setOf("campfire"),
        )
        val res = BucketBehavior.useAir(ItemStack(waterBucketItem, 1), world)
        assertEquals(UseResultKind.SUCCESS, res.kind)
        assertEquals(bucketItem, res.stack?.item)
        assertEquals(40, world.particles.size)
        assertEquals(120, random.doubleDraws)
        assertEquals(80, random.boolDraws)

        val p0 = world.particles[0]
        assertEquals(minecraft("campfire_cosy_smoke"), p0.type)
        assertTrue(p0.forced)
        assertEquals(Vec3d(0.75, 64.75, 0.375), p0.position)
        assertEquals(Vec3d(0.0, 0.07, 0.0), p0.velocity)

        val p1 = world.particles[1]
        assertEquals(minecraft("smoke"), p1.type)
        assertFalse(p1.forced)
        assertEquals(Vec3d(0.375, 64.4, 0.5625), p1.position)
        assertEquals(Vec3d(0.0, 0.005, 0.0), p1.velocity)

        assertEquals(listOf(SetOp(BlockPosition(0, 64, 0), "WATERLOG", 3, waterlogged = true, lit = false)), world.setOps)
        assertEquals(listOf(Triple(minecraft("item.bucket.empty"), 1.0f, 1.0f)), world.sounds)

        // Unlit campfire -> no particles, no draws, flags 3
        val random2 = ScriptedRandom(doubles = listOf(0.5), booleans = listOf(true))
        val unlitCampfire = stateOf("campfire", mapOf(BlockProperties.LIT to false, BlockProperties.WATERLOGGED to false))
        val world2 = FakeWorld(
            levelRandom = random2,
            hit = BucketBehavior.BlockHit(BlockPosition(0, 64, 0), Directions.NORTH),
            blocks = mutableMapOf(BlockPosition(0, 64, 0) to unlitCampfire),
            waterloggables = setOf("campfire"),
        )
        assertEquals(UseResultKind.SUCCESS, BucketBehavior.useAir(ItemStack(waterBucketItem, 1), world2).kind)
        assertTrue(world2.particles.isEmpty())
        assertEquals(0, random2.doubleDraws)
        assertEquals(listOf(SetOp(BlockPosition(0, 64, 0), "WATERLOG", 3, waterlogged = true, lit = false)), world2.setOps)

        // Already waterlogged campfire -> no block change, no particles, empty sound
        val wetCampfire = stateOf("campfire", mapOf(BlockProperties.LIT to false, BlockProperties.WATERLOGGED to true))
        val world3 = FakeWorld(
            hit = BucketBehavior.BlockHit(BlockPosition(0, 64, 0), Directions.NORTH),
            blocks = mutableMapOf(BlockPosition(0, 64, 0) to wetCampfire),
            waterloggables = setOf("campfire"),
        )
        val res3 = BucketBehavior.useAir(ItemStack(waterBucketItem, 1), world3)
        assertEquals(UseResultKind.SUCCESS, res3.kind)
        assertTrue(world3.setOps.isEmpty())
        assertTrue(world3.particles.isEmpty())
        assertEquals(1, world3.sounds.size)
    }

    @Test
    fun `water bucket on lit and unlit candles spawns exact smoke positions with flags 11 and 3`() {
        val random = ScriptedRandom(doubles = listOf(0.5), floats = listOf(0.5f), booleans = listOf(true))
        val litCandle = stateOf(
            "candle",
            mapOf(BlockProperties.CANDLES to 3, BlockProperties.LIT to true, BlockProperties.WATERLOGGED to false),
        )
        val world = FakeWorld(
            levelRandom = random,
            hit = BucketBehavior.BlockHit(BlockPosition(0, 64, 0), Directions.UP),
            blocks = mutableMapOf(BlockPosition(0, 64, 0) to litCandle),
            waterloggables = setOf("candle"),
        )
        val res = BucketBehavior.useAir(ItemStack(waterBucketItem, 1), world)
        assertEquals(UseResultKind.SUCCESS, res.kind)
        assertEquals(listOf(SetOp(BlockPosition(0, 64, 0), "WATERLOG", 11, waterlogged = true, lit = false)), world.setOps)
        assertEquals(3, world.particles.size)
        assertEquals(0, random.floatDraws + random.doubleDraws + random.boolDraws)
        assertEquals(Vec3d(0.5, 64.3125, 0.625), world.particles[0].position)
        assertEquals(Vec3d(0.375, 64.4375, 0.5), world.particles[1].position)
        assertEquals(Vec3d(0.5625, 64.5, 0.4375), world.particles[2].position)
        for (p in world.particles) {
            assertEquals(minecraft("smoke"), p.type)
            assertEquals(Vec3d(0.0, 0.10000000149011612, 0.0), p.velocity)
        }
        assertEquals(listOf(Triple(minecraft("item.bucket.empty"), 1.0f, 1.0f)), world.sounds)

        // Unlit candle -> flags 3, no particles
        val unlitCandle = stateOf(
            "candle",
            mapOf(BlockProperties.CANDLES to 1, BlockProperties.LIT to false, BlockProperties.WATERLOGGED to false),
        )
        val world2 = FakeWorld(
            hit = BucketBehavior.BlockHit(BlockPosition(0, 64, 0), Directions.UP),
            blocks = mutableMapOf(BlockPosition(0, 64, 0) to unlitCandle),
            waterloggables = setOf("candle"),
        )
        assertEquals(UseResultKind.SUCCESS, BucketBehavior.useAir(ItemStack(waterBucketItem, 1), world2).kind)
        assertEquals(listOf(SetOp(BlockPosition(0, 64, 0), "WATERLOG", 3, waterlogged = true, lit = null)), world2.setOps)
        assertTrue(world2.particles.isEmpty())
    }

    @Test
    fun `water evaporation pitch and chunk bounds 2097061 vs 2097062`() {
        val random = ScriptedRandom(floats = listOf(0.75f, 0.25f))
        val world = FakeWorld(
            levelRandom = random,
            hit = BucketBehavior.BlockHit(BlockPosition(10, 63, 10), Directions.UP),
            blocks = mutableMapOf(BlockPosition(10, 63, 10) to stateOf("netherrack")),
            evaporating = true,
        )
        val res = BucketBehavior.useAir(ItemStack(waterBucketItem, 1), world)
        assertEquals(UseResultKind.SUCCESS, res.kind)
        assertEquals(bucketItem, res.stack?.item)
        assertTrue(world.setOps.isEmpty())
        assertEquals(listOf(Triple(minecraft("block.fire.extinguish"), 0.5f, 3.0f)), world.sounds)

        // Bounds: x = 33552991 (chunk 2097061) valid vs x = 33552992 (chunk 2097062) invalid with no draws
        val okRandom = ScriptedRandom(floats = listOf(0.5f, 0.5f))
        var okSound = false
        assertTrue(BucketBehavior.evaporateAt(33552991, 64, 0, -64, 319, okRandom) { _, _, _, _, _ -> okSound = true })
        assertTrue(okSound)
        assertEquals(2, okRandom.floatDraws)

        val oobRandom = ScriptedRandom(floats = listOf(0.5f, 0.5f))
        var oobSound = false
        assertFalse(BucketBehavior.evaporateAt(33552992, 64, 0, -64, 319, oobRandom) { _, _, _, _, _ -> oobSound = true })
        assertFalse(oobSound)
        assertEquals(0, oobRandom.floatDraws)
    }

    @Test
    fun `lava bucket against end_portal fails and empty bucket pickup vectors`() {
        val portalWorld = FakeWorld(
            hit = BucketBehavior.BlockHit(BlockPosition(0, 64, 0), Directions.UP),
            blocks = mutableMapOf(
                BlockPosition(0, 64, 0) to stateOf("stone"),
                BlockPosition(0, 65, 0) to stateOf("end_portal"),
            ),
            replaceables = setOf("end_portal"),
        )
        assertEquals(UseResultKind.FAIL, BucketBehavior.useAir(ItemStack(lavaBucketItem, 1), portalWorld).kind)
        assertTrue(portalWorld.setOps.isEmpty())

        // Empty bucket count 16, survival, full inventory -> air flags 11, fill sound, hand 15, main-hand swing
        val pickupFullWorld = FakeWorld(
            slots = Array(36) { ItemStack(stoneItem, 64) },
            hit = BucketBehavior.BlockHit(BlockPosition(0, 64, 0), Directions.UP),
            blocks = mutableMapOf(BlockPosition(0, 64, 0) to stateOf("water")),
        )
        val pickupRes = BucketBehavior.useAir(ItemStack(bucketItem, 16), pickupFullWorld)
        assertEquals(UseResultKind.SUCCESS, pickupRes.kind)
        assertEquals(bucketItem, pickupRes.stack?.item)
        assertEquals(15, pickupRes.stack?.count)
        assertEquals(listOf(SetOp(BlockPosition(0, 64, 0), "AIR", 11)), pickupFullWorld.setOps)
        assertEquals(listOf(Triple(minecraft("item.bucket.fill"), 1.0f, 1.0f)), pickupFullWorld.playerSounds)
        assertTrue(pickupFullWorld.sounds.isEmpty())
        assertEquals(1, pickupFullWorld.swings)

        // Creative with plain water_bucket already in inventory -> air locally, hand keeps bucket, inventory unchanged
        val creativeSlots = arrayOfNulls<ItemStack>(4).apply { this[0] = ItemStack(waterBucketItem, 1) }
        val creativeWorld = FakeWorld(
            gamemode = Gamemodes.CREATIVE,
            infiniteMaterials = true,
            slots = creativeSlots,
            hit = BucketBehavior.BlockHit(BlockPosition(0, 64, 0), Directions.UP),
            blocks = mutableMapOf(BlockPosition(0, 64, 0) to stateOf("water")),
        )
        val creativeRes = BucketBehavior.useAir(ItemStack(bucketItem, 1), creativeWorld)
        assertEquals(UseResultKind.SUCCESS, creativeRes.kind)
        assertEquals(bucketItem, creativeRes.stack?.item)
        assertNull(creativeSlots[1])

        // Empty bucket hitting stone (source-only ray passed through flowing water) -> fails
        val stoneWorld = FakeWorld(
            hit = BucketBehavior.BlockHit(BlockPosition(0, 64, 0), Directions.UP),
            blocks = mutableMapOf(BlockPosition(0, 64, 0) to stateOf("stone")),
        )
        assertEquals(UseResultKind.FAIL, BucketBehavior.useAir(ItemStack(bucketItem, 1), stoneWorld).kind)
    }

    @Test
    fun `draining a waterlogged block tests the original state and destroys the drained one`() {
        val world = FakeWorld(
            hit = BucketBehavior.BlockHit(BlockPosition(0, 64, 0), Directions.UP),
            blocks = mutableMapOf(BlockPosition(0, 64, 0) to stateOf("small_dripleaf", mapOf(BlockProperties.WATERLOGGED to true))),
            waterloggables = setOf("small_dripleaf"),
            survivesDrain = false,
        )
        val res = BucketBehavior.useAir(ItemStack(bucketItem, 1), world)
        assertEquals(UseResultKind.SUCCESS, res.kind)
        assertEquals(waterBucketItem, res.stack?.item)
        assertEquals(listOf(SetOp(BlockPosition(0, 64, 0), "WATERLOG", 3, waterlogged = false)), world.setOps)
        assertEquals(1, world.survivalTested.size)
        assertTrue(world.isWaterlogged(world.survivalTested[0]))
        assertEquals(1, world.destroyed.size)
        assertFalse(world.isWaterlogged(world.destroyed[0]))
        assertEquals(listOf(Triple(minecraft("item.bucket.fill"), 1.0f, 1.0f)), world.playerSounds)
    }
}
