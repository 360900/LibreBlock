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

package org.libreblock.data.entities.block

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.concurrent.lock.Lock
import de.bixilon.kutil.reflection.ReflectionUtil.field
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.SoundCategories
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.banner.BannerBlockEntity
import org.libreblock.data.entities.block.container.ContainerBlockEntity
import org.libreblock.data.entities.block.container.storage.ChestBlockEntity
import org.libreblock.data.entities.block.container.storage.ShulkerBoxBlockEntity
import org.libreblock.data.entities.block.jukebox.JukeboxBlockEntity
import org.libreblock.data.entities.block.redstone.command.CommandBlockEditor
import org.libreblock.data.entities.block.redstone.command.CommandBlockEntity
import org.libreblock.data.entities.block.redstone.piston.PistonBlockEntity
import org.libreblock.data.entities.block.sign.SignBlockEntity
import org.libreblock.data.entities.block.sign.SignColors
import org.libreblock.data.entities.block.skull.SkullBlockEntity
import org.libreblock.data.entities.block.structure.StructureBlockEntity
import org.libreblock.data.entities.block.sulfur.PotentSulfurBlockEntity
import org.libreblock.data.entities.block.test.TestBlockBlockEntity
import org.libreblock.data.entities.block.test.TestInstanceBlockBlockEntity
import org.libreblock.data.entities.block.trial.TrialSpawnerBlockEntity
import org.libreblock.data.entities.block.vault.VaultBlockEntity
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.boss.enderdragon.EnderDragon
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.blocks.TestBlocks
import org.libreblock.data.registries.blocks.flags.BlockFlags
import org.libreblock.data.registries.blocks.flags.StateFlags
import org.libreblock.data.registries.blocks.placement.BlockPlacement
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.ChestTypes
import org.libreblock.data.registries.blocks.properties.BlockProperty
import org.libreblock.data.registries.blocks.properties.Halves
import org.libreblock.data.registries.blocks.properties.StructureBlockModes
import org.libreblock.data.registries.blocks.properties.TrialSpawnerStates
import org.libreblock.data.registries.blocks.properties.primitives.NamedProperty
import org.libreblock.data.registries.blocks.shapes.BlockShapes
import org.libreblock.data.registries.blocks.shapes.shapeProperties
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.survival.BlockSurvival
import org.libreblock.data.registries.blocks.survival.BlockSurvival.with
import org.libreblock.data.registries.blocks.types.fluid.FluidBlock
import org.libreblock.data.registries.blocks.updates.ShapeUpdates
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.jukebox.JukeboxSong
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.particle.data.CodecParticleData
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.EmptyComponent
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.ambient.AmbientEmit
import org.libreblock.data.world.ambient.BlockEmitters
import org.libreblock.data.world.audio.AbstractAudioPlayer
import org.libreblock.data.world.audio.SoundInstance
import org.libreblock.data.world.blockevents.BlockEvents
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.chunk.chunk.ChunkData
import org.libreblock.data.world.chunk.update.WorldUpdateEvent
import org.libreblock.data.world.chunk.update.block.SingleBlockUpdate
import org.libreblock.data.world.container.palette.ArraySectionStorage
import org.libreblock.data.world.container.palette.SectionStorage
import org.libreblock.data.world.particle.AbstractParticleRenderer
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.iterator.WorldIterator
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.particle.types.Particle
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.physics.parts.CollisionMovementPhysics.collide
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.s2c.play.block.BlockDataS2CP
import org.libreblock.protocol.packets.s2c.play.block.BlockS2CP
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkS2CP
import org.libreblock.protocol.packets.s2c.play.block.chunk.UnloadChunkS2CP
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.protocol.versions.Versions
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.test.IT
import org.libreblock.util.math.SineTable
import org.testng.Assert.*
import org.testng.annotations.Test
import java.lang.management.ManagementFactory
import java.util.Random
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.reflect.KProperty0

@Test(groups = ["block_entity"])
class BlockEntitySpecTest {

    private fun state(id: String): BlockState = IT.REGISTRIES.block["minecraft:$id"]?.states?.default
        ?: TestBlocks.TestBlock(minecraft(id)).states.default

    private val singleChest get() = state("chest").withProperties(BlockProperties.CHEST_TYPE to ChestTypes.SINGLE)

    private fun session(worldSize: Int = 1, dimension: DimensionProperties? = null): PlaySession = createSession(worldSize, dimension = dimension)

    private fun PlaySession.block(position: BlockPosition, state: BlockState) {
        world[position] = state
    }

    private fun BlockPosition.up(offset: Int) = BlockPosition(x, y + offset, z)

    private fun testState(id: String, vararg properties: Pair<org.libreblock.data.registries.blocks.properties.BlockProperty<*>, Any>): BlockState {
        val block = TestBlocks.TestBlock(minecraft(id))
        return BlockState(block, properties.toMap(), org.libreblock.data.registries.blocks.state.BlockStateFlags.of(block))
    }

    fun `1 chunk entry position`() {
        val chunk = ChunkPosition(2, -1)
        val position = BlockPosition.of(chunk, 4, InSectionPosition(3, 0, 10))
        assertEquals(position, BlockPosition(35, 64, -6))
    }

    fun `2 data packet creates and loads`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        session.block(position, state("spawner"))
        val entity = session.world.getBlockEntity(position) as MobSpawnerBlockEntity
        entity.load(mapOf("Delay" to 5.toShort()))
        assertEquals(entity.delay, 5)
        assertEquals(entity.minSpawnDelay, 200)
    }

    fun `3 data packet type mismatch keeps defaults`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        session.block(position, state("spawner"))
        val entity = session.world.getBlockEntity(position) as MobSpawnerBlockEntity
        assertFalse(entity.accepts(state("oak_sign")))
        assertEquals(entity.delay, 20)
    }

    fun `4 beacon first scan`() {
        val session = session(dimension = DimensionProperties(minY = -64, height = 384))
        val position = BlockPosition(1, -20, 1)
        session.block(position, state("beacon"))
        val entity = session.world.getBlockEntity(position) as BeaconBlockEntity
        entity.tick()
        assertEquals(entity.cursor, -65)
        assertEquals(entity.published.size, 1)
        assertEquals(entity.published[0].color, DyeColors.WHITE.rgb.rgba())
        assertEquals(entity.published[0].height, 2)
    }

    fun `5 beacon sections and blend`() {
        val session = session()
        val position = BlockPosition(1, 0, 1)
        session.block(position, state("beacon"))
        session.block(position.up(1), state("red_stained_glass"))
        session.block(position.up(2), state("red_stained_glass"))
        session.block(position.up(3), state("blue_stained_glass"))
        val entity = session.world.getBlockEntity(position) as BeaconBlockEntity
        entity.tick()
        assertEquals(entity.published.map { it.height }, listOf(1, 2, 2))
        assertEquals(entity.published[2].color, RGBAColor(0x76, 0x39, 0x68, 255))
    }

    fun `6 sign colors`() {
        val black = SignColors.of(RGBAColor(0, 0, 0, 255), true, false)
        assertEquals(black.text, RGBAColor(0x00, 0x00, 0x00))
        assertEquals(black.outline, RGBAColor(0xf0, 0xeb, 0xcc, 255))
        assertTrue(black.fullBright)

        val redFar = SignColors.of(RGBAColor(0xff, 0, 0, 255), true, false)
        assertEquals(redFar.text, RGBAColor(0xff, 0, 0, 255))
        assertNull(redFar.outline)
        val redNear = SignColors.of(RGBAColor(0xff, 0, 0, 255), true, true)
        assertEquals(redNear.outline, RGBAColor(0x66, 0, 0, 255))
        assertEquals(SignColors.of(RGBAColor(0xff, 0, 0, 255), false, true).text, RGBAColor(0x66, 0, 0, 255))
        assertEquals(SignColors.of(RGBAColor(0xff, 0x68, 0x1f, 255), false, false).text, RGBAColor(0x66, 0x29, 0x0c, 255))
    }


    fun `7 copper chest keeps entity`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        session.bind(MinecraftTagTypes.BLOCK, "copper_chests", *listOf("copper_chest", "exposed_copper_chest", "weathered_copper_chest").map { testState(it).block }.toTypedArray())
        session.block(position, testState("exposed_copper_chest"))
        val entity = session.world.getBlockEntity(position)
        assertNotNull(entity)
        session.block(position, testState("weathered_copper_chest"))
        assertSame(session.world.getBlockEntity(position), entity)
        session.block(position, testState("chest"))
        assertNotSame(session.world.getBlockEntity(position), entity)
        session.block(position, testState("copper_chest"))
        val copper = session.world.getBlockEntity(position)
        session.block(position, testState("chest"))
        assertNotSame(session.world.getBlockEntity(position), copper)
    }

    @Test(timeOut = 10000)
    fun `11 piston finish clears waterlogged`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        val slab = state("oak_slab").withProperties(BlockProperties.WATERLOGGED to true)
        session.extend(position.plusX(-2), slab)
        val entity = session.world.getBlockEntityOrNull(position) as PistonBlockEntity
        assertEquals(entity.movedState, slab)
        repeat(8) { session.world.chunks[position.chunkPosition]!!.tick() }
        assertNull(session.world.getBlockEntityOrNull(position))
        val placed = session.world[position]!!
        assertEquals(placed.block, slab.block)
        assertEquals(placed.getOrNull(BlockProperties.WATERLOGGED), false)
    }

    fun `39 tick gate border`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        session.block(position, state("chest"))
        val entity = session.world.getBlockEntity(position) as ChestBlockEntity
        entity.setBlockActionData(1, 1)
        session.world.border.setSize(2.0)
        val section = session.world.chunks[position.chunkPosition]!![position.sectionHeight]!!
        repeat(10) { section.entities.tick() }
        assertEquals(entity.openness, 0.0f)
        session.world.border.setSize(200.0)
        repeat(10) { section.entities.tick() }
        assertEquals(entity.openness, 1.0f)
    }

    fun `41 end gateway display tick`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.player.forceTeleport(Vec3d(0.0, 64.0, 0.0))
        session.block(position, state("end_gateway"))
        val gateway = state("end_gateway")
        val particles = object : AbstractParticleRenderer {
            override val random = Random()
            val list = mutableListOf<Particle>()
            override fun add(particle: Particle) {
                list += particle
            }

            override fun removeAll() = list.clear()
        }
        session.world.particle = particles
        for (direction in Directions.VALUES) session.block(position + direction, IT.BLOCK_1)
        BlockEmitters.emit(AmbientEmit(session, position, gateway, Random()))
        val entity = session.world.getBlockEntity(position) as EndGatewayBlockEntity
        assertEquals(entity.age, 0L)
        assertTrue(particles.list.isEmpty())
        session.world[position + Directions.UP] = null
        val random = object : Random() {
            var step = 0
            override fun nextDouble(): Double = 0.5
            override fun nextInt(bound: Int): Int = 1
            override fun nextBoolean(): Boolean = true
            override fun nextFloat(): Float = 0.5f
        }
        BlockEmitters.emit(AmbientEmit(session, position, gateway, random))
        assertEquals(particles.list.size, 1)
        assertEquals(particles.list[0].position, Vec3d(0.5, 64.5, 0.75))
    }

    fun `53 chunk entry without data still creates`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        session.block(position, testState("suspicious_sand"))
        val section = session.world.chunks[position.chunkPosition]!![position.sectionHeight]!!
        val type = session.registries.blockEntityType["minecraft:brushable_block"]
        section.entities.load(position.inSectionPosition, type, null)
        val entity = session.world.getBlockEntityOrNull(position) as BrushableBlockEntity
        assertNull(entity.hitDirection)
        assertNull(entity.item)
    }

    fun `55 cosine rounding high`() {
        val scaled = Math.scalb(1.0, 53) - 16383.0
        assertEquals(SineTable.cosScaled(scaled), 0.0f)
    }

    fun `56 cosine rounding lower`() {
        val scaled = Math.scalb(1.0, 52) - 16383.5
        assertEquals(SineTable.cosScaled(scaled), 0.0f)
    }

    fun `58 trial spawner render potentials`() {
        val session = session()
        val state = testState("trial_spawner", BlockProperties.TRIAL_SPAWNER_STATE to TrialSpawnerStates.WAITING_FOR_PLAYERS)
        val entity = TrialSpawnerBlockEntity(session, BlockPosition(3, 64, 3), state)
        entity.load(mapOf("normal_config" to mapOf(
            "spawn_potentials" to listOf(
                mapOf("weight" to 2, "data" to mapOf("entity" to mapOf("id" to "minecraft:a"))),
                mapOf("weight" to 1, "data" to mapOf("entity" to mapOf("id" to "minecraft:b"))),
            ),
        )))
        session.world::random.forceSet(object : Random() {
            override fun nextInt(bound: Int): Int { assertEquals(bound, 3); return 0 }
        })
        entity.prepareRender()
        assertEquals(entity.nextSpawnData?.entityId, "minecraft:a")
        assertEquals(entity.displayMob, "minecraft:a")
    }

    fun `58 trial spawner render loaded spawn data`() {
        val session = session()
        val state = testState("trial_spawner", BlockProperties.TRIAL_SPAWNER_STATE to TrialSpawnerStates.WAITING_FOR_PLAYERS)
        val entity = TrialSpawnerBlockEntity(session, BlockPosition(3, 64, 3), state)
        entity.load(mapOf("spawn_data" to mapOf("entity" to mapOf("id" to "minecraft:breeze"))))
        session.world::random.forceSet(object : Random() {
            override fun nextInt(bound: Int): Int = throw AssertionError("drew $bound")
        })
        entity.prepareRender()
        assertEquals(entity.nextSpawnData?.entityId, "minecraft:breeze")
        assertEquals(entity.displayMob, "minecraft:breeze")

        entity.load(emptyMap())
        assertNull(entity.nextSpawnData)
        assertEquals(entity.displayMob, "minecraft:breeze")
    }

    fun `68 render gate`() {
        val session = session()
        val chest = ChestBlockEntity(session, BlockPosition(0, 0, 0), state("chest"))
        assertTrue(BlockEntityRenderGate.passes(chest, de.bixilon.kmath.vec.vec3.d.Vec3d(63.0, 0.5, 0.5), 5))
        assertFalse(BlockEntityRenderGate.passes(chest, de.bixilon.kmath.vec.vec3.d.Vec3d(90.0, 0.5, 0.5), 5))
        val test = TestInstanceBlockBlockEntity(session, BlockPosition(0, 0, 0), state("test_instance_block"))
        assertTrue(BlockEntityRenderGate.passes(test, de.bixilon.kmath.vec.vec3.d.Vec3d(70.0, 0.0, 56.0), 5))
        assertFalse(BlockEntityRenderGate.passes(test, de.bixilon.kmath.vec.vec3.d.Vec3d(90.0, 0.0, 88.0), 5))
    }

    fun `8 command block auto and editor`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        session.block(position, state("chain_command_block"))
        val chain = session.world.getBlockEntity(position) as CommandBlockEntity
        assertTrue(chain.auto)
        chain.load(emptyMap())
        assertFalse(chain.auto)

        session.block(position + 1, state("command_block"))
        val impulse = session.world.getBlockEntity(position + 1) as CommandBlockEntity
        assertFalse(impulse.auto)
        session.block(position + 2, state("chain_command_block"))
        val unloadedChain = session.world.getBlockEntity(position + 2) as CommandBlockEntity

        val editor = CommandBlockEditor.open(session, unloadedChain)
        assertFalse(editor.enabled)
        assertEquals(editor.command, "")
        impulse.load(mapOf("Command" to "say test"))
        CommandBlockEditor.refresh(session, impulse)
        assertEquals(editor.mode, CommandBlockEntity.Mode.CHAIN)
        assertTrue(editor.automatic)
        assertTrue(editor.enabled)
    }

    /** The data packet sent right after the use can be handled before the editor screen is built; the refresh waits for it. */
    fun `command block editor keeps a refresh that arrives before its screen`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        session.block(position, state("command_block"))
        val entity = session.world.getBlockEntity(position) as CommandBlockEntity
        val editor = CommandBlockEditor.open(session, entity)
        entity.load(mapOf("Command" to "say hi"))
        CommandBlockEditor.refresh(session, entity)
        assertTrue(editor.consumeRefresh())
        assertEquals(editor.command, "say hi")
        assertFalse(editor.consumeRefresh())
    }

    fun `test block loads the lower case mode name the server sends`() {
        val test = TestBlockBlockEntity(session(), BlockPosition.EMPTY, state("test_block"))
        for ((name, mode) in mapOf("start" to TestBlockBlockEntity.Mode.START, "log" to TestBlockBlockEntity.Mode.LOG, "accept" to TestBlockBlockEntity.Mode.ACCEPT, "bad" to TestBlockBlockEntity.Mode.FAIL)) {
            test.load(mapOf("mode" to name, "message" to ""))
            assertEquals(test.mode, mode)
        }
    }

    fun `9 campfire times`() {
        val session = session()
        val entity = CampfireBlockEntity(session, BlockPosition(10, 64, 20), state("campfire"))
        entity.load(mapOf("Items" to emptyList<Any>(), "CookingTimes" to intArrayOf(5, 6), "CookingTotalTimes" to intArrayOf(9, 9, 9, 9, 9)))
        assertEquals(entity.cookingTimes.toList(), listOf(5, 6, 0, 0))
        assertEquals(entity.cookingTotalTimes.toList(), listOf(9, 9, 9, 9))
        entity.load(mapOf("Items" to emptyList<Any>()))
        assertEquals(entity.cookingTimes.toList(), listOf(0, 0, 0, 0))
    }

    fun `item entries default to slot 0 and a failing entry keeps the earlier one`() {
        val session = session()
        val items = listOf(disc("minecraft:cat", 5.0f), mapOf("Slot" to 0, "id" to "minecraft:missing_item"))
        val campfire = CampfireBlockEntity(session, BlockPosition(10, 64, 20), state("campfire"))
        campfire.load(mapOf("Items" to items))
        assertNotNull(campfire.items[0])
        session.block(BlockPosition(3, 64, 3), state("barrel"))
        val barrel = session.world.getBlockEntity(BlockPosition(3, 64, 3)) as ContainerBlockEntity
        barrel.load(mapOf("Items" to items))
        assertNotNull(barrel.items[0])
        val shelf = ShelfBlockEntity(session, BlockPosition(2, 3, 4), testState("oak_shelf"))
        shelf.load(mapOf("Items" to items))
        assertNotNull(shelf.items[0])
    }

    fun `sign without sides resets both to empty black lines`() {
        val session = session()
        val sign = SignBlockEntity(session, BlockPosition(3, 64, 3), state("oak_sign"))
        val side = mapOf("messages" to listOf("a", "b", "c", "d"), "color" to "red", "has_glowing_text" to 1)
        sign.load(mapOf("front_text" to side, "back_text" to side))
        sign.load(emptyMap())
        for (properties in listOf(sign.front, sign.back)) {
            assertTrue(properties.text.all { it === EmptyComponent })
            assertTrue(properties.filtered.all { it === EmptyComponent })
            assertEquals(properties.dye, DyeColors.BLACK)
            assertFalse(properties.glowing)
        }
        PlaySession::version.field.set(session, Versions["26.4"]!!)
        val modern = SignBlockEntity(session, BlockPosition(3, 64, 3), state("oak_sign"))
        modern.load(mapOf("Text1" to "\"a\"", "Color" to "red", "GlowingText" to 1))
        for (properties in listOf(modern.front, modern.back)) {
            assertTrue(properties.text.all { it === EmptyComponent })
            assertEquals(properties.dye, DyeColors.BLACK)
            assertFalse(properties.glowing)
        }
    }

    fun `spawners keep the low 32 bits of wider integers`() {
        val session = session()
        val spawner = MobSpawnerBlockEntity(session, BlockPosition(3, 64, 3), state("spawner"))
        spawner.load(
            mapOf(
                "SpawnPotentials" to listOf(
                    mapOf("weight" to (1L shl 32) + 1, "data" to mapOf("entity" to mapOf("id" to "minecraft:a"))),
                    mapOf("weight" to 3L, "data" to mapOf("entity" to mapOf("id" to "minecraft:b"))),
                ),
            ),
        )
        assertEquals(spawner.potentials.map { it.weight }, listOf(1, 3))
        val trial = TrialSpawnerBlockEntity(session, BlockPosition(3, 64, 3), state("trial_spawner"))
        trial.load(mapOf("target_cooldown_length" to (1L shl 32) + 5, "required_player_range" to (1L shl 32) + 20))
        assertEquals(trial.targetCooldownLength, 5)
        assertEquals(trial.requiredPlayerRange, 20)
    }

    fun `spawner delay saturates float tags to 16 bits`() {
        val spawner = MobSpawnerBlockEntity(session(), BlockPosition(3, 64, 3), state("spawner"))
        for ((value, expected) in listOf(40000.0 to 32767, -40000.5f to -32768, 19.9 to 19, Double.NaN to 0, 40000 to -25536, "5" to 20)) {
            spawner.load(mapOf("Delay" to value))
            assertEquals(spawner.delay, expected, "$value")
        }
    }

    fun `spawn data without entity is invalid and keeps the old data`() {
        val session = session()
        val spawner = MobSpawnerBlockEntity(session, BlockPosition(3, 64, 3), state("spawner"))
        spawner.load(mapOf("SpawnData" to mapOf("id" to "minecraft:pig")))
        assertNull(spawner.nextSpawnData)
        assertEquals(spawner.potentials.size, 1)
        assertEquals(spawner.potentials[0].weight, 1)
        assertNull(spawner.potentials[0].data.entityId)
        assertNull(spawner.potentials[0].data.raw)

        spawner.load(mapOf("SpawnData" to mapOf("entity" to mapOf("id" to "minecraft:pig"))))
        assertEquals(spawner.nextSpawnData?.entityId, "minecraft:pig")
        spawner.load(mapOf("SpawnData" to mapOf("id" to "minecraft:cow")))
        assertEquals(spawner.nextSpawnData?.entityId, "minecraft:pig")
        assertEquals(spawner.potentials.single().data.entityId, "minecraft:pig")
        spawner.load(mapOf("SpawnPotentials" to listOf(mapOf("weight" to 2, "data" to mapOf("id" to "minecraft:cow")))))
        assertEquals(spawner.potentials.size, 1)
        assertEquals(spawner.potentials[0].weight, 1)
        assertEquals(spawner.potentials[0].data.entityId, "minecraft:pig")

        val trial = TrialSpawnerBlockEntity(session, BlockPosition(4, 64, 3), state("trial_spawner"))
        trial.load(mapOf("spawn_data" to mapOf("id" to "minecraft:pig")))
        assertNull(trial.nextSpawnData)
        assertNull(trial.toNbt()["spawn_data"])
        trial.load(mapOf("spawn_data" to mapOf("entity" to mapOf("id" to "minecraft:pig"))))
        assertNotNull(trial.toNbt()["spawn_data"])
        trial.load(mapOf("spawn_data" to mapOf("id" to "minecraft:pig")))
        assertNull(trial.nextSpawnData)
        trial.load(mapOf(
            "normal_config" to mapOf("spawn_potentials" to listOf(mapOf("weight" to 1, "data" to mapOf("entity" to mapOf("id" to "minecraft:pig"))))),
            "target_cooldown_length" to 5,
            "required_player_range" to 20,
        ))
        assertEquals(trial.normalConfig.spawnPotentials.size, 1)
        assertEquals(trial.targetCooldownLength, 5)
        assertEquals(trial.requiredPlayerRange, 20)
        trial.load(mapOf(
            "normal_config" to mapOf("spawn_potentials" to listOf(mapOf("weight" to 1, "data" to mapOf("id" to "minecraft:pig")))),
            "target_cooldown_length" to 7,
            "required_player_range" to 30,
        ))
        assertEquals(trial.normalConfig.spawnPotentials.size, 0)
        assertEquals(trial.ominousConfig.spawnPotentials.size, 0)
        assertEquals(trial.targetCooldownLength, 36000)
        assertEquals(trial.requiredPlayerRange, 14)
    }

    fun `vault keyhole uses horizontal facing`() {
        val session = session()
        session.particle("vault_connection")
        val position = BlockPosition(3, 64, 3)
        val probe = Probe()
        session.world.particle = probe
        val uuid = UUID.randomUUID()
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(3.5, 64.0, 3.5))
        session.world.entities.add(1, uuid, player)
        val stone = session.registries.item["minecraft:stone"]!!
        val vault = VaultBlockEntity(session, position, testState("vault", BlockProperties.FACING_HORIZONTAL to Directions.EAST))
        vault.shared = VaultBlockEntity.Shared(ItemStack(stone), linkedSetOf(uuid), 4.5)
        session.world.updateTime(20)
        session.world::random.forceSet(object : Random() {
            override fun nextFloat() = 0.01f
        })
        vault.tick()
        assertTrue(probe.hits.any { it.type == minecraft("vault_connection") && it.position == Vec3d(4.0, 65.75, 3.5) })
    }

    fun `spawner tick ignores an absent display mob when a player is near`() {
        val session = session()
        val spawner = MobSpawnerBlockEntity(session, BlockPosition(3, 64, 3), state("spawner"))
        session.world.entities.add(null, null, session.player)
        spawner.load(mapOf(
            "RequiredPlayerRange" to (-1).toShort(),
            "SpawnData" to mapOf("entity" to mapOf("id" to "minecraft:zombie")),
        ))
        spawner.prepareRender()
        spawner.tick()
        val spin = spawner.spin
        assertEquals(spin, 4.5662102699279785, 1e-9)
        assertEquals(spawner.previousSpin, 0.0)
        spawner.load(mapOf("RequiredPlayerRange" to (-1).toShort()))
        assertNull(spawner.displayEntity)
        spawner.tick()
        assertEquals(spawner.previousSpin, 0.0)
        assertEquals(spawner.spin, spin)
        assertEquals(spawner.delay, 20)
    }

    fun `potent sulfur passability queries a point at the sulfur y`() {
        val session = session()
        val position = BlockPosition(3, 10, 3)
        session.block(position, state("potent_sulfur"))
        val sulfur = PotentSulfurBlockEntity(session, position, state("potent_sulfur"))
        session.block(position.up(1), state("white_shulker_box"))
        assertNull(sulfur.source())
        session.block(position.up(1), state("water"))
        session.block(position.up(2), state("oak_slab").withProperties(BlockProperties.WATERLOGGED to true))
        assertNull(sulfur.source())
        session.block(position.up(2), state("scaffolding"))
        assertEquals(sulfur.source(), PotentSulfurBlockEntity.Source(12, 1))
    }

    fun `a moving piston drops a moved block disabled by feature flags`() {
        val session = session()
        session.features = emptySet()
        val entity = session.moving(BlockPosition(3, 64, 3), state("stone"), Directions.EAST, source = false)
        assertNull(entity.movedState)
    }

    fun `a piston pushes ender dragon parts`() {
        val session = createSession(1, light = false)
        val dragon = EnderDragon(session, session.registries.entityType[minecraft("ender_dragon")]!!, EntityData(session), Vec3d(3.5, 120.0, 3.5), EntityRotation.EMPTY)
        dragon.init()
        session.world.entities.add(100, null, dragon)
        dragon.head.position = Vec3d(3.5, 64.0, 3.5)
        val entity = PistonBlockEntity(session, BlockPosition(3, 64, 3), state("moving_piston"))
        entity.setMovement(state("stone"), Directions.EAST, extending = true, source = false, progress = 0.0f)
        entity.tick()
        assertEquals(dragon.head.physics.aabb!!.min.x, 3.51, 1.0E-9)
    }

    @Test(timeOut = 10000)
    fun `10 piston pushes`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        session.block(position.plusX(), oakFence)
        session.extend(position.plusX(-2), state("stone"))
        val entity = session.world.getBlockEntityOrNull(position) as PistonBlockEntity
        entity.tick()
        assertEquals(entity.progress, 0.5f)
        entity.tick()
        assertEquals(entity.progress, 1.0f)
        repeat(5) { entity.tick() }
        assertSame(session.world.getBlockEntityOrNull(position), entity)
        assertEquals(session.world[position.plusX()], oakFence)
        entity.tick()
        assertNull(session.world.getBlockEntityOrNull(position))
        assertEquals(session.world[position], state("stone"))
        assertEquals(session.world[position.plusX()], oakFence.with("west", true))
    }

    @Test(timeOut = 10000)
    fun `10 a piston can remove itself and settle during the chunk tick`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        val chunk = session.world.chunks[position.chunkPosition]!!
        val honey = state("honey_block")
        val piston = session.moving(position, honey, Directions.EAST, source = false)
        repeat(7) { chunk.tick() }
        assertSame(session.world.getBlockEntityOrNull(position), piston)
        chunk.tick()
        assertNull(session.world.getBlockEntityOrNull(position))
        assertEquals(session.world[position], honey)
    }

    @Test(timeOut = 10000)
    fun `a dispatched piston cannot remove a replacement chest`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        session.extend(position.plusX(-2), state("stone"))
        val piston = session.world.getBlockEntityOrNull(position) as PistonBlockEntity
        repeat(7) { piston.tick() }
        session.world.applyServerBlockChange(position, state("chest"))
        val chest = session.world.getBlockEntityOrNull(position) as ChestBlockEntity
        piston.tick()
        assertEquals(session.world[position], state("chest"))
        assertSame(session.world.getBlockEntityOrNull(position), chest)
    }

    @Test(timeOut = 10000)
    fun `a dispatched head cannot finish the new sticky pull at its position`() {
        val session = session()
        val base = BlockPosition(3, 64, 3)
        val front = base.plusX()
        session.block(front.plusX(), state("stone"))
        session.extend(base, null, sticky = true)
        val head = session.world.getBlockEntityOrNull(front) as PistonBlockEntity
        repeat(7) { head.tick() }
        BlockEvents.handle(session, base, 1, 5)
        val pull = session.world.getBlockEntityOrNull(front) as PistonBlockEntity
        assertNotSame(pull, head)
        assertFalse(pull.extending)
        assertEquals(pull.movedState, state("stone"))
        val updates = mutableListOf<BlockPosition>()
        session.world.neighborShapeUpdater = { world, target, from, changed, state, depth ->
            updates += changed
            ShapeUpdates.UPDATER(world, target, from, changed, state, depth)
        }
        head.tick()
        assertEquals(session.world[front]?.block?.identifier, minecraft("moving_piston"))
        assertSame(session.world.getBlockEntityOrNull(front), pull)
        assertTrue(updates.isEmpty())
        assertEquals(pull.progress, 0.0f)
        repeat(8) { pull.tick() }
        assertEquals(session.world[front], state("stone"))
    }

    @Test(timeOut = 10000)
    fun `a fence settles against stone finishing on another chunk worker`() {
        val session = session(2)
        val fence = BlockPosition(15, 64, 3)
        val stone = fence.plusX()
        session.block(fence, state("stone"))
        session.extend(fence.plusX(-2), oakFence)
        val west = session.world.chunks[fence.chunkPosition]!!
        val east = session.world.chunks[stone.chunkPosition]!!
        repeat(7) {
            west.tick()
            east.tick()
        }
        val finish = Contender { east.tick() }
        session.afterRead(stone) { finish.start() }
        west.tick()
        finish.finish()
        assertEquals(session.world[stone], state("stone"))
        val placed = session.world[fence]!!
        assertEquals(placed.block, oakFence.block)
        assertEquals(placed, placed.with("east", true))
    }

    @Test(timeOut = 10000)
    fun `a computed fence update cannot erase a packet chest`() {
        val session = session(2)
        val fence = BlockPosition(15, 64, 3)
        session.block(fence, oakFence)
        session.extend(fence.plusX(-3), state("stone"))
        repeat(7) { session.world.chunks.tick() }
        val replacement = Contender { session.packet(fence, state("chest")) }
        session.world.neighborShapeUpdater = { world, target, from, changed, state, depth ->
            if (target == fence && from == Directions.WEST) {
                world.neighborShapeUpdater = ShapeUpdates.UPDATER
                // The first read feeds the shape update, the second is its write.
                session.afterRead(fence, read = 2) { replacement.start() }
            }
            ShapeUpdates.UPDATER(world, target, from, changed, state, depth)
        }
        session.world.chunks.tick()
        replacement.finish()
        assertEquals(session.world[fence], state("chest"))
        assertTrue(session.world.getBlockEntityOrNull(fence) is ChestBlockEntity)
    }

    @Test(timeOut = 10000)
    fun `39 a border change during a finish stops a later ticker in the same chunk`() {
        val session = session()
        val base = BlockPosition(1, 64, 1)
        val position = base.plusX(5)
        val chunk = session.world.chunks[base.chunkPosition]!!
        session.extend(base, null)
        repeat(7) { chunk.tick() }
        session.block(position, state("chest"))
        val chest = session.world.getBlockEntityOrNull(position) as ChestBlockEntity
        chest.setBlockActionData(1, 1)
        session.world.neighborShapeUpdater = { world, target, from, changed, state, depth ->
            if (changed == base.plusX()) world.border.setSize(8.0)
            ShapeUpdates.UPDATER(world, target, from, changed, state, depth)
        }
        chunk.tick()
        assertTrue(session.world.border.isOutside(position))
        assertEquals(chest.openness, 0.0f)
        session.world.border.setSize(200.0)
        chunk.tick()
        assertEquals(chest.openness, 0.1f)
    }

    @Test(timeOut = 10000)
    fun `block entity tick holds no world or chunk lock during piston updates`() {
        val session = session()
        val world = session.world
        val base = BlockPosition(1, 64, 3)
        session.extend(base, null)
        val chunk = world.chunks[base.chunkPosition]!!
        repeat(7) { chunk.tick() }
        val held = mutableListOf<Boolean>()
        world.neighborShapeUpdater = { level, target, from, changed, state, depth ->
            held += level.lock.isAcquired || chunk.lock.isAcquired || chunk.lock.isLocked || Thread.holdsLock(level.light)
            ShapeUpdates.UPDATER(level, target, from, changed, state, depth)
        }
        world.chunks.tick()
        assertEquals(held, List(6) { false })
    }

    private fun delayedPlaylistWrite(contender: (PlaySession, BlockPosition) -> Unit): Pair<PlaySession, JukeboxBlockEntity> {
        val session = packetSession()
        session.bind(org.libreblock.tags.MinecraftTagTypes.BLOCK, "jukebox_containers", singleChest.block)
        val world = session.world
        val at = BlockPosition(3, 64, 3)
        val other = Contender { contender(session, at) }
        // The tick pauses when it copies the has_record state, after the playlist swap.
        val playing = state("jukebox").withProperties(BlockProperties.JUKEBOX_HAS_RECORD to true)
        var armed = false
        val properties = object : Map<BlockProperty<*>, Any> by playing.properties {
            override val entries get() = playing.properties.entries.also {
                if (armed) {
                    armed = false
                    other.start()
                }
            }
        }
        world[at] = BlockState(playing.block, properties, playing.flags)
        val jukebox = world.getBlockEntityOrNull(at) as JukeboxBlockEntity
        jukebox.load(mapOf("RecordItem" to disc("minecraft:cat", 5.0f)))
        world[at.plusY()] = singleChest
        (world.getBlockEntityOrNull(at.plusY()) as ContainerBlockEntity).load(mapOf("Items" to listOf(disc("minecraft:blocks", 5.0f))))
        armed = true
        world.chunks.tick()
        other.finish()
        assertFalse(armed)
        return session to jukebox
    }

    private fun playlistWriteBeforeReplacement(unload: Boolean) {
        val (session, jukebox) = delayedPlaylistWrite { session, at ->
            if (unload) session.unload(at.chunkPosition)
            session.column(at, state("chest"))
        }
        val at = jukebox.position
        assertEquals(jukebox.playlistPosition, 0)
        assertEquals(session.world[at], state("chest"))
        assertTrue(session.world.getBlockEntityOrNull(at) is ChestBlockEntity)
    }

    @Test(timeOut = 10000)
    fun `a playlist write cannot overwrite a replacement section`() = playlistWriteBeforeReplacement(false)

    @Test(timeOut = 10000)
    fun `a playlist write cannot overwrite a reloaded column`() = playlistWriteBeforeReplacement(true)

    @Test(timeOut = 10000)
    fun `a playlist write cannot interleave a block data load`() {
        val (_, jukebox) = delayedPlaylistWrite { session, at ->
            session.data(at, "jukebox", mapOf("RecordItem" to disc("minecraft:far", 5.0f), "ticks_since_song_started" to 50L))
        }
        val component = jukebox.item?.components?.get(minecraft("jukebox_playable")) as? Map<*, *>
        assertEquals(component?.get("id"), "minecraft:far")
        assertEquals(jukebox.song?.id, minecraft("far"))
        assertEquals(jukebox.elapsed, 50L)
    }

    @Test(timeOut = 10000)
    fun `a server block change cannot overwrite a prediction made after its intercept`() {
        val session = packetSession()
        val world = session.world
        val at = BlockPosition(3, 64, 3)
        world[at] = state("dirt")
        val prediction = Contender { world.predictions.predict { world[at] = state("stone") } }
        // The first read of the position is the write's own previous state, after the intercept.
        session.afterRead(at) { prediction.start() }
        world.applyServerBlockChange(at, null)
        prediction.finish()
        assertEquals(world[at], state("stone"))
        assertNull(world.predictions[at]!!.state)
    }

    @Test(timeOut = 10000)
    fun `settlement cannot see the empty middle of an identical section resend`() {
        val session = packetSession()
        val fence = BlockPosition(15, 64, 3)
        val support = fence.plusX()
        session.extend(fence.plusX(-2), oakFence)
        session.packet(fence.plusX(-1), null)
        session.column(support, state("stone"))
        val west = session.world.chunks[fence.chunkPosition]!!
        repeat(7) { west.tick() }
        val settlement = Contender { west.tick() }
        val east = session.world.chunks[support.chunkPosition]!!
        val blocks = east[support.sectionHeight]!!.blocks
        // The resend clears the section, then installs the packet palette.
        blocks.lock = object : Lock by east.lock {
            override fun unlock() {
                east.lock.unlock()
                if (blocks.isEmpty) settlement.start()
            }
        }
        session.column(support, state("stone"))
        settlement.finish()
        assertEquals(session.world[support], state("stone"))
        assertEquals(session.world[fence], oakFence.with("east", true))
    }

    @Test(timeOut = 10000)
    fun `a chunk dropped by a shrinking radius keeps ticking its block entities`() {
        val session = packetSession()
        val chunks = session.world.chunks
        chunks.setRadius(10)
        val at = BlockPosition(12 * 16 + 3, 64, 3)
        session.columnNeighbours(at)
        session.column(at, state("chest"))
        val chest = session.world.getBlockEntityOrNull(at) as ChestBlockEntity
        chest.setBlockActionData(1, 1)
        chunks.setRadius(5)
        assertNull(chunks[at.chunkPosition])
        assertNotNull(chunks.stored(at.chunkPosition))
        chunks.tick()
        assertEquals(chest.openness, 0.1f)
    }

    @Test(timeOut = 10000)
    fun `an expanding radius ticks a loaded chunk and a reload replaces its block entity`() {
        val session = packetSession()
        val world = session.world
        val chunks = world.chunks
        chunks.setRadius(2)
        val at = BlockPosition(7 * 16 + 3, 64, 3)
        session.column(at, state("chest"))
        assertNull(chunks.stored(at.chunkPosition))
        chunks.setRadius(10)
        session.columnNeighbours(at)
        session.column(at, state("chest"))
        val first = world.getBlockEntityOrNull(at) as ChestBlockEntity
        first.setBlockActionData(1, 1)
        chunks.tick()
        assertEquals(first.openness, 0.1f)
        session.unload(at.chunkPosition)
        chunks.tick()
        assertEquals(first.openness, 0.1f)
        session.column(at, state("chest"))
        val reloaded = world.getBlockEntityOrNull(at) as ChestBlockEntity
        assertNotSame(reloaded, first)
        reloaded.setBlockActionData(1, 1)
        chunks.tick()
        assertEquals(reloaded.openness, 0.1f)
        assertEquals(first.openness, 0.1f)
    }

    @Test(timeOut = 10000)
    fun `a block entity lookup cannot replace the entity a data packet loads`() {
        val session = packetSession()
        val world = session.world
        val at = BlockPosition(3, 64, 3)
        world[at] = state("jukebox")
        world.chunks[at.chunkPosition]!![at.sectionHeight]!!.entities[at.inSectionPosition] = null
        val load = Contender { session.data(at, "jukebox", mapOf("RecordItem" to disc("minecraft:far", 5.0f))) }
        // The second read is the lookup's creation, before it stores its entity.
        session.afterRead(at, read = 2) { load.start() }
        world.getBlockEntity(at)
        load.finish()
        val jukebox = world.getBlockEntityOrNull(at) as JukeboxBlockEntity
        assertEquals((jukebox.item?.components?.get(minecraft("jukebox_playable")) as? Map<*, *>)?.get("id"), "minecraft:far")
    }

    @Test(timeOut = 10000)
    fun `a server block change cannot bypass a prediction created during a listener`() {
        val session = packetSession()
        val world = session.world
        val at = BlockPosition(3, 64, 3)
        val trigger = BlockPosition(4, 64, 3)
        world[at] = state("dirt")
        val task = FutureTask { world.applyServerBlockChange(at, null) }
        val thread = Thread(task, "contender").apply { isDaemon = true }
        val release = CountDownLatch(1)
        val reached = AtomicBoolean()
        session.afterRead(at) {
            if (Thread.currentThread() === thread) {
                reached.set(true)
                check(release.await(10, TimeUnit.SECONDS))
            }
        }
        var armed = true
        session.events.listen<WorldUpdateEvent> { event ->
            val write = event.update as? SingleBlockUpdate
            if (armed && write?.position == trigger) {
                armed = false
                thread.start()
                val threads = ManagementFactory.getThreadMXBean()
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
                while (!task.isDone && !reached.get() && threads.getThreadInfo(thread.threadId())?.lockOwnerId != Thread.currentThread().threadId()) {
                    check(System.nanoTime() < deadline) { "Contender neither finished nor waited for this thread" }
                    Thread.onSpinWait()
                }
                world.predictions.predict { world[at] = state("stone") }
                release.countDown()
            }
        }
        world[trigger] = state("stone")
        assertFalse(armed)
        task.get(10, TimeUnit.SECONDS)
        assertEquals(world[at], state("stone"))
        val entry = world.predictions[at]!!
        assertNull(entry.state)
        assertEquals(entry.sequence, 1)
    }

    @Test(timeOut = 10000)
    fun `a moving piston cannot push a player arriving after removal`() {
        val session = session()
        val at = BlockPosition(3, 64, 3)
        session.extend(at.plusX(-2), state("stone"))
        session.packet(at.plusX(-1), null)
        val player = createPlayer(session)
        val arrival = Vec3d(3.5, 64.0, 3.5)
        val removal = Contender {
            session.packet(at, null)
            player.forceTeleport(arrival)
        }
        val physics: KProperty0<EntityPhysics<*>> = player::physics
        physics.forceSet(object : EntityPhysics<LocalPlayerEntity>(player) {
            var armed = true
            override var aabb: AABB?
                get() {
                    if (armed) {
                        armed = false
                        removal.start()
                    }
                    return super.aabb
                }
                protected set(value) { super.aabb = value }
        })
        session.world.chunks.tick()
        removal.finish()
        assertNull(session.world.getBlockEntityOrNull(at))
        assertEquals(player.physics.position, arrival)
    }

    @Test(timeOut = 10000)
    fun `a reset after the chunk snapshot discards later tickers`() {
        val session = session()
        val world = session.world
        val base = BlockPosition(1, 64, 3)
        val at = base.plusX(4)
        session.extend(base, null)
        repeat(7) { world.chunks[base.chunkPosition]!!.tick() }
        world[at] = state("chest")
        val chest = world.getBlockEntityOrNull(at) as ChestBlockEntity
        chest.setBlockActionData(1, 1)
        world.neighborShapeUpdater = { _, _, _, _, _, _ ->
            world.neighborShapeUpdater = null
            world.clear()
        }
        world.chunks.tick()
        assertNull(world.chunks[at.chunkPosition])
        assertEquals(chest.openness, 0.0f)
    }

    @Test(timeOut = 10000)
    fun `a reset waiting for a finish also discards its old level predictions`() {
        val session = session()
        val world = session.world
        val base = BlockPosition(1, 64, 3)
        val at = base.plusX(4)
        session.extend(base, null)
        repeat(7) { world.chunks[base.chunkPosition]!!.tick() }
        val reset = Contender { world.clear() }
        world.neighborShapeUpdater = { _, _, _, _, _, _ ->
            world.neighborShapeUpdater = null
            reset.start()
            world.predictions.predict { world[at] = state("stone") }
        }
        world.chunks.tick()
        reset.finish()
        assertNull(world.chunks[base.chunkPosition])
        assertNull(world.predictions[at])
        assertEquals(world.predictions.sequence, 0)
    }

    private fun PlaySession.towardsFence(fence: BlockPosition, both: Boolean = false) {
        block(fence, oakFence)
        extend(fence.plusX(-3), state("stone"))
        if (both) {
            val base = fence.plusX(3)
            block(base, state("piston").withProperties(BlockProperties.FACING to Directions.WEST))
            block(base.plusX(-1), state("stone"))
            assertNotNull(BlockEvents.handle(this, base, 0, 4))
        }
        repeat(7) { world.chunks.tick() }
    }

    private fun PlaySession.beforeFenceWrite(fence: BlockPosition, action: () -> Unit) {
        world.neighborShapeUpdater = { level, target, from, changed, state, depth ->
            if (target == fence && from == Directions.WEST) {
                level.neighborShapeUpdater = ShapeUpdates.UPDATER
                // The first read feeds the shape update, the second is its write.
                afterRead(fence, read = 2, action)
            }
            ShapeUpdates.UPDATER(level, target, from, changed, state, depth)
        }
    }

    @Test(timeOut = 10000)
    fun `opposite finishes add both sides of a boundary fence`() {
        val session = session(2)
        val fence = BlockPosition(15, 64, 3)
        session.towardsFence(fence, both = true)
        val east = Contender { session.world.chunks[fence.plusX().chunkPosition]!!.tick() }
        session.beforeFenceWrite(fence, east::start)
        session.world.chunks.tick()
        east.finish()
        assertEquals(session.world[fence.plusX(-1)], state("stone"))
        assertEquals(session.world[fence.plusX()], state("stone"))
        assertEquals(session.world[fence], oakFence.with("west", true)!!.with("east", true))
    }

    /** [replace] runs in the listener of the finish's write, before its notifications. */
    private fun replacementBeforeNotification(expected: BlockState = oakFence, replace: PlaySession.(BlockPosition, BlockPosition) -> Unit) {
        val session = packetSession()
        val fence = BlockPosition(16, 64, 3)
        val stone = fence.plusX(-1)
        session.towardsFence(fence)
        var replaced = false
        session.events.listen<WorldUpdateEvent> { event ->
            val write = event.update as? SingleBlockUpdate
            if (!replaced && write?.position == stone && write.state == state("stone")) {
                session.replace(stone, fence)
                replaced = true
            }
        }
        session.world.chunks.tick()
        assertTrue(replaced)
        assertEquals(session.world[fence], expected)
    }

    @Test(timeOut = 10000)
    fun `source replaced after commit does not notify the fence`() = replacementBeforeNotification { stone, _ ->
        packet(stone, null)
    }

    @Test(timeOut = 10000)
    fun `an identical source in a reloaded column does not inherit notifications`() = replacementBeforeNotification { stone, _ ->
        unload(stone.chunkPosition)
        column(stone, state("stone"))
    }

    @Test(timeOut = 10000)
    fun `a fence in a reloaded target column does not inherit notifications`() = replacementBeforeNotification { _, fence ->
        unload(fence.chunkPosition)
        world.chunks.update(fence.chunkPosition, ChunkData(), false)
        world[fence] = oakFence
    }

    @Test(timeOut = 10000)
    fun `an unrelated column resend does not cancel a finish notification`() = replacementBeforeNotification(oakFence.with("west", true)!!) { _, _ ->
        column(BlockPosition(-1, 64, 3), state("stone"))
    }

    /** The first notification of the finish's write changes the source or reloads the fence column. */
    private fun pendingFenceUpdate(reload: Boolean) {
        val session = packetSession()
        val fence = BlockPosition(16, 64, 3)
        val stone = fence.plusX(-1)
        session.towardsFence(fence)
        var changed = false
        session.world.neighborShapeUpdater = { world, target, from, source, state, depth ->
            if (source == stone && target == stone.plusX(-1)) {
                if (reload) {
                    session.unload(fence.chunkPosition)
                    world.chunks.update(fence.chunkPosition, ChunkData(), false)
                    world[fence] = oakFence
                } else session.packet(stone, null)
                changed = true
            }
            ShapeUpdates.UPDATER(world, target, from, source, state, depth)
        }
        session.world.chunks.tick()
        assertTrue(changed)
        assertEquals(session.world[fence], if (reload) oakFence else oakFence.with("west", true))
    }

    @Test(timeOut = 10000)
    fun `a pending request keeps its captured neighbor through a nested write`() = pendingFenceUpdate(false)

    @Test(timeOut = 10000)
    fun `a pending request does not reach a reloaded target`() = pendingFenceUpdate(true)

    @Test(timeOut = 10000)
    fun `stairs connect when the corner finishes after the last horizontal read`() {
        val session = session(2)
        val at = BlockPosition(15, 64, 3)
        val stairs = CreativeTestUtil.vanilla.block[minecraft("oak_stairs")]!!.states.default
        val facingEast = stairs.with("facing", "east")!!
        session.block(at, stairs.with("facing", "south")!!)
        session.extend(at.plusX(-2), facingEast)
        session.packet(at.plusX(-1), null)
        repeat(7) { session.world.chunks.tick() }
        val corner = Contender { session.world.chunks[at.plusX().chunkPosition]!!.tick() }
        session.afterRead(at + Directions.UP, action = corner::start)
        session.world.chunks.tick()
        corner.finish()
        assertEquals(session.world[at.plusX()], stairs.with("facing", "south"))
        assertEquals(session.world[at], facingEast.with("shape", "outer_right"))
    }

    @Test(timeOut = 10000)
    fun `perpendicular pistons on different chunk workers retain both displacements`() {
        val session = session(2)
        val at = BlockPosition(15, 64, 3)
        session.extend(at.plusX(-2), state("stone"))
        val base = at.plusX().plusZ(-2)
        session.block(base, state("piston").withProperties(BlockProperties.FACING to Directions.SOUTH))
        session.block(base.plusZ(), state("stone"))
        assertNotNull(BlockEvents.handle(session, base, 0, 3))
        session.packet(at.plusX(-1), null)
        session.packet(base.plusZ(), null)
        val player = createPlayer(session)
        val writes = mutableListOf<Vec3d>()
        val south = Contender { session.world.chunks[base.chunkPosition]!!.tick() }
        val physics: KProperty0<EntityPhysics<*>> = player::physics
        physics.forceSet(object : EntityPhysics<LocalPlayerEntity>(player) {
            override fun forceTeleport(position: Vec3d) {
                if (this.position.x == 15.75 && position.x > this.position.x) south.start()
                writes += position
                super.forceTeleport(position)
            }
        })
        player.forceTeleport(Vec3d(15.75, 64.0, 3.5))
        session.world.chunks[at.chunkPosition]!!.tick()
        south.finish()
        assertEquals(writes.size, 3)
        assertTrue(writes.any { it.z > 3.5 })
        assertEquals(player.physics.aabb!!.min.x, 15.51, 1.0E-9)
        assertEquals(player.physics.aabb!!.min.z, 3.51, 1.0E-9)
    }

    @Test(timeOut = 10000)
    fun `a packet during settlement wins without stale shape updates`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        val fence = position.plusX()
        session.block(fence, oakFence)
        session.extend(position.plusX(-2), state("stone"))
        val piston = session.world.getBlockEntityOrNull(position) as PistonBlockEntity
        repeat(7) { piston.tick() }
        session.afterRead(fence) { session.world.applyServerBlockChange(position, state("chest")) }
        piston.tick()
        assertEquals(session.world[position], state("chest"))
        assertTrue(session.world.getBlockEntityOrNull(position) is ChestBlockEntity)
        assertEquals(session.world[fence], oakFence)
    }

    @Test(timeOut = 10000)
    fun `a fence settles against stone finishing in a nested tick across the chunk boundary`() {
        val session = session(2)
        val fence = BlockPosition(15, 64, 3)
        val stone = fence.plusX()
        session.block(fence, state("stone"))
        session.extend(fence.plusX(-2), oakFence)
        val west = session.world.chunks[fence.chunkPosition]!!
        val east = session.world.chunks[stone.chunkPosition]!!
        repeat(7) {
            west.tick()
            east.tick()
        }
        session.afterRead(stone) {
            assertEquals(session.world[fence]?.block?.identifier, minecraft("moving_piston"))
            east.tick()
        }
        west.tick()
        assertEquals(session.world[stone], state("stone"))
        val placed = session.world[fence]!!
        assertEquals(placed.block, oakFence.block)
        assertEquals(placed, placed.with("east", true))
        assertNull(session.world.getBlockEntityOrNull(stone))
        assertNull(session.world.getBlockEntityOrNull(fence))
    }

    @Test(timeOut = 10000)
    fun `a shape callback can tick chunks while owning the mutation monitor`() {
        val session = session()
        val world = session.world
        val base = BlockPosition(1, 64, 3)
        session.extend(base, null)
        val chunk = world.chunks[base.chunkPosition]!!
        repeat(7) { chunk.tick() }
        // A second ticking entity, so the nested tick has work in this chunk.
        world[base.plusX(4)] = state("chest")
        val chest = world.getBlockEntityOrNull(base.plusX(4)) as ChestBlockEntity
        chest.setBlockActionData(1, 1)
        world.neighborShapeUpdater = { level, _, _, _, _, _ ->
            level.neighborShapeUpdater = ShapeUpdates.UPDATER
            level.chunks.tick()
        }
        chunk.tick()
        assertNull(world.getBlockEntityOrNull(base.plusX()))
        assertEquals(chest.openness, 0.2f)
    }

    private val oakFence get() = CreativeTestUtil.vanilla.block[minecraft("oak_fence")]!!.states.default

    private fun PlaySession.extend(base: BlockPosition, moved: BlockState?, sticky: Boolean = false) {
        world.neighborShapeUpdater = ShapeUpdates.UPDATER
        block(base, state(if (sticky) "sticky_piston" else "piston").withProperties(BlockProperties.FACING to Directions.EAST))
        world[base.plusX()] = moved
        assertNotNull(BlockEvents.handle(this, base, 0, 5))
    }

    /** Runs [action] on another thread; [start] returns once it finished or waits on a monitor this thread owns. */
    private class Contender(action: () -> Unit) {
        private val task = FutureTask(action)
        private val thread = Thread(task, "contender").apply { isDaemon = true }

        fun start() {
            thread.start()
            val owner = Thread.currentThread().threadId()
            val threads = ManagementFactory.getThreadMXBean()
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while (!task.isDone && threads.getThreadInfo(thread.threadId())?.lockOwnerId != owner) {
                check(System.nanoTime() < deadline) { "Contender neither finished nor waited for this thread" }
                Thread.onSpinWait()
            }
        }

        fun finish() {
            assertNotEquals(thread.state, Thread.State.NEW, "Barrier not reached")
            task.get(10, TimeUnit.SECONDS)
        }
    }

    /** Runs [action] on the [read]th read of [position]'s state. */
    private fun PlaySession.afterRead(position: BlockPosition, read: Int = 1, action: () -> Unit) {
        val blocks = world.chunks[position.chunkPosition]!![position.sectionHeight]!!.blocks
        val original = ArraySectionStorage(Array(ChunkSize.BLOCKS_PER_SECTION) { blocks[InSectionPosition(it)] })
        var remaining = 0
        blocks.setData(object : SectionStorage<BlockState> by original {
            override fun get(index: Int) = original[index].also {
                if (index == position.inSectionPosition.index && --remaining == 0) action()
            }
        })
        remaining = read // armed after setData, which reads every entry
    }

    private fun PlaySession.packet(position: BlockPosition, state: BlockState?) {
        val body = PlayOutByteBuffer(this).apply {
            writeBlockPosition(position)
            writeVarInt(if (state == null) 0 else registries.blockState.getId(state))
        }
        BlockS2CP(ChunkFormatTestUtil.buffer(this, body.toArray())).handle(this)
    }

    private fun PlaySession.data(position: BlockPosition, path: String, nbt: Map<String, Any>) {
        val body = PlayOutByteBuffer(this).apply {
            writeBlockPosition(position)
            writeVarInt(ChunkFormatTestUtil.blockEntityTypeId(this@data, path))
            writeNBT(nbt)
        }
        BlockDataS2CP(ChunkFormatTestUtil.buffer(this, body.toArray())).handle(this)
    }

    private fun PlaySession.unload(position: ChunkPosition) {
        UnloadChunkS2CP(ChunkFormatTestUtil.buffer(this, ChunkFormatTestUtil.long(position.raw))).handle(this)
    }

    /** A single uniform section, with one chest entry when [state] is a chest. */
    private fun PlaySession.column(position: BlockPosition, state: BlockState) = with(ChunkFormatTestUtil) {
        val section = bytes("10 00 00 00 00") + varInt(registries.blockState.getId(state)) + bytes("00 00")
        val entities = if (state.block.identifier == minecraft("chest")) {
            byteArrayOf(1, ((position.x shl 4) or (position.z and 15)).toByte(), 0, position.y.toByte()) + varInt(blockEntityTypeId(this@column, "chest")) + byteArrayOf(0)
        } else byteArrayOf(0)
        val chunk = position.chunkPosition
        val body = concat(int(chunk.x), int(chunk.z), byteArrayOf(0), varInt(section.size), section, entities, ByteArray(6))
        ChunkS2CP(buffer(this@column, body)).handle(this@column)
    }

    private fun PlaySession.columnNeighbours(at: BlockPosition) {
        val chunk = at.chunkPosition
        for (dx in -1..1) for (dz in -1..1) {
            if (dx != 0 || dz != 0) column(BlockPosition((chunk.x + dx) * 16 + 3, at.y, (chunk.z + dz) * 16 + 3), state("stone"))
        }
    }

    private fun packetSession() = session(2, DimensionProperties(minY = 64, height = 16)).apply {
        registries.biome.add(0, Biome(minecraft("plains"), 0.0f, 0.0f))
    }

    private fun pushed(moved: BlockState, facing: Directions, at: Vec3d, extending: Boolean = true, source: Boolean = false, ground: Boolean = false, ticks: Int = 1): LocalPlayerEntity {
        val session = createSession(1, light = false)
        val player = createPlayer(session)
        player.forceTeleport(at)
        player.physics.onGround = ground
        val entity = PistonBlockEntity(session, BlockPosition(3, 64, 3), state("moving_piston"))
        entity.setMovement(moved, facing, extending, source, 0.0f)
        repeat(ticks) {
            entity.tick()
            session.world.updateTime(session.world.time.age + 1)
        }
        return player
    }

    fun `10 piston push distances`() {
        val player = pushed(state("stone"), Directions.EAST, Vec3d(3.5, 64.0, 3.5), ticks = 2)
        assertEquals(player.physics.aabb!!.min.x, 4.01, 1.0E-9)
        assertEquals(pushed(state("stone"), Directions.EAST, Vec3d(3.5, 64.0, 3.5)).physics.aabb!!.min.x, 3.51, 1.0E-9)
    }

    fun `10 piston head pushes with its collision shape`() {
        val head = state("piston_head").withProperties(BlockProperties.FACING to Directions.EAST)
        assertEquals(pushed(head, Directions.EAST, Vec3d(3.5, 64.0, 3.5), source = true).physics.aabb!!.min.x, 3.51, 1.0E-9)
    }

    fun `10 retracting source pushes with the moved base facing`() {
        val session = createSession(1, light = false)
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(4.2, 64.0, 4.4))
        val entity = PistonBlockEntity(session, BlockPosition(3, 64, 3), state("moving_piston"))
        val moved = state("sticky_piston").withProperties(BlockProperties.FACING to Directions.NORTH)
        entity.setMovement(moved, Directions.EAST, extending = false, source = true, progress = 0.0f)
        entity.tick()
        assertEquals(player.physics.position.x, 4.2 - 0.51, 1.0E-9)
    }

    fun `10 slime sets the simulated entity's velocity along the movement`() {
        val player = pushed(state("slime_block"), Directions.UP, Vec3d(3.5, 64.2, 3.5))
        assertEquals(player.physics.velocity.y, 1.0)
        assertEquals(player.physics.position.y, 64.51, 1.0E-9)
        assertEquals(pushed(state("stone"), Directions.UP, Vec3d(3.5, 64.2, 3.5)).physics.velocity.y, 0.0)
    }

    fun `10 honey drags an entity resting on it`() {
        val player = pushed(state("honey_block"), Directions.EAST, Vec3d(2.5, 64.9375, 3.5), ground = true)
        assertEquals(player.physics.position.x, 3.0, 1.0E-9)
        assertEquals(pushed(state("honey_block"), Directions.EAST, Vec3d(2.5, 64.9375, 3.5)).physics.position.x, 2.5, 1.0E-9)
    }

    private fun PlaySession.moving(position: BlockPosition, moved: BlockState, facing: Directions, source: Boolean) = PistonBlockEntity(this, position, state("moving_piston")).also {
        block(position, state("moving_piston"))
        world.chunks[position.chunkPosition]!![position.sectionHeight]!!.entities[position.inSectionPosition] = it
        it.setMovement(moved, facing, extending = false, source = source, progress = 0.0f)
    }

    private fun retractHoney(facing: Directions, frontFirst: Boolean): LocalPlayerEntity {
        val session = createSession(1, light = false)
        val player = createPlayer(session)
        val base = BlockPosition(if (facing == Directions.EAST) 3 else 5, 64, 3)
        val source = session.moving(base, state("sticky_piston").withProperties(BlockProperties.FACING to facing), facing, source = true)
        val honey = session.moving(base + facing, state("honey_block"), facing, source = false)
        player.forceTeleport(Vec3d(base.x + 2.0 * facing.x + 0.5, 64.9375, 3.5))
        repeat(2) {
            player.physics.move(Vec3d(0.0, -0.0784, 0.0))
            assertTrue(player.physics.onGround)
            (if (frontFirst) listOf(honey, source) else listOf(source, honey)).forEach { it.tick() }
            session.world.updateTime(session.world.time.age + 1)
        }
        return player
    }

    fun `10 retracting sticky piston drags an entity on honey by a full block`() {
        assertEquals(retractHoney(Directions.EAST, frontFirst = false).physics.position.x, 4.5, 1.0E-9)
        assertEquals(retractHoney(Directions.WEST, frontFirst = false).physics.position.x, 4.5, 1.0E-9)
        assertEquals(retractHoney(Directions.EAST, frontFirst = true).physics.position.x, 4.48, 1.0E-9)
        assertEquals(retractHoney(Directions.WEST, frontFirst = true).physics.position.x, 4.52, 1.0E-9)
    }

    fun `124 moving pistons going the piston move's way are only their base part during it`() {
        val session = createSession(1, light = false)
        val player = createPlayer(session)
        val position = BlockPosition(3, 64, 3)
        session.moving(position, state("sticky_piston").withProperties(BlockProperties.FACING to Directions.EAST), Directions.EAST, source = true)
        player.forceTeleport(Vec3d(5.5, 64.0, 3.5))
        assertEquals(player.physics.collide(Vec3d(-0.6, 0.0, 0.0)).x, -0.2, 1.0E-7)
        player.physics.pistonMove(Vec3d(-0.5, 0.0, 0.0), Directions.WEST)
        assertEquals(player.physics.position.x, 5.0, 1.0E-9)
        session.world.updateTime(session.world.time.age + 1)
        player.forceTeleport(Vec3d(5.5, 64.0, 3.5))
        player.physics.pistonMove(Vec3d(-0.5, 0.0, 0.0), Directions.EAST)
        assertEquals(player.physics.position.x, 5.3, 1.0E-7)
    }

    fun `moving piston collides from the cell beside the scanned box on either side`() {
        for (facing in listOf(Directions.EAST, Directions.WEST)) {
            val session = createSession(1, light = false)
            val player = createPlayer(session)
            session.moving(BlockPosition(4, 64, 3) + facing.inverted, state("stone"), facing, source = false)
            player.forceTeleport(Vec3d(4.5, 66.0, 3.5))
            assertEquals(player.physics.collide(Vec3d(0.0, -3.0, 0.0)).y, -1.0, 1.0E-9)
        }
    }

    fun `moving piston collides through its block entity`() {
        val session = createSession(1, light = false)
        val player = createPlayer(session)
        val position = BlockPosition(3, 64, 3)
        session.block(position, state("moving_piston"))
        val entity = PistonBlockEntity(session, position, state("moving_piston"))
        session.world.chunks[position.chunkPosition]!![position.sectionHeight]!!.entities[position.inSectionPosition] = entity
        entity.setMovement(state("stone"), Directions.EAST, extending = true, source = false, progress = 0.5f)
        player.forceTeleport(Vec3d(3.5, 66.0, 3.5))
        assertEquals(player.physics.collide(Vec3d(0.0, -3.0, 0.0)).y, -1.0, 1.0E-9)
        player.forceTeleport(Vec3d(4.5, 66.0, 3.5))
        assertEquals(player.physics.collide(Vec3d(0.0, -3.0, 0.0)).y, -3.0, 1.0E-9)
    }

    fun `12 sine table`() {
        assertEquals(SineTable.sin(Math.PI / 2), 1.0f)
        assertEquals(SineTable.sin(-Math.PI / 2), -1.0f)
        assertEquals(SineTable.cos(0.0), 1.0f)
        assertEquals(SineTable.cos(Math.PI), -1.0f)
    }

    fun `13 chest lid`() {
        val session = session()
        val entity = ChestBlockEntity(session, BlockPosition(3, 64, 3), state("chest"))
        entity.setBlockActionData(1, 1)
        repeat(3) { entity.tick() }
        assertEquals(entity.openness, 0.3f)
        assertEquals(entity.previousOpenness, 0.2f)
        val eased = 1.0f - (1.0f - 0.2f) * (1.0f - 0.2f) * (1.0f - 0.2f)
        assertEquals(eased, 0.488f, 0.0001f)
        assertEquals(-eased * Math.PI.toFloat() / 2.0f, -0.76655f, 0.0001f)
    }

    fun `14 spawner spin`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        val entity = MobSpawnerBlockEntity(session, position, state("spawner"))
        session.world.entities.add(null, null, session.player)
        entity.load(
            mapOf(
                "Delay" to 20.toShort(),
                "RequiredPlayerRange" to (-1).toShort(),
                "SpawnData" to mapOf("entity" to mapOf("id" to "minecraft:zombie")),
            ),
        )
        entity.prepareRender()
        entity.tick()
        assertEquals(entity.delay, 19)
        assertEquals(entity.spin, 4.5662102699279785, 1e-9)
        assertEquals(entity.drawnRotation(0.5f), 22.83105087f, 0.00001f)
    }

    fun `15 banner sway`() {
        val session = session()
        val entity = BannerBlockEntity(session, BlockPosition(1, 2, 3), state("white_banner"))
        val rotation = entity.sway(0, 0.0f)
        assertEquals(rotation, -0.059295f, 0.00001f)
    }

    fun `16 bell swing`() {
        val session = session()
        val entity = BellBlockEntity(session, BlockPosition(3, 64, 3), state("bell"))
        entity.setBlockActionData(1, Directions.NORTH.ordinal)
        repeat(5) { entity.tick() }
        val swing = entity.swing(0.0f)!!
        assertEquals(swing, -0.176433f, 0.00001f)
    }

    fun `17 end gateway cooling beam`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        val entity = EndGatewayBlockEntity(session, position, state("end_gateway"))
        entity.load(mapOf("Age" to 200L))
        entity.setBlockActionData(1, 0)
        repeat(20) { entity.tick() }
        val beam = entity.beam(0.0f)!!
        assertEquals(beam.height, 50)

        entity.load(mapOf("exit_portal" to intArrayOf(30000000, 64, 0)))
        assertNull(entity.exitPortal)
        entity.load(mapOf("exit_portal" to intArrayOf(29999999, 64, 0)))
        assertEquals(entity.exitPortal?.toList(), listOf(29999999, 64, 0))
    }

    fun `19 shulker opening`() {
        val session = session()
        val entity = ShulkerBoxBlockEntity(session, BlockPosition(3, 64, 3), state("shulker_box"))
        entity.setBlockActionData(1, 1)
        repeat(10) { entity.tick() }
        assertEquals(entity.status, ShulkerBoxBlockEntity.Status.OPENED)
        assertEquals(entity.progress, 1.0f)
    }

    fun `shulker live flags, collision and support`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        val shulker = state("shulker_box").withProperties(BlockProperties.FACING to Directions.UP)
        session.block(position, shulker)
        val entity = session.world.getBlockEntity(position) as ShulkerBoxBlockEntity
        entity.setBlockActionData(1, 1)
        var flags = BlockFlags.live(shulker, entity)!!
        assertTrue(flags.conductor)
        assertTrue(flags.full)
        assertFalse(flags.suffocates)
        assertEquals(flags.view, StateFlags.View.NONE)
        val support = BlockShapes[shulker.block.identifier]!!.support(shulker.shapeProperties(), position, BlockSurvival.context(entity))
        assertEquals(support, AABB(0.0, 0.0, 0.0, 1.0, 1.0 / 16.0, 1.0))
        repeat(5) { entity.tick() }
        flags = BlockFlags.live(shulker, entity)!!
        assertFalse(flags.conductor)
        assertFalse(flags.full)
        assertFalse(flags.suffocates)
        val collision = WorldIterator(AABB.BLOCK + position, session.world).getCollisionShape(position, shulker, null) as AABB
        assertEquals(collision.max.y, 1.0 + 0.5 * entity.progress.toDouble(), 1.0E-5)
    }

    fun `moving piston live full flag`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        val state = state("moving_piston")
        session.block(position, state)
        val entity = PistonBlockEntity(session, position, state)
        session.world.chunks[position.chunkPosition]!![position.sectionHeight]!!.entities[position.inSectionPosition] = entity
        entity.setMovement(state("stone"), Directions.EAST, extending = true, source = false, progress = 1.0f)
        assertTrue(BlockFlags.live(state, entity)!!.full)
        entity.setMovement(state("stone"), Directions.EAST, extending = true, source = false, progress = 0.5f)
        assertFalse(BlockFlags.live(state, entity)!!.full)
    }

    fun `20 structure load clamps and mode`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        session.block(position, state("structure_block"))
        val entity = session.world.getBlockEntity(position) as StructureBlockEntity
        entity.load(mapOf("posX" to 60, "sizeY" to -3))
        assertEquals(entity.posX, 48)
        assertEquals(entity.sizeY, 0)
        entity.load(mapOf("mode" to "SAVE", "sizeX" to 3, "sizeY" to 2, "sizeZ" to 3, "showair" to 1))
        assertNotNull(entity.box())
        entity.load(mapOf("mode" to "save"))
        assertEquals(entity.mode, StructureBlockModes.DATA)
        assertNull(entity.box())
        entity.load(mapOf("mode" to "LOAD", "showboundingbox" to 0))
        assertNull(entity.box())
    }

    fun `structure modes of other blocks load as data`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        session.block(position, state("structure_block"))
        val entity = session.world.getBlockEntity(position) as StructureBlockEntity
        for (mode in listOf("COMPARE", "SUBTRACT")) {
            entity.load(mapOf("mode" to mode, "sizeX" to 3, "sizeY" to 2, "sizeZ" to 3))
            assertEquals(entity.mode, StructureBlockModes.DATA, mode)
            assertNull(entity.box(), mode)
            assertEquals(session.world[position]!!.getOrNull(BlockProperties.STRUCTURE_BLOCK_MODE), StructureBlockModes.DATA, mode)
        }
    }

    fun `command block text that does not decode is absent`() {
        val entity = CommandBlockEntity(session(), BlockPosition(3, 64, 3), state("command_block"))
        entity.load(mapOf("CustomName" to "name", "LastOutput" to "output"))
        assertEquals(entity.customName?.message, "name")
        assertEquals(entity.lastOutput?.message, "output")
        entity.load(mapOf("CustomName" to emptyMap<String, Any>(), "LastOutput" to 5, "powered" to 1, "auto" to 1))
        assertNull(entity.customName)
        assertNull(entity.lastOutput)
        assertTrue(entity.powered)
        assertTrue(entity.auto)
    }

    fun `beacon effects with an invalid id are none`() {
        val entity = BeaconBlockEntity(session(), BlockPosition(1, 64, 1), state("beacon"))
        entity.load(mapOf("primary_effect" to "Minecraft:speed", "secondary_effect" to "minecraft:regeneration", "CustomName" to "name", "lock" to "key"))
        assertNull(entity.primaryEffect)
        assertEquals(entity.secondaryEffect, minecraft("regeneration"))
        assertEquals(entity.customName?.message, "name")
        assertEquals(entity.lock, "key")
        entity.load(mapOf("primary_effect" to "minecraft:Speed", "secondary_effect" to "minecraft:poison"))
        assertNull(entity.primaryEffect)
        assertNull(entity.secondaryEffect)
    }

    fun `21 structure box`() {
        val session = session()
        val entity = StructureBlockEntity(session, BlockPosition(3, 64, 3), state("structure_block"))
        entity.load(
            mapOf(
                "posX" to 0, "posY" to 1, "posZ" to 0, "sizeX" to 3, "sizeY" to 2, "sizeZ" to 4,
                "mode" to "SAVE", "rotation" to "CLOCKWISE_90",
            ),
        )
        val box = entity.box()!!
        assertEquals(box, StructureBlockEntity.Box(1, 0, -3, 3, 1, 3))
    }

    fun `22 dragon jaw`() {
        val session = session()
        val entity = SkullBlockEntity(session, BlockPosition(3, 64, 3), state("dragon_head").withProperties(BlockProperties.POWERED to true))
        repeat(2) { entity.tick() }
        assertEquals(entity.dragonJaw(0.5f), 0.4f, 0.00001f)
    }

    fun `skull profile with an invalid name is no profile`() {
        val entity = SkullBlockEntity(session(), BlockPosition(3, 64, 3), state("player_head"))
        entity.load(mapOf("profile" to "Tester Two"))
        assertNull(entity.profile)
        entity.load(mapOf("profile" to mapOf("name" to "Tester Two", "id" to intArrayOf(0, 0, 0, 1))))
        assertNull(entity.profile)
        entity.load(mapOf("profile" to mapOf("name" to "Tester_1")))
        assertEquals(entity.profile, mapOf("name" to "Tester_1"))
        entity.load(mapOf("profile" to ""))
        assertEquals(entity.profile, "")
    }

    fun `23 brushable anchor`() {
        val session = session()
        val state = state("suspicious_sand").withProperties(BlockProperties.DUSTED to 2)
        val entity = BrushableBlockEntity(session, BlockPosition(3, 64, 3), state)
        val item = session.registries.item["minecraft:stick"]!!
        entity.hitDirection = Directions.NORTH
        entity.item = org.libreblock.data.container.stack.ItemStack(item)
        val anchor = entity.anchor()!!
        assertEquals(anchor.first, 0.5)
        assertEquals(anchor.second, 0.5)
        assertEquals(anchor.third, 0.1, 0.0000001)
    }

    fun `24 decorated pot negative wobble`() {
        val session = session()
        val entity = DecoratedPotBlockEntity(session, BlockPosition(3, 64, 3), state("decorated_pot"))
        entity.wobble = DecoratedPotBlockEntity.Wobble.NEGATIVE
        entity.wobbleStart = 97
        assertEquals(entity.wobbleTransform(102, 0.0f)!!.y, -0.0625f, 0.000001f)
    }

    fun `25 vault spin copies seed`() {
        val session = session()
        val entity = VaultBlockEntity(session, BlockPosition(3, 64, 3), state("vault"))
        entity.setSpin(175.0f)
        entity.tick()
        assertEquals(entity.spin, -175.0f)
        assertEquals(entity.drawn(0.5f), 180.0f)
        val item = session.registries.item["minecraft:stone"]!!
        entity.shared = VaultBlockEntity.Shared(org.libreblock.data.container.stack.ItemStack(item, 20), LinkedHashSet(), 4.5)
        assertEquals(entity.copies(), 3)
    }

    fun `26 trial spawner spin`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        val state = state("trial_spawner").withProperties(BlockProperties.TRIAL_SPAWNER_STATE to TrialSpawnerStates.ACTIVE)
        val entity = TrialSpawnerBlockEntity(session, position, state)
        entity.load(mapOf("next_mob_spawns_at" to (session.world.time.age + 30)))
        entity.tick()
        assertEquals(entity.spin, 4.347826, 0.00001)
    }

    fun `27 sulfur source`() {
        val session = session()
        val position = BlockPosition(3, 10, 3)
        session.block(position, state("water"))
        session.block(position.up(1), state("water"))
        session.block(position.up(2), state("water"))
        session.block(position.up(3), state("water"))
        val entity = PotentSulfurBlockEntity(session, position, state("potent_sulfur"))
        val source = entity.source()!!
        assertEquals(source.y, 14)
        assertEquals(source.w, 3)
        assertEquals(entity.speedLimit(source), 0.6000000119209290)
    }

    fun `29 enchanting no player`() {
        val session = session()
        val entity = EnchantingTableBlockEntity(session, BlockPosition(3, 64, 3), state("enchanting_table"))
        entity.tick()
        assertEquals(entity.targetRotation, 0.02f)
        entity.setRotation(0.0f)
        entity.setRotation(0.0f)
        repeat(30) { entity.tick() }
        assertEquals(entity.open, 0.0f)
    }

    fun `30 enchanting target rotation`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        val player = session.player
        player.physics.forceTeleport(de.bixilon.kmath.vec.vec3.d.Vec3d(2.0, 64.5, 1.5))
        session.world.entities.add(null, null, player)
        val entity = EnchantingTableBlockEntity(session, position, state("enchanting_table"))
        entity.tick()
        assertEquals(entity.targetRotation, 0.5880026f, 0.000001f)
    }

    fun `31 creation defaults`() {
        val session = session()
        val structureState = state("structure_block").withProperties(BlockProperties.STRUCTURE_BLOCK_MODE to StructureBlockModes.SAVE)
        assertEquals(StructureBlockEntity(session, BlockPosition.EMPTY, structureState).mode, StructureBlockModes.SAVE)
        val testState = testState("test_block", org.libreblock.data.registries.blocks.properties.primitives.NamedProperty("mode", listOf("start")) to "start")
        assertEquals(TestBlockBlockEntity(session, BlockPosition.EMPTY, testState).mode, TestBlockBlockEntity.Mode.START)
        val jigsawState = testState(
            "jigsaw",
            BlockProperties.ORIENTATION to org.libreblock.data.registries.blocks.properties.Orientations.NORTH_UP,
        )
        assertEquals(JigsawBlockEntity(session, BlockPosition.EMPTY, jigsawState).joint, "rollable")
    }

    fun `32 lookup bound`() {
        val session = session()
        assertTrue(session.world.isBlockEntityLookupAllowed(2097061, 0, 64))
        assertFalse(session.world.isBlockEntityLookupAllowed(2097062, 0, 64))
        assertFalse(session.world.isBlockEntityLookupAllowed(0, 2097062, 64))
    }

    fun `33 bell particle count`() {
        assertEquals(bellParticles(21), 3)
        assertEquals(bellParticles(11), 5)
    }

    private fun bellParticles(n: Int) = ((n - 21) / -2).coerceIn(3, 15)

    fun `34 sulfur scaffolding source`() {
        val session = session()
        val position = BlockPosition(3, 10, 3)
        session.block(position, state("water"))
        session.block(position.up(1), state("water"))
        session.block(position.up(2), state("scaffolding"))
        val entity = PotentSulfurBlockEntity(session, position, state("potent_sulfur"))
        assertEquals(entity.source()!!.y, 12)
        assertEquals(entity.source()!!.w, 1)
    }

    fun `35 sulfur waterlogged slab stops`() {
        val session = session()
        val position = BlockPosition(3, 10, 3)
        session.block(position, state("water"))
        session.block(position.up(1), state("water"))
        session.block(position.up(2), state("oak_slab").withProperties(BlockProperties.WATERLOGGED to true))
        val entity = PotentSulfurBlockEntity(session, position, state("potent_sulfur"))
        assertNull(entity.source())
    }

    fun `36 enchanting wrap`() {
        val session = session()
        val entity = EnchantingTableBlockEntity(session, BlockPosition(3, 64, 3), state("enchanting_table"))
        entity.setRotation(3.5f)
        entity.setRotation(3.5f)
        // A tick without a player moves the target, but the wrap itself is deterministic.
        assertEquals(EnchantingTableBlockEntity.wrap(3.5f), -2.7831855f)
    }

    fun `37 sulfur launch height`() {
        val session = session()
        val position = BlockPosition(3, 10, 3)
        session.block(position, state("water"))
        session.block(position.up(1), state("water"))
        session.block(position.up(3), IT.BLOCK_1)
        val entity = PotentSulfurBlockEntity(session, position, state("potent_sulfur"))
        val source = entity.source()!!
        assertEquals(entity.launchHeight(source), 2)
        assertEquals(entity.speedLimit(source), 0.40000001192092896)
    }

    fun `40 command block condition`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        val state = state("command_block").withProperties(BlockProperties.FACING to Directions.EAST)
        val entity = CommandBlockEntity(session, position, state)
        entity.load(mapOf("auto" to 1, "powered" to 0, "conditionMet" to 0))
        assertTrue(entity.conditionMet)
    }

    fun `42 test instance beam and box`() {
        val session = session()
        val entity = TestInstanceBlockBlockEntity(session, BlockPosition(3, 64, 3), state("test_instance_block"))
        entity.status = TestInstanceBlockBlockEntity.Status.FINISHED
        assertEquals(entity.beamColor()?.argb, 0xff00ff00.toInt())
        entity.errorMessage = ChatComponent.of("x")
        entity.testRequired = true
        assertEquals(entity.beamColor()?.argb, 0xffff0000.toInt())
        entity.testRequired = false
        assertEquals(entity.beamColor()?.argb, 0xffff8000.toInt())
        entity.status = TestInstanceBlockBlockEntity.Status.RUNNING
        assertEquals(entity.beamColor()?.argb, 0xff808080.toInt())

        entity.size = intArrayOf(3, 2, 4)
        entity.testRotation = TestInstanceBlockBlockEntity.Rotation.CLOCKWISE_90
        entity.rotation = TestInstanceBlockBlockEntity.Rotation.COUNTERCLOCKWISE_90
        assertEquals(entity.effectiveRotation, TestInstanceBlockBlockEntity.Rotation.NONE)
        assertEquals(entity.box()!!.sizeX, 3)
        assertEquals(entity.box()!!.sizeZ, 4)

        entity.testRotation = TestInstanceBlockBlockEntity.Rotation.NONE
        entity.rotation = TestInstanceBlockBlockEntity.Rotation.CLOCKWISE_90
        assertEquals(entity.box()!!.sizeX, 4)
        assertEquals(entity.box()!!.sizeZ, 3)
    }

    fun `test instance block reads its synced test fields`() {
        val session = session()
        session.registries.syncedData[minecraft("test_instance")] = mapOf(
            minecraft("case") to mapOf("rotation" to "clockwise_90", "padding" to 3, "required" to false),
        )
        val entity = TestInstanceBlockBlockEntity(session, BlockPosition(3, 64, 3), state("test_instance_block"))
        entity.load(mapOf(
            "data" to mapOf(
                "size" to intArrayOf(2, 1, 4), "rotation" to "180", "ignore_entities" to 0,
                "status" to "finished", "test" to "minecraft:case",
            ),
        ))
        assertEquals(entity.testRotation, TestInstanceBlockBlockEntity.Rotation.CLOCKWISE_90)
        assertEquals(entity.testPadding, 3)
        assertFalse(entity.testRequired)
        assertEquals(entity.effectiveRotation, TestInstanceBlockBlockEntity.Rotation.COUNTERCLOCKWISE_90)
        val box = entity.box()!!
        assertEquals(listOf(box.x, box.y, box.z, box.sizeX, box.sizeY, box.sizeZ), listOf(3, 4, 4, 4, 1, 2))

        entity.load(mapOf(
            "data" to mapOf("size" to intArrayOf(2, 1, 4), "rotation" to "none", "ignore_entities" to 0, "status" to "cleared"),
        ))
        assertNull(entity.test)
        assertEquals(entity.testRotation, TestInstanceBlockBlockEntity.Rotation.NONE)
        assertEquals(entity.testPadding, 0)
        assertTrue(entity.testRequired)
    }

    fun `43 beacon forced section gap`() {
        val session = session()
        val position = BlockPosition(1, 0, 1)
        session.block(position, state("beacon"))
        session.block(position.up(2), state("white_stained_glass"))
        val entity = session.world.getBlockEntity(position) as BeaconBlockEntity
        entity.tick()
        assertEquals(entity.published.map { it.height }, listOf(2, 2))
    }

    fun `44 beacon odd blend`() {
        val session = session()
        val position = BlockPosition(1, 0, 1)
        session.block(position, state("beacon"))
        session.block(position.up(1), state("white_stained_glass"))
        session.block(position.up(2), state("red_stained_glass"))
        val entity = session.world.getBlockEntity(position) as BeaconBlockEntity
        entity.tick()
        assertEquals(entity.published.last().color, RGBAColor(0xd4, 0x96, 0x92, 255))
    }

    fun `beacon beam empty while levels is 0`() {
        val session = session()
        val position = BlockPosition(1, 0, 1)
        session.block(position, state("beacon"))
        val entity = session.world.getBlockEntity(position) as BeaconBlockEntity
        entity.tick()
        assertEquals(entity.published.size, 1)
        assertEquals(entity.levels, 0)
        assertTrue(entity.beam.isEmpty())
        entity.levels = 1
        assertEquals(entity.beam, entity.published)
    }

    fun `beacon top uses the world surface heightmap`() {
        val session = session(dimension = DimensionProperties(minY = -64, height = 384))
        val position = BlockPosition(1, -20, 1)
        session.block(position, state("beacon"))
        val chunk = session.world.chunks[position.chunkPosition]!!
        chunk.heightmaps[1]!![((position.z and 15) shl 4) or (position.x and 15)] = 50
        val entity = session.world.getBlockEntity(position) as BeaconBlockEntity
        entity.tick()
        assertEquals(entity.published.map { it.height }, listOf(7))
    }

    fun `45 sign allow op features`() {
        val session = session()
        val entity = SignBlockEntity(session, BlockPosition(3, 64, 3), state("oak_sign"))
        val side = mapOf(
            "messages" to listOf("A", "A", "A", "A"),
            "filtered_messages" to listOf("B", "B", "B", "B"),
        )
        entity.load(mapOf("allow_op_features" to 1, "front_text" to side))
        assertEquals(entity.front.filtered.map { it.message }, listOf("A", "A", "A", "A"))
        entity.load(mapOf("front_text" to side))
        assertEquals(entity.front.filtered.map { it.message }, listOf("B", "B", "B", "B"))
    }

    fun `sign glow reads any numeric tag as a byte`() {
        val entity = SignBlockEntity(session(), BlockPosition(3, 64, 3), state("oak_sign"))
        for ((value, glowing) in listOf(1.toByte() to true, 2.toByte() to true, (-1).toByte() to true, 0.toByte() to false, 256 to false, 3L to true, 0.5 to false, -0.5f to true, "true" to false, listOf(1) to false)) {
            entity.load(mapOf("front_text" to mapOf("has_glowing_text" to value), "back_text" to mapOf("color" to "red")))
            assertEquals(entity.front.glowing, glowing, "$value")
            assertEquals(entity.back.dye, DyeColors.RED, "$value")
        }
        entity.load(mapOf("GlowingText" to 2.toByte()))
        assertTrue(entity.front.glowing)
    }

    fun `46 comparator reaction`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        val comparator = BlockPosition(3, 64, 2)
        session.block(position, state("stone"))
        session.block(comparator, state("comparator"))
        session.block(comparator + Directions.DOWN, state("stone"))
        BlockEntityNeighbours.changed(session.world, position)
        assertNotNull(session.world[comparator])
        session.world[comparator + Directions.DOWN] = null
        BlockEntityNeighbours.changed(session.world, position)
        assertNull(session.world[comparator])
    }

    fun `changed step hops a comparator only through a redstone conductor`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        val comparator = BlockPosition(3, 64, 1)
        session.block(position + Directions.NORTH, state("ice"))
        session.block(comparator, state("comparator"))
        BlockEntityNeighbours.changed(session.world, position)
        assertNotNull(session.world[comparator])
        session.block(position + Directions.NORTH, state("stone"))
        BlockEntityNeighbours.changed(session.world, position)
        assertNull(session.world[comparator])
    }

    fun `49 structure editor capture restore`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        session.block(position, state("structure_block"))
        val entity = session.world.getBlockEntity(position) as StructureBlockEntity
        entity.load(mapOf("mode" to "LOAD"))
        entity.capture()
        entity.mirror = StructureBlockEntity.Mirror.LEFT_RIGHT
        entity.restore()
        assertEquals(entity.mirror, StructureBlockEntity.Mirror.NONE)
        entity.changeMode(StructureBlockModes.SAVE)
        entity.restore()
        assertEquals(entity.mode, StructureBlockModes.LOAD)
        assertEquals((session.world[position] as BlockState).getOrNull(BlockProperties.STRUCTURE_BLOCK_MODE), StructureBlockModes.LOAD)
    }

    fun `50 spawner render data`() {
        val session = session()
        val entity = MobSpawnerBlockEntity(session, BlockPosition(3, 64, 3), state("spawner"))
        entity.prepareRender()
        assertNotNull(entity.nextSpawnData)
        assertNull(entity.displayEntity)
        assertEquals(entity.spin, 0.0)

        val other = MobSpawnerBlockEntity(session, BlockPosition(4, 64, 3), state("spawner"))
        other.load(
            mapOf(
                "SpawnPotentials" to listOf(
                    mapOf("weight" to 1, "data" to mapOf("entity" to mapOf("id" to "minecraft:a"))),
                    mapOf("weight" to 3, "data" to mapOf("entity" to mapOf("id" to "minecraft:b"))),
                ),
            ),
        )
        assertEquals(other.potentials.sumOf { it.weight }, 4)
    }

    fun `51 shelf owner rotation`() {
        val session = session()
        val north = ShelfBlockEntity(session, BlockPosition(2, 3, 4), testState("oak_shelf", BlockProperties.FACING_HORIZONTAL to Directions.NORTH))
        assertEquals(north.ownerRotation(), 0.0f)
        val east = ShelfBlockEntity(session, BlockPosition(2, 3, 4), testState("oak_shelf", BlockProperties.FACING_HORIZONTAL to Directions.EAST))
        assertEquals(east.ownerRotation(), 90.0f)
    }

    fun `52 vault player order`() {
        val session = session()
        val entity = VaultBlockEntity(session, BlockPosition(3, 64, 3), state("vault"))
        val p1 = listOf(1, 2, 3, 4)
        val p2 = listOf(5, 6, 7, 8)
        entity.load(mapOf("shared_data" to mapOf("connected_players" to listOf(p1, p2, p1))))
        assertEquals(entity.shared.connectedPlayers.size, 2)
        assertEquals(entity.shared.connectedPlayers.first(), java.util.UUID((1L shl 32) or 2L, (3L shl 32) or 4L))
    }

    fun `54 banner empty components`() {
        val session = session()
        val entity = BannerBlockEntity(session, BlockPosition(1, 2, 3), state("white_banner"))
        entity.load(mapOf("components" to emptyMap<String, Any>()))
        assertTrue(entity.patterns.isEmpty())
        assertNull(entity.customName)
        assertTrue(entity.components.added.isEmpty())
    }

    fun `banner name that fails to decode is absent and the patterns still load`() {
        val session = session()
        val entity = BannerBlockEntity(session, BlockPosition(1, 2, 3), state("white_banner"))
        val patterns = listOf(mapOf("pattern" to mapOf("asset_id" to "minecraft:stripe_top", "translation_key" to "block.minecraft.banner.stripe_top"), "color" to "red"))
        entity.load(mapOf("CustomName" to "Flag", "patterns" to patterns))
        assertEquals(entity.customName?.message, "Flag")
        for (invalid in listOf(mapOf("selector" to "@p extra"), mapOf("text" to "x", "color" to "not a color"), 5)) {
            entity.load(mapOf("CustomName" to invalid, "patterns" to patterns))
            assertNull(entity.customName, invalid.toString())
            assertEquals(entity.patterns.map { it.pattern to it.color }, listOf("minecraft:stripe_top" to DyeColors.RED), invalid.toString())
        }
    }

    fun `57 spawner weighted potentials`() {
        val session = session()
        val entity = MobSpawnerBlockEntity(session, BlockPosition(3, 64, 3), state("spawner"))
        entity.load(
            mapOf(
                "SpawnPotentials" to listOf(
                    mapOf("weight" to 1, "data" to mapOf("entity" to mapOf("id" to "minecraft:a"))),
                    mapOf("weight" to 3, "data" to mapOf("entity" to mapOf("id" to "minecraft:b"))),
                ),
            ),
        )
        session.world::random.forceSet(object : Random() {
            override fun nextInt(bound: Int): Int {
                assertEquals(bound, 4)
                return 0
            }
        })
        entity.prepareRender()
        assertEquals(entity.nextSpawnData?.entityId, "minecraft:a")
    }

    fun `59 editors`() {
        val session = session()
        val test = TestBlockBlockEntity(session, BlockPosition.EMPTY, state("test_block"))
        test.load(mapOf("mode" to "log", "message" to "x"))
        assertEquals(test.mode, TestBlockBlockEntity.Mode.LOG)
        assertEquals(test.message, "x")

        val instance = TestInstanceBlockBlockEntity(session, BlockPosition.EMPTY, state("test_instance_block"))
        instance.load(
            mapOf(
                "data" to mapOf(
                    "size" to intArrayOf(3, 2, 4), "rotation" to "none", "ignore_entities" to 0,
                    "status" to "cleared", "test" to "minecraft:foo",
                ),
            ),
        )
        assertEquals(instance.size.toList(), listOf(3, 2, 4))
        assertFalse(instance.ignoreEntities)
        assertEquals(instance.test, "minecraft:foo")
    }

    fun `60 trial spawner config decode`() {
        val session = session()
        val entity = TrialSpawnerBlockEntity(session, BlockPosition(3, 64, 3), state("trial_spawner"))
        val potentials = listOf(mapOf("weight" to 1, "data" to mapOf("entity" to mapOf("id" to "minecraft:a"))))
        entity.load(
            mapOf(
                "normal_config" to mapOf("spawn_potentials" to potentials),
                "target_cooldown_length" to 5,
                "required_player_range" to 0,
                "total_mobs_spawned" to -1,
            ),
        )
        assertEquals(entity.normalConfig.spawnPotentials.size, 0)
        assertEquals(entity.ominousConfig.spawnPotentials.size, 0)
        assertEquals(entity.targetCooldownLength, 36000)
        assertEquals(entity.requiredPlayerRange, 14)
        assertEquals(entity.totalMobsSpawned, 0)
        entity.load(
            mapOf(
                "normal_config" to mapOf("spawn_potentials" to potentials),
                "target_cooldown_length" to 5,
                "required_player_range" to 128,
                "total_mobs_spawned" to -1,
            ),
        )
        assertEquals(entity.normalConfig.spawnPotentials.size, 1)
        assertEquals(entity.ominousConfig.spawnPotentials.size, 0)
        assertEquals(entity.targetCooldownLength, 5)
        assertEquals(entity.requiredPlayerRange, 128)
        assertEquals(entity.totalMobsSpawned, 0)
    }

    fun `61 jukebox changed item stops`() {
        val session = session()
        val entity = JukeboxBlockEntity(session, BlockPosition(3, 64, 3), state("jukebox"))
        entity.load(mapOf("RecordItem" to disc("minecraft:cat", 5.0f), "ticks_since_song_started" to 50L))
        assertNotNull(entity.song)
        entity.load(mapOf("RecordItem" to disc("minecraft:blocks", 5.0f)))
        assertNull(entity.song)
        assertEquals(entity.elapsed, 0L)
        entity.load(emptyMap())
        assertNull(entity.item)
    }

    fun `62 jukebox finished threshold`() {
        val session = session()
        val entity = JukeboxBlockEntity(session, BlockPosition(3, 64, 3), state("jukebox"))
        entity.load(mapOf("RecordItem" to disc("minecraft:cat", 5.0f), "ticks_since_song_started" to 119L))
        assertEquals(entity.elapsed, 119L)
        entity.load(mapOf("RecordItem" to disc("minecraft:cat", 5.0f), "ticks_since_song_started" to 120L))
        assertEquals(entity.elapsed, 119L)
    }

    fun `64 jukebox unchanged item`() {
        val session = session()
        val entity = JukeboxBlockEntity(session, BlockPosition(3, 64, 3), state("jukebox"))
        entity.load(mapOf("RecordItem" to disc("minecraft:cat", 5.0f), "ticks_since_song_started" to 50L))
        assertEquals(entity.elapsed, 50L)
        entity.load(mapOf("RecordItem" to disc("minecraft:cat", 5.0f), "ticks_since_song_started" to 10000L))
        assertEquals(entity.elapsed, 50L)
        entity.load(mapOf("RecordItem" to disc("minecraft:cat", 5.0f), "ticks_since_song_started" to 50L))
        assertEquals(entity.elapsed, 50L)
    }

    fun `jukebox floors fractional ticks and playlist position`() {
        val session = session()
        val entity = JukeboxBlockEntity(session, BlockPosition(3, 64, 3), state("jukebox"))
        entity.load(mapOf("RecordItem" to disc("minecraft:cat", 5.0f), "ticks_since_song_started" to -0.5, "playlist_position" to -0.5))
        assertEquals(entity.elapsed, -1L)
        assertEquals(entity.playlistPosition, -1)
        entity.load(mapOf("RecordItem" to disc("minecraft:cat", 5.0f), "playlist_position" to Double.NaN))
        assertEquals(entity.playlistPosition, 0)
        entity.load(mapOf("RecordItem" to disc("minecraft:cat", 5.0f), "playlist_position" to 1.0e20f))
        assertEquals(entity.playlistPosition, Int.MAX_VALUE)
    }

    fun `jukebox plays the default song of a disc`() {
        val session = session()
        val entity = JukeboxBlockEntity(session, BlockPosition(3, 64, 3), state("jukebox"))
        entity.load(mapOf("RecordItem" to mapOf("id" to "minecraft:music_disc_cat", "count" to 1), "ticks_since_song_started" to 10L))
        assertEquals(entity.song?.id, minecraft("cat"))
        assertEquals(entity.elapsed, 10L)
    }

    fun `65 vault config`() {
        val session = session()
        val entity = VaultBlockEntity(session, BlockPosition(3, 64, 3), state("vault"))
        entity.load(
            mapOf(
                "config" to mapOf(
                    "activation_range" to 3.0, "deactivation_range" to 6.0,
                ),
            ),
        )
        assertEquals(entity.config.lootTable, "minecraft:chests/trial_chambers/reward")
        assertEquals(entity.config.activationRange, 3.0)
        assertEquals(entity.config.deactivationRange, 6.0)
        assertNull(entity.config.keyItem)
        entity.load(mapOf("config" to mapOf("activation_range" to 6.0, "deactivation_range" to 3.0)))
        assertEquals(entity.config.activationRange, 4.0)
        assertEquals(entity.config.deactivationRange, 4.5)
    }

    fun `66 vault server data`() {
        val session = session()
        val entity = VaultBlockEntity(session, BlockPosition(3, 64, 3), state("vault"))
        entity.serverData = VaultBlockEntity.ServerData(LinkedHashSet(), 100, emptyList())
        entity.totalEjectionsNeeded = 1
        val p1 = listOf(1, 2, 3, 4)
        val p2 = listOf(5, 6, 7, 8)
        entity.load(
            mapOf(
                "server_data" to mapOf(
                    "rewarded_players" to listOf(p2, p1, p2),
                    "state_updating_resumes_at" to 500L,
                    "items_to_eject" to emptyList<Any>(),
                ),
            ),
        )
        assertEquals(entity.serverData.rewardedPlayers.size, 2)
        assertEquals(entity.serverData.rewardedPlayers.first(), java.util.UUID((5L shl 32) or 6L, (7L shl 32) or 8L))
        assertEquals(entity.serverData.resumeAt, 500L)
        assertEquals(entity.totalEjectionsNeeded, 1)
    }

    private data class Hit(val type: ResourceLocation, val position: Vec3d, val velocity: MVec3d, val data: ParticleData)

    private class Probe : AbstractParticleRenderer {
        override val random = Random()
        val hits = mutableListOf<Hit>()

        override fun add(particle: Particle) = Unit

        override fun removeAll() {
            hits.clear()
        }

        override fun spawn(
            session: PlaySession,
            type: ParticleType,
            position: Vec3d,
            velocity: MVec3d,
            data: ParticleData,
            configure: ((Particle) -> Unit)?,
        ): Particle? {
            hits += Hit(type.identifier, position, velocity, data)
            return null
        }
    }

    private class Audio : AbstractAudioPlayer {
        val played = mutableListOf<Triple<ResourceLocation, Float, Float>>()

        override fun play(
            sound: ResourceLocation,
            position: Vec3d?,
            volume: Float,
            pitch: Float,
            category: SoundCategories,
            seed: Long?,
        ) {
            played += Triple(sound, volume, pitch)
        }

        override fun stopAll() = Unit

        override fun stop(sound: ResourceLocation) = Unit
    }

    private fun PlaySession.bind(type: ResourceLocation, name: String, vararg values: RegistryItem) {
        val tag = Tag(values.toSet())
        val list = TagList(mapOf(minecraft(name) to tag))
        tags = TagManager(mapOf(type to list))
    }

    private fun PlaySession.particle(name: String) {
        registries.particleType.add(null, ParticleType(minecraft(name)))
    }

    fun `audit vault and gateway effects`() {
        val session = session()
        session.particle("vault_connection")
        val vaultPos = BlockPosition(3, 64, 3)
        val probe = Probe()
        session.world.particle = probe
        val audio = Audio()
        session.world.audio = audio
        val uuid = UUID.randomUUID()
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(3.5, 64.0, 3.5))
        session.world.entities.add(1, uuid, player)
        val stone = session.registries.item["minecraft:stone"]!!
        val vault = VaultBlockEntity(session, vaultPos, state("vault"))
        vault.shared = VaultBlockEntity.Shared(ItemStack(stone), linkedSetOf(uuid), 4.5)
        session.world.updateTime(20)
        session.world::random.forceSet(object : Random() {
            override fun nextFloat() = 0.01f
        })
        vault.tick()
        assertTrue(probe.hits.any { it.type == minecraft("vault_connection") && it.position == Vec3d(3.5, 65.75, 3.0) })
        assertTrue(audio.played.any { it.first == minecraft("block.vault.ambient") })
        val gatewayPos = BlockPosition(0, 64, 0)
        session.block(gatewayPos, state("end_gateway"))
        probe.hits.clear()
        BlockEmitters.emit(AmbientEmit(session, gatewayPos, state("end_gateway"), Random()))
        assertNotNull(session.world.getBlockEntityOrNull(gatewayPos))
        assertEquals(probe.hits.map { it.type }, List(6) { minecraft("portal") })
    }

    fun `audit sulfur effects`() {
        val session = session()
        val position = BlockPosition(3, 10, 3)
        session.block(position, state("water").withProperties(FluidBlock.LEVEL to 1))
        var entity = PotentSulfurBlockEntity(session, position, state("potent_sulfur"))
        assertEquals(entity.source()?.y, 11)
        session.block(position.up(1), state("water"))
        val probe = Probe()
        session.world.particle = probe
        val audio = Audio()
        session.world.audio = audio
        session.particle("noxious_gas_cloud")
        session.particle("geyser")
        val prop = NamedProperty("potent_sulfur_state", listOf("dry", "wet", "dormant", "erupting", "continuous"))
        val wet = testState("potent_sulfur", prop to "wet")
        entity = PotentSulfurBlockEntity(session, position, wet)
        session.world.updateTime(20)
        entity.tick()
        assertTrue(probe.hits.any { it.type == minecraft("noxious_gas_cloud") })
        probe.hits.clear()
        audio.played.clear()
        val erupting = testState("potent_sulfur", prop to "erupting")
        entity = PotentSulfurBlockEntity(session, position, erupting)
        session.world.updateTime(0)
        entity.setBlockActionData(1, 0)
        session.world.updateTime(40)
        val sulfurPlayer = createPlayer(session)
        sulfurPlayer.forceTeleport(Vec3d(3.5, 12.3, 3.5))
        val remote = RemotePlayerEntity(session, IT.REGISTRIES.entityType[PlayerEntity]!!, EntityData(session), Vec3d(3.5, 12.3, 3.5), EntityRotation.EMPTY, PlayerAdditional("Dummy")).apply {
            init()
            session.world.entities.add(null, UUID.randomUUID(), this)
            physics.fallDistance = 3.0f
        }
        entity.tick()
        assertEquals(remote.physics.velocity.y, 0.0)
        assertEquals(remote.physics.fallDistance, 1.0f)
        val geyser = probe.hits.firstOrNull { it.type == minecraft("geyser") }
        assertNotNull(geyser)
        assertEquals((geyser!!.data as CodecParticleData).values["water_blocks"], 1)
        assertEquals(audio.played.last().first, minecraft("block.potent_sulfur.geyser_eruption_active"))
        assertEquals(sulfurPlayer.physics.velocity.y, 0.2f.toDouble())
    }

    fun `audit jukebox events and condition`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        val above = position.plusY()
        session.block(position, state("jukebox").withProperties(BlockProperties.JUKEBOX_HAS_RECORD to true))
        val jukebox = session.world.getBlockEntity(position) as JukeboxBlockEntity
        session.registries.jukeboxSong.add(7, JukeboxSong(minecraft("cat"), minecraft("music_disc.cat"), ChatComponent.of("cat"), 5.0f, 1))
        jukebox.load(mapOf("RecordItem" to disc("minecraft:cat", 5.0f), "ticks_since_song_started" to 50L))
        session.world.records[position] = SoundInstance.record(minecraft("music_disc.cat"), position)
        jukebox.load(mapOf("RecordItem" to disc("minecraft:blocks", 5.0f)))
        assertTrue(session.world.records.isEmpty())
        jukebox.load(mapOf("RecordItem" to disc("minecraft:cat", 5.0f)))
        session.block(above, singleChest)
        val chest = session.world.getBlockEntity(above) as ContainerBlockEntity
        chest.load(mapOf("Items" to listOf(disc("minecraft:cat", 5.0f))))
        jukebox.tick()
        assertNull(jukebox.song)
        session.bind(MinecraftTagTypes.BLOCK, "jukebox_containers", singleChest.block)
        val comparator = above + Directions.SOUTH
        session.block(comparator, state("comparator"))
        jukebox.tick()
        assertEquals(jukebox.song?.id, minecraft("cat"))
        assertEquals(session.world.records[position]?.sound, minecraft("music_disc.cat"))
        assertNull(session.world[comparator])
    }

    fun `an inline song in the playlist keeps its duration and plays no sound`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        val above = position.plusY()
        session.block(position, state("jukebox").withProperties(BlockProperties.JUKEBOX_HAS_RECORD to true))
        session.block(above, singleChest)
        session.bind(MinecraftTagTypes.BLOCK, "jukebox_containers", singleChest.block)
        session.registries.jukeboxSong.add(0, JukeboxSong(minecraft("cat"), minecraft("music_disc.cat"), ChatComponent.of("cat"), 5.0f, 1))
        val theme = mapOf("sound_event" to mapOf("sound_id" to "lb:theme"), "description" to "Theme", "length_in_seconds" to 0.125f, "comparator_output" to 9)
        val interlude = mapOf("sound_event" to "lb:interlude", "description" to "Interlude", "length_in_seconds" to 0.25f, "comparator_output" to 4)
        fun inlineDisc(song: Map<String, Any>, slot: Int) = mapOf("Slot" to slot.toByte(), "id" to "minecraft:music_disc_cat", "count" to 1, "components" to mapOf("minecraft:jukebox_playable" to song))
        val chest = session.world.getBlockEntity(above) as ContainerBlockEntity
        chest.load(mapOf("Items" to listOf(inlineDisc(interlude, 0), mapOf("Slot" to 1.toByte(), "id" to "minecraft:music_disc_cat", "count" to 1))))
        val jukebox = session.world.getBlockEntity(position) as JukeboxBlockEntity
        jukebox.load(mapOf("RecordItem" to inlineDisc(theme, 0), "ticks_since_song_started" to 2L))
        assertNull(jukebox.song?.id)
        assertEquals(jukebox.song?.lengthTicks, 3)
        assertEquals(jukebox.elapsed, 2L)
        assertEquals(JukeboxSong.comparatorOutput(jukebox.item!!, session.registries), 9)
        repeat(21) { jukebox.tick() }
        assertEquals(jukebox.elapsed, 23L)
        assertNotNull(jukebox.song)
        assertTrue(session.world.records.isEmpty())

        jukebox.tick()
        assertNull(jukebox.song?.id)
        assertEquals(jukebox.song?.lengthTicks, 5)
        assertEquals(jukebox.elapsed, 0L)
        assertEquals(jukebox.playlistPosition, 0)
        assertTrue(session.world.records.isEmpty())
        assertEquals(jukebox.item?.components?.get(minecraft("jukebox_playable")), interlude)
        assertEquals(chest.items[0]?.components?.get(minecraft("jukebox_playable")), theme)
        assertEquals(JukeboxSong.comparatorOutput(jukebox.item!!, session.registries), 4)
        assertEquals(JukeboxSong.comparatorOutput(chest.items[0]!!, session.registries), 9)
        repeat(25) { jukebox.tick() }
        assertEquals(jukebox.elapsed, 25L)
        assertTrue(session.world.records.isEmpty())

        jukebox.tick()
        assertEquals(jukebox.song?.id, minecraft("cat"))
        assertEquals(jukebox.playlistPosition, 1)
        assertEquals(session.world.records[position]?.sound, minecraft("music_disc.cat"))
        assertEquals(JukeboxSong.comparatorOutput(jukebox.item!!, session.registries), 1)
    }

    fun `a jukebox song carried inline is read from both component forms`() {
        val session = session()
        val output = mapOf("sound_event" to "lb:theme", "description" to "Theme", "length_in_seconds" to 0.125f, "comparator_output" to 9)
        val wire = Codecs.IdOr(-1, mapOf("sound_event" to Codecs.IdOr(-1, mapOf("sound_id" to "lb:theme")), "description" to "Theme", "duration" to 0.125f, "output" to 9))
        assertEquals(JukeboxSong.inline(output), JukeboxSong.Inline(0.125f, 9))
        assertEquals(JukeboxSong.inline(wire), JukeboxSong.Inline(0.125f, 9))
        assertNull(JukeboxSong.inline(mapOf("song" to "minecraft:cat", "length_in_seconds" to 5.0f)))
        assertNull(JukeboxSong.inline(Codecs.IdOr<Any>(3, null)))
        assertNull(JukeboxSong.inline("minecraft:cat"))
        val disc = ItemStack(session.registries.item[minecraft("music_disc_cat")]!!, components = ItemComponents(mapOf(minecraft("jukebox_playable") to output), emptySet(), dataForm = true))
        assertEquals(JukeboxSong.comparatorOutput(disc, session.registries), 9)
    }

    fun `audit conduit frames and target`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        session.bind(MinecraftTagTypes.BLOCK, "conduit_effect_block", state("stone").block)
        for (dx in -1..1) {
            for (dy in -1..1) {
                for (dz in -1..1) {
                    if (dx != 0 || dy != 0 || dz != 0) {
                        session.block(BlockPosition(position.x + dx, position.y + dy, position.z + dz), state("water"))
                    }
                }
            }
        }
        session.block(BlockPosition(position.x + 1, position.y + 1, position.z + 1), state("bubble_column"))
        for (dx in -2..2) {
            for (dy in -2..2) {
                for (dz in -2..2) {
                    val matches = (dx == 0 && (abs(dy) == 2 || abs(dz) == 2)) ||
                        (dy == 0 && (abs(dx) == 2 || abs(dz) == 2)) ||
                        (dz == 0 && (abs(dx) == 2 || abs(dy) == 2))
                    if (matches) {
                        session.block(BlockPosition(position.x + dx, position.y + dy, position.z + dz), state("stone"))
                    }
                }
            }
        }
        session.block(position, state("conduit").withProperties(BlockProperties.WATERLOGGED to true))
        val entity = session.world.getBlockEntity(position) as ConduitBlockEntity
        val probe = Probe()
        session.world.particle = probe
        val uuid = UUID.randomUUID()
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(10.5, 70.0, 10.5))
        session.world.entities.add(2, uuid, player)
        entity.load(mapOf("Target" to intArrayOf(
            (uuid.mostSignificantBits ushr 32).toInt(),
            uuid.mostSignificantBits.toInt(),
            (uuid.leastSignificantBits ushr 32).toInt(),
            uuid.leastSignificantBits.toInt(),
        )))
        assertEquals(entity.target, uuid)
        session.world.updateTime(0)
        session.world::random.forceSet(object : Random() {
            override fun nextInt(bound: Int) = 0
            override fun nextFloat() = 0.5f
        })
        entity.tick()
        val u = (SineTable.sin((36 * 0.1f).toDouble()) / 2.0f + 0.5f).toDouble()
        assertEquals(probe.hits.count { it.type == minecraft("nautilus") }, 43)
        assertEquals(probe.hits.first().position.y, 64.0 + 1.5 + (u * u + u) * 0.3f.toDouble())
        assertEquals(probe.hits.last().position, Vec3d(player.physics.position.x, player.physics.eyeY, player.physics.position.z))
    }

    fun `audit shulker bell and trial effects`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        session.block(position, state("shulker_box"))
        val shulker = session.world.getBlockEntity(position) as ShulkerBoxBlockEntity
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(3.5, 65.0, 3.5))
        var updates = 0
        session.world.neighborShapeUpdater = { _, _, _, _, _, _ -> updates++ }
        shulker.setBlockActionData(1, 1)
        shulker.tick()
        assertEquals(updates, 6)
        assertEquals(player.physics.position.y, 65.0 + 0.1f.toDouble() + 0.01, 1.0E-9)
        val bell = BellBlockEntity(session(), BlockPosition(0, 0, 0), state("bell"))
        val bellSession = bell.session
        val bellPlayer = createPlayer(bellSession)
        bellSession.bind(MinecraftTagTypes.ENTITY_TYPE, "raiders", bellPlayer.type)
        bellPlayer.forceTeleport(Vec3d(31.9, 30.0, 0.5))
        bell.setBlockActionData(1, Directions.NORTH.ordinal)
        repeat(5) { bell.tick() }
        assertFalse(bell.resonating)
        bellPlayer.forceTeleport(Vec3d(0.5, 30.0, 0.5))
        bell.tick()
        assertTrue(bell.resonating)
        val trialSession = session()
        val trialAudio = Audio()
        trialSession.world.audio = trialAudio
        trialSession.world::random.forceSet(object : Random() {
            override fun nextFloat() = 0.01f
        })
        val trialState = testState("trial_spawner", BlockProperties.TRIAL_SPAWNER_STATE to TrialSpawnerStates.WAITING_FOR_PLAYERS)
        TrialSpawnerBlockEntity(trialSession, position, trialState).tick()
        assertTrue(trialAudio.played.any { it.first == minecraft("block.trial_spawner.ambient") })
    }

    fun `audit spawner range and test instance data`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        val spawnData = mapOf("entity" to mapOf("id" to "minecraft:zombie"))
        val spawner = MobSpawnerBlockEntity(session, position, state("spawner"))
        spawner.load(mapOf("RequiredPlayerRange" to (-1).toShort(), "SpawnData" to spawnData))
        spawner.prepareRender()
        spawner.tick()
        assertEquals(spawner.delay, 20)
        val boundary = MobSpawnerBlockEntity(session, position, state("spawner"))
        boundary.load(mapOf("RequiredPlayerRange" to 16.toShort(), "SpawnData" to spawnData))
        boundary.prepareRender()
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(position.x + 0.5 + 16.0, position.y + 0.5, position.z + 0.5))
        boundary.tick()
        assertEquals(boundary.delay, 20)
        player.forceTeleport(Vec3d(position.x + 0.5 + 15.9, position.y + 0.5, position.z + 0.5))
        boundary.tick()
        assertEquals(boundary.delay, 19)
        val instancePos = BlockPosition(4, 64, 3)
        session.block(instancePos, state("test_instance_block"))
        val instance = session.world.getBlockEntity(instancePos) as TestInstanceBlockBlockEntity
        instance.load(mapOf("data" to mapOf(
            "size" to intArrayOf(2, 3, 4),
            "rotation" to "clockwise_90",
            "ignore_entities" to 1,
            "status" to "running",
        )))
        val comparator = instancePos + Directions.SOUTH
        session.block(comparator, state("comparator"))
        instance.load(mapOf("data" to mapOf(
            "size" to intArrayOf(9, 9, 9),
            "rotation" to "none",
            "ignore_entities" to 0,
        )))
        assertEquals(instance.size.toList(), listOf(2, 3, 4))
        assertEquals(instance.rotation, TestInstanceBlockBlockEntity.Rotation.CLOCKWISE_90)
        assertTrue(instance.ignoreEntities)
        assertEquals(instance.status, TestInstanceBlockBlockEntity.Status.RUNNING)
        assertNotNull(session.world[comparator])
    }

    fun `audit beams chunks lookups damp pot and nbt`() {
        val beam = BlockEntityRenderLogic.gatewayBeam(50, 0, 0f, 30_000_000)!!
        val amount = SineTable.sin((0.25f * Math.PI.toFloat()).toDouble())
        assertEquals(beam.amount, amount)
        assertEquals(beam.height, Math.floor(amount.toDouble() * 30_000_000).toInt())
        val session = session()
        val position = BlockPosition(3, 64, 3)
        session.block(position, state("jukebox"))
        session.world.getBlockEntity(position)
        val hivePos = BlockPosition(4, 64, 3)
        session.block(hivePos, state("beehive"))
        assertEquals(ShapeUpdates.WorldLevel(session.world).flowerless(hivePos), 0)
        assertTrue(session.world.getBlockEntityOrNull(hivePos) is BeehiveBlockEntity)
        val chestPos = BlockPosition(5, 64, 3)
        session.block(chestPos, state("chest"))
        assertTrue(BlockPlacement.WorldLevel(session.world).hasContainer(chestPos))
        assertTrue(session.world.getBlockEntityOrNull(chestPos) is ContainerBlockEntity)
        val beaconSession = session()
        val beaconPos = BlockPosition(1, 0, 1)
        beaconSession.block(beaconPos, state("beacon"))
        val slabProp = state("oak_slab").properties.keys.first { it.name == "type" }
        beaconSession.block(beaconPos.up(1), state("oak_slab").withProperties(slabProp to Halves.DOUBLE))
        val beacon = beaconSession.world.getBlockEntity(beaconPos) as BeaconBlockEntity
        beacon.tick()
        assertTrue(beacon.published.isEmpty())
        val pot = DecoratedPotBlockEntity(session, BlockPosition.EMPTY, state("decorated_pot"))
        session.registries.putSynced(minecraft("decorated_pot_pattern"), listOf(minecraft("skull") to mapOf("asset_id" to "minecraft:skull_pottery_pattern"), minecraft("bare") to null))
        pot.load(mapOf("sherds" to mapOf(
            "back" to mapOf(
                "id" to "minecraft:brick",
                "components" to mapOf("minecraft:provides_pottery_pattern" to "minecraft:skull"),
            ),
            "front" to mapOf(
                "id" to "minecraft:angler_pottery_sherd",
                "components" to mapOf("!minecraft:provides_pottery_pattern" to emptyMap<String, Any>()),
            ),
        )))
        assertEquals(pot.side("back"), "minecraft:skull_pottery_pattern")
        assertNull(pot.side("front"))
        pot.load(mapOf("sherds" to mapOf("back" to mapOf("id" to "minecraft:brick", "components" to mapOf("minecraft:provides_pottery_pattern" to mapOf("asset_id" to "pack:ship"))))))
        assertEquals(pot.side("back"), "pack:ship")
        pot.load(mapOf("sherds" to mapOf("back" to mapOf("id" to "minecraft:brick", "components" to mapOf("minecraft:provides_pottery_pattern" to "minecraft:bare")))))
        assertEquals(pot.side("back"), "minecraft:missingno")
        val hive = BeehiveBlockEntity(session, BlockPosition.EMPTY, state("beehive"))
        hive.occupy(listOf(mapOf(
            "entity_data" to mapOf("flower_pos" to intArrayOf(1, 2, 3)),
            "ticks_in_hive" to 5,
        )))
        assertTrue(hive.bees[0].entityData!!.containsKey("flower_pos"))
        assertEquals(BlockEntityNbt.run { mapOf<String, Any>("v" to 0x1_0000_0005L).int("v", 0) }, 5)
        assertEquals(BlockEntityNbt.run { mapOf<String, Any>("v" to 1.9f).int("v", 0) }, 1)
        val stack = BlockEntityNbt.itemStack(session, mapOf(
            "id" to "minecraft:stick",
            "components" to mapOf<String, Any?>("minecraft:damage" to null),
        ))
        assertTrue(minecraft("damage") in stack!!.components.removed)
        val skull = SkullBlockEntity(session, BlockPosition.EMPTY, state("dragon_head").withProperties(BlockProperties.POWERED to true))
        skull.tick()
        skull.tick()
        skull.load(emptyMap())
        assertEquals(skull.animationTime, 2)
        session.world.records[position] = SoundInstance.record(minecraft("music_disc.cat"), position)
        session.world.chunks.unload(position.chunkPosition)
        assertTrue(session.world.records.isEmpty())
    }

    fun `audit piston finish`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        session.features = setOf(minecraft("vanilla"), minecraft("redstone_experiments"))
        var draw = -1
        session.world::random.forceSet(object : Random() {
            override fun nextInt(bound: Int): Int {
                draw = bound
                return 0
            }
        })
        val entity = session.moving(position, state("comparator"), Directions.EAST, source = false)
        entity.finishNow()
        assertEquals(draw, 48)
        assertNull(session.world[position])
    }

    fun `7 copper keep reads the synced tags`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        session.block(position, testState("exposed_copper_chest"))
        val entity = session.world.getBlockEntity(position)
        session.block(position, testState("weathered_copper_chest"))
        assertNotSame(session.world.getBlockEntity(position), entity)
        session.bind(MinecraftTagTypes.BLOCK, "copper_chests", testState("chest").block)
        session.block(position, testState("chest"))
        val chest = session.world.getBlockEntity(position)
        session.block(position, testState("copper_chest"))
        assertSame(session.world.getBlockEntity(position), chest)
    }

    fun `block entities tick without a complete chunk neighbourhood`() {
        val session = session(1)
        val position = BlockPosition(16 + 3, 64, 3)
        session.block(position, state("chest"))
        val chest = session.world.getBlockEntity(position) as ChestBlockEntity
        chest.setBlockActionData(1, 1)
        assertFalse(session.world.chunks[position.chunkPosition]!!.neighbours.complete)
        session.world.chunks.tick()
        assertEquals(chest.openness, 0.1f)
    }

    fun `brushable hit direction keeps the remainder sign of a byte`() {
        val entity = BrushableBlockEntity(session(), BlockPosition.EMPTY, state("suspicious_sand"))
        for (value in listOf<Number>((-1).toByte(), (-7).toByte(), 255, 7)) {
            entity.load(mapOf("hit_direction" to value))
            assertEquals(entity.hitDirection, Directions.UP, "$value")
        }
        entity.load(mapOf("hit_direction" to (-4).toByte()))
        assertEquals(entity.hitDirection, Directions.WEST)
    }

    fun `brushable hit direction floors and saturates a fraction`() {
        val entity = BrushableBlockEntity(session(), BlockPosition.EMPTY, state("suspicious_sand"))
        for ((value, direction) in listOf(-0.5 to Directions.UP, 2.9f to Directions.NORTH, 1000.0 to Directions.UP, -1000.0f to Directions.NORTH, Double.NaN to Directions.DOWN)) {
            entity.load(mapOf("hit_direction" to value))
            assertEquals(entity.hitDirection, direction, "$value")
        }
        entity.load(mapOf("hit_direction" to "1"))
        assertNull(entity.hitDirection)
    }

    private fun eruptingSulfur(session: PlaySession, position: BlockPosition): PotentSulfurBlockEntity {
        val prop = NamedProperty("potent_sulfur_state", listOf("dry", "wet", "dormant", "erupting", "continuous"))
        val entity = PotentSulfurBlockEntity(session, position, testState("potent_sulfur", prop to "erupting"))
        session.world.updateTime(0)
        entity.setBlockActionData(1, 0)
        return entity
    }

    fun `37 sulfur launch box with h 0 starts at the sulfur and needs a source`() {
        val session = session()
        val position = BlockPosition(3, 10, 3)
        val entity = eruptingSulfur(session, position)
        assertEquals(entity.source(), PotentSulfurBlockEntity.Source(11, 0))
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(3.5, 9.0, 3.5))
        entity.tick()
        assertEquals(player.physics.velocity.y, 0.2f.toDouble())

        val dry = session()
        for (offset in 1..5) dry.block(position.up(offset), state("water"))
        val noSource = eruptingSulfur(dry, position)
        assertNull(noSource.source())
        val other = createPlayer(dry)
        other.forceTeleport(Vec3d(3.5, 11.0, 3.5))
        noSource.tick()
        assertEquals(other.physics.velocity.y, 0.0)
    }

    fun `16 bell keeps its nearby list between rings`() {
        val session = session()
        val bell = BellBlockEntity(session, BlockPosition(0, 0, 0), state("bell"))
        val raider = createPlayer(session)
        session.bind(MinecraftTagTypes.ENTITY_TYPE, "raiders", raider.type)
        raider.forceTeleport(Vec3d(200.0, 0.0, 0.5))
        session.world.updateTime(0)
        bell.setBlockActionData(1, Directions.NORTH.ordinal)
        raider.forceTeleport(Vec3d(0.5, 0.0, 0.5))
        session.world.updateTime(100)
        repeat(5) { bell.tick() }
        assertFalse(bell.resonating)
        bell.setBlockActionData(1, Directions.NORTH.ordinal)
        repeat(5) { bell.tick() }
        assertTrue(bell.resonating)
    }

    fun `test block and test instance names are case sensitive`() {
        val session = session()
        val test = TestBlockBlockEntity(session, BlockPosition.EMPTY, state("test_block"))
        test.load(mapOf("mode" to "LOG"))
        assertEquals(test.mode, TestBlockBlockEntity.Mode.FAIL)
        val instance = TestInstanceBlockBlockEntity(session, BlockPosition.EMPTY, state("test_instance_block"))
        instance.load(mapOf("data" to mapOf("size" to intArrayOf(1, 2, 3), "rotation" to "NONE", "ignore_entities" to 0, "status" to "cleared")))
        assertEquals(instance.size.toList(), listOf(0, 0, 0))
        instance.load(mapOf("data" to mapOf("size" to intArrayOf(1, 2, 3), "rotation" to "none", "ignore_entities" to 0, "status" to "Running")))
        assertEquals(instance.size.toList(), listOf(0, 0, 0))
        instance.load(mapOf("data" to mapOf("size" to intArrayOf(1, 2, 3), "rotation" to "none", "ignore_entities" to 0, "status" to "running")))
        assertEquals(instance.size.toList(), listOf(1, 2, 3))
    }

    fun `int array fields reject lists and item counts outside 1 to 99 fail`() {
        val session = session()
        val campfire = CampfireBlockEntity(session, BlockPosition.EMPTY, state("campfire"))
        campfire.load(mapOf("CookingTimes" to listOf(5, 6)))
        assertEquals(campfire.cookingTimes.toList(), listOf(0, 0, 0, 0))
        val stick = mapOf("id" to "minecraft:stick")
        assertNull(BlockEntityNbt.itemStack(session, stick + ("count" to 0)))
        assertNull(BlockEntityNbt.itemStack(session, stick + ("count" to 100)))
        assertEquals(BlockEntityNbt.itemStack(session, stick + ("count" to 99))?.count, 99)
    }

    fun `command block editor done leaves the local command`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        session.block(position, state("command_block"))
        val entity = session.world.getBlockEntity(position) as CommandBlockEntity
        entity.load(mapOf("Command" to "say a"))
        val editor = CommandBlockEditor.open(session, entity)
        editor.command = "say b"
        editor.done()
        assertEquals(entity.command, "say a")
    }

    fun `jigsaw ids and joint decode or take their defaults`() {
        val session = session()
        val jigsaw = JigsawBlockEntity(session, BlockPosition.EMPTY, testState("jigsaw", BlockProperties.ORIENTATION to org.libreblock.data.registries.blocks.properties.Orientations.NORTH_UP))
        jigsaw.load(mapOf("name" to "foo", "target" to "Bad Id", "pool" to 3, "joint" to "ROLLABLE"))
        assertEquals(jigsaw.name, "minecraft:foo")
        assertEquals(jigsaw.target, "minecraft:empty")
        assertEquals(jigsaw.pool, "minecraft:empty")
        assertEquals(jigsaw.joint, "aligned")
    }

    fun `63 67 a finished song advances the playlist in the same step`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        val above = position.plusY()
        session.block(position, state("jukebox").withProperties(BlockProperties.JUKEBOX_HAS_RECORD to true))
        session.block(above, singleChest)
        session.bind(MinecraftTagTypes.BLOCK, "jukebox_containers", singleChest.block)
        val chest = session.world.getBlockEntity(above) as ContainerBlockEntity
        chest.load(mapOf("Items" to listOf(disc("minecraft:blocks", 5.0f))))
        val jukebox = session.world.getBlockEntity(position) as JukeboxBlockEntity
        jukebox.load(mapOf("RecordItem" to disc("minecraft:cat", 5.0f), "ticks_since_song_started" to 119L))
        val comparator = position + Directions.NORTH
        val upper = above + Directions.SOUTH
        session.block(comparator, state("comparator"))
        session.block(upper, state("comparator"))
        jukebox.tick()
        assertEquals(jukebox.song?.id, minecraft("cat"))
        jukebox.tick()
        assertEquals(jukebox.song?.id, minecraft("blocks"))
        assertEquals(jukebox.elapsed, 0L)
        assertEquals(jukebox.playlistPosition, 0)
        assertNotNull(chest.items[0])
        assertNull(session.world[comparator])
        assertNull(session.world[upper])
    }

    /** The tag decides, not the container above. */
    fun `a barrel above does not continue the playlist, a waxed copper chest does`() {
        for ((block, plays) in listOf(state("barrel") to false, testState("waxed_copper_chest", BlockProperties.CHEST_TYPE to ChestTypes.SINGLE) to true)) {
            val session = session()
            val position = BlockPosition(3, 64, 3)
            val above = position.plusY()
            session.block(position, state("jukebox").withProperties(BlockProperties.JUKEBOX_HAS_RECORD to true))
            session.block(above, block)
            session.bind(MinecraftTagTypes.BLOCK, "jukebox_containers", state("chest").block, *listOfNotNull(block.block.takeIf { plays }).toTypedArray())
            val container = session.world.getBlockEntity(above) as ContainerBlockEntity
            container.load(mapOf("Items" to listOf(disc("minecraft:blocks", 5.0f))))
            val jukebox = session.world.getBlockEntity(position) as JukeboxBlockEntity
            jukebox.load(mapOf("RecordItem" to disc("minecraft:cat", 5.0f), "ticks_since_song_started" to 119L))
            val comparator = position + Directions.NORTH
            val upper = above + Directions.SOUTH
            session.block(comparator, state("comparator"))
            session.block(upper, state("comparator"))
            val disc = jukebox.item
            val stored = container.items[0]
            repeat(2) { jukebox.tick() }
            assertEquals(jukebox.song?.id, if (plays) minecraft("blocks") else null)
            assertEquals(jukebox.item, if (plays) stored else disc)
            assertEquals(container.items[0], if (plays) disc else stored)
            assertNull(session.world[comparator])
            assertEquals(session.world[upper] == null, plays)
            repeat(3) { jukebox.tick() }
            assertEquals(jukebox.elapsed, if (plays) 3L else 0L)
        }
    }

    fun `names and test errors that do not decode are absent`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        for (invalid in listOf(mapOf("selector" to "@p extra"), mapOf("text" to "x", "color" to "not a color"), listOf("a", 5), 5)) {
            val table = EnchantingTableBlockEntity(session, position, state("enchanting_table"))
            val skull = SkullBlockEntity(session, position, state("player_head"))
            val chest = ChestBlockEntity(session, position, singleChest)
            for (name in listOf("name", invalid)) {
                table.load(mapOf("CustomName" to name))
                skull.load(mapOf("custom_name" to name, "note_block_sound" to "lb:sound"))
                chest.load(mapOf("CustomName" to name))
                assertEquals(listOf(table.customName, skull.customName, chest.customName).map { it?.message }, List(3) { name as? String }, "$name")
                assertEquals(skull.noteBlockSound, "lb:sound")
            }
            val instance = TestInstanceBlockBlockEntity(session, position, state("test_instance_block"))
            instance.load(mapOf("errors" to listOf(mapOf("pos" to intArrayOf(1, 2, 3), "text" to invalid), mapOf("pos" to intArrayOf(4, 5, 6), "text" to "error"))))
            assertEquals(instance.errors.map { it.text?.message }, listOf(null, "error"), "$invalid")
        }
    }

    fun `the playlist condition refuses any double chest-type block above`() {
        for ((block, type) in listOf("trapped_chest" to ChestTypes.LEFT, "chest" to ChestTypes.RIGHT, "trapped_chest" to ChestTypes.SINGLE)) {
            val session = session()
            val position = BlockPosition(3, 64, 3)
            val above = position.plusY()
            session.block(position, state("jukebox").withProperties(BlockProperties.JUKEBOX_HAS_RECORD to true))
            session.block(above, state(block).withProperties(BlockProperties.CHEST_TYPE to type))
            session.bind(MinecraftTagTypes.BLOCK, "jukebox_containers", state(block).block)
            (session.world.getBlockEntity(above) as ContainerBlockEntity).load(mapOf("Items" to listOf(disc("minecraft:blocks", 5.0f))))
            val jukebox = session.world.getBlockEntity(position) as JukeboxBlockEntity
            jukebox.load(mapOf("RecordItem" to disc("minecraft:cat", 5.0f)))
            jukebox.tick()
            assertEquals(jukebox.song?.id, if (type == ChestTypes.SINGLE) minecraft("blocks") else null, "$block $type")
        }
    }

    fun `a structure name that is not a valid identifier loads empty`() {
        val session = session()
        val position = BlockPosition(3, 64, 3)
        session.block(position, state("structure_block"))
        val entity = session.world.getBlockEntity(position) as StructureBlockEntity
        for ((name, expected) in listOf("foo" to "minecraft:foo", "lb:a/b" to "lb:a/b", "Foo" to "", "a b" to "", "Lb:foo" to "", "" to "")) {
            entity.load(mapOf("name" to name))
            assertEquals(entity.name, expected, name)
        }
    }

    fun `test instance data with an invalid test id does not decode and errors need three coordinates`() {
        val session = session()
        val position = BlockPosition(4, 64, 3)
        session.block(position, state("test_instance_block"))
        val instance = session.world.getBlockEntity(position) as TestInstanceBlockBlockEntity
        val data = mapOf("size" to intArrayOf(2, 3, 4), "rotation" to "none", "ignore_entities" to 0, "status" to "running")
        instance.load(mapOf("data" to data + ("test" to "minecraft:good")))
        val comparator = position + Directions.SOUTH
        session.block(comparator, state("comparator"))
        instance.load(mapOf("data" to data + mapOf("test" to "minecraft:Bad Id", "status" to "finished")))
        assertEquals(instance.test, "minecraft:good")
        assertEquals(instance.status, TestInstanceBlockBlockEntity.Status.RUNNING)
        assertNotNull(session.world[comparator])

        instance.load(mapOf("errors" to listOf(mapOf("pos" to intArrayOf(1, 2)), mapOf("pos" to intArrayOf(1, 2, 3)))))
        assertEquals(instance.errors.map { it.position.toList() }, listOf(listOf(1, 2, 3)))
    }

    private fun disc(song: String, length: Float): Map<String, Any> = mapOf(
        "id" to "minecraft:music_disc_cat",
        "count" to 1,
        "components" to mapOf("minecraft:jukebox_playable" to mapOf("id" to song, "length_in_seconds" to length)),
    )
}
