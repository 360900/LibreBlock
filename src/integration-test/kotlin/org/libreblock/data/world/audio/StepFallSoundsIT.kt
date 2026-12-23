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

package org.libreblock.data.world.audio

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.handler.entity.EntityCollisionHandler
import org.libreblock.data.registries.blocks.TestBlocks.TestBlock
import org.libreblock.data.SoundCategories
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.Thicknesses
import org.libreblock.data.registries.blocks.properties.VerticalDirections
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.bee.HoneyBlock
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.misc.event.world.LevelEventTestUtil
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.time.WorldTime
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.physics.parts.InsideBlocksPhysics.applyInsideBlocks
import org.libreblock.physics.parts.climbing.ClimbingPhysics
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.test.testGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

/** sound/step-fall test vectors. */
@Test(groups = ["sound"])
class StepFallSoundsIT {

    private class Draws(floats: List<Float> = emptyList(), ints: List<Int> = emptyList()) : Random() {
        private val floats = ArrayDeque(floats)
        private val ints = ArrayDeque(ints)
        val log = mutableListOf<String>()

        override fun nextFloat(): Float {
            log += "float"
            return floats.pollFirst() ?: 0.5f
        }

        override fun nextInt(bound: Int): Int {
            log += "int $bound"
            return (ints.pollFirst() ?: 1).coerceAtMost(bound - 1)
        }

        override fun nextLong(): Long {
            log += "long"
            return 7L
        }

        override fun nextDouble(): Double {
            log += "double"
            return 0.5
        }
    }

    private class Setup(val session: PlaySession, val audio: LevelEventTestUtil.Audio, val level: Draws) {
        val sounds get() = audio.played.map { it.sound.path }
    }

    private val sets = listOf("stone", "wool", "gravel", "grass", "snow", "lily_pad", "sand", "amethyst_block", "wood", "slime_block", "honey_block", "powder_snow", "pointed_dripstone", "ladder", "shelf_mushroom")

    private fun setup(floor: String? = "stone", y: Int = 63): Setup {
        val session = createSession(2)
        session.registries.parent = CreativeTestUtil.vanilla
        val (_, audio) = LevelEventTestUtil.setup(session)
        val level = Draws()
        LevelEventTestUtil.setRandom(session, level)
        LevelEventTestUtil.soundSets(session, *sets.map { it to mapOf("step_sound" to "minecraft:block.$it.step", "fall_sound" to "minecraft:block.$it.fall") }.toTypedArray())
        if (floor != null) session.world.fill(BlockPosition(-8, y, -8), BlockPosition(15, y, 15), session.state(floor))
        session.tags(
            ClimbingPhysics.TAG.path to listOf("ladder"),
            "inside_step_sound_blocks" to listOf("powder_snow", "lily_pad"),
            "combination_step_sound_blocks" to listOf("white_carpet", "snow"),
            "crystal_sound_blocks" to listOf("amethyst_block", "budding_amethyst"),
        )
        return Setup(session, audio, level)
    }

    private fun PlaySession.state(name: String): BlockState = registries.block[minecraft(name)]!!.states.default

    private fun PlaySession.tags(vararg blocks: Pair<String, List<String>>, immune: List<String> = emptyList()) {
        fun list(entries: Map<String, Set<RegistryItem>>) = TagList(entries.entries.associate { (name, values) -> minecraft(name) to Tag(values) })
        tags = TagManager(mapOf(
            MinecraftTagTypes.BLOCK to list(blocks.associate { (name, values) -> name to values.map { state(it).block }.toSet() }),
            MinecraftTagTypes.FLUID to list(mapOf("swimmable" to setOf(registries.fluid.water!!))),
            MinecraftTagTypes.ENTITY_TYPE to list(mapOf("fall_damage_immune" to immune.map { registries.entityType[minecraft(it)]!! }.toSet())),
        ))
    }

    private operator fun PlaySession.set(x: Int, y: Int, z: Int, state: BlockState?) {
        world[BlockPosition(x, y, z)] = state
    }

    private fun Setup.player(x: Double = 0.5, y: Double = 64.0, z: Double = 0.5, onGround: Boolean = true, velocity: Vec3d = Vec3d(0.0, -0.0784, 0.0)): LocalPlayerEntity {
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(x, y, z))
        player.physics().velocity.put(velocity)
        player.physics().onGround = onGround
        player.physics().tickStart = player.physics.position
        player.healthCondition = player.healthCondition.copy(hunger = 20)
        player.random = Draws()
        return player
    }

    private val LocalPlayerEntity.steps get() = sounds.steps
    private val LocalPlayerEntity.draws get() = (random as Draws).log

    /** One move blocked downward, so the resolved movement is horizontal and the player on ground. */
    private fun LocalPlayerEntity.walk(x: Double = 0.5, z: Double = 0.0) = physics().move(Vec3d(x, -0.1, z))

    private fun <T : Entity> PlaySession.spawn(name: String, position: Vec3d): T {
        val entity = registries.entityType[minecraft(name)]!!.build(this, position, EntityRotation.EMPTY, EntityData(this), UUID.randomUUID())!!
        entity.init()
        world.entities.add(null, entity.uuid, entity)
        @Suppress("UNCHECKED_CAST")
        return entity as T
    }

    private fun Entity.set(name: String, value: Any?) {
        var registries: Registries? = session.registries
        while (registries != null) {
            registries.entityDataIndexMap.entries.firstOrNull { name in it.key.names }?.let { return data.set(it.value, value) }
            registries = registries.parent
        }
        throw NoSuchElementException(name)
    }

    private fun Entity.silent() = set("ENTITY_SILENT", true)

    private fun LevelEventTestUtil.Played.assert(sound: String, volume: Float, pitch: Float, position: Vec3d? = null) {
        assertEquals(this.sound, minecraft(sound))
        assertEquals(this.volume, volume, 1.0E-6f, "volume of $sound")
        assertEquals(this.pitch, pitch, 1.0E-6f, "pitch of $sound")
        assertEquals(category, SoundCategories.PLAYER)
        assertEquals(attenuation, SoundAttenuation.LINEAR)
        assertEquals(delay, 0)
        if (position != null) assertEquals(this.position, position)
    }


    fun `1 accumulator in single precision and steps on ticks 4, 7 and 11`() {
        val setup = setup()
        val player = setup.player()
        val expected = floatArrayOf(0.3f, 0.6f, 0.90000004f, 1.2f, 1.5f, 1.7999999f, 2.0999999f, 2.3999999f, 2.6999998f, 2.9999998f, 3.2999997f)
        val steps = ArrayList<Int>()
        for (tick in 1..11) {
            val before = setup.audio.played.size
            player.walk()
            assertEquals(player.steps.distance, expected[tick - 1], "tick $tick")
            if (setup.audio.played.size > before) steps += tick
        }
        assertEquals(steps, listOf(4, 7, 11))
        assertEquals(player.steps.threshold, 4.0f)
        setup.audio.played.first().assert("block.stone.step", 0.15f, 1.0f, Vec3d(2.5, 64.0, 0.5))
        assertEquals(setup.level.log, listOf("long", "long", "long"))
        assertTrue(player.draws.isEmpty())
    }

    fun `2 no step over air and an immediate step after landing`() {
        val setup = setup()
        val player = setup.player()
        player.walk()
        for (tick in 2..5) {
            player.forceTeleport(Vec3d(player.physics.position.x, 70.0, 0.5))
            player.physics().move(Vec3d(0.5, 0.0, 0.0))
            if (tick == 4) assertEquals(player.steps.distance, 1.2f)
        }
        assertTrue(setup.sounds.isEmpty())
        assertEquals(player.steps.threshold, 1.0f)
        player.forceTeleport(Vec3d(player.physics.position.x, 64.0, 0.5))
        player.walk()
        assertEquals(player.steps.distance, 1.7999999f)
        assertEquals(setup.sounds, listOf("block.stone.step"))
        assertEquals(player.steps.threshold, 2.0f)
    }

    fun `3 airborne over a block that does not qualify keeps the threshold`() {
        val setup = setup()
        setup.session[0, 64, 0] = setup.session.state("short_grass")
        val player = setup.player(x = 0.2, y = 64.6, onGround = false)
        player.steps.distance = 0.9f
        player.physics().move(Vec3d(0.3, -0.2, 0.0))
        assertEquals(player.steps.distance, 1.08f, 1.0E-6f)
        assertTrue(setup.sounds.isEmpty())
        assertEquals(player.steps.threshold, 1.0f)
    }

    fun `4 creative flight does not accumulate`() {
        val setup = setup()
        val player = setup.player(y = 70.0, onGround = false)
        player.abilities = player.abilities.copy(allowFly = true, flying = true)
        repeat(10) { player.physics().move(Vec3d(1.0, 0.0, 0.0)) }
        assertEquals(player.steps.distance, 0.0f)
        assertTrue(setup.sounds.isEmpty())
    }

    fun `5 shift on ground does not accumulate, in the air it does`() {
        val setup = setup()
        val player = setup.player()
        player.input = PlayerMovementInput(sneak = true)
        repeat(20) { player.walk(0.1) }
        assertEquals(player.steps.distance, 0.0f)
        player.forceTeleport(Vec3d(0.5, 70.0, 0.5))
        player.physics().onGround = false
        player.physics().move(Vec3d(0.5, 0.0, 0.0))
        assertEquals(player.steps.distance, 0.3f)
        assertTrue(setup.sounds.isEmpty())
    }

    fun `6 a climbable trigger block counts the 3D length`() {
        val setup = setup()
        setup.session[0, 64, 0] = setup.session.state("ladder")
        val player = setup.player(y = 64.1, onGround = false)
        player.physics().move(Vec3d(0.0, 0.2, 0.0))
        assertEquals(player.physics.position.y, 64.3, 1.0E-9)
        assertEquals(player.steps.distance, 0.120000005f)
    }

    fun `6 powder snow counts the 3D length without the tag`() {
        val setup = setup(null)
        setup.session[0, 64, 0] = setup.session.state("powder_snow")
        val player = setup.player(y = 64.1, onGround = false)
        player.physics().move(Vec3d(0.0, 0.2, 0.0))
        assertEquals(player.steps.distance, 0.120000005f)
    }

    fun `a passenger does not accumulate`() {
        val setup = setup()
        val player = setup.player()
        player.attachment.vehicle = setup.session.spawn("pig", Vec3d(0.5, 64.0, 0.5))
        repeat(4) { player.walk() }
        assertEquals(player.steps.distance, 0.0f)
        assertTrue(setup.sounds.isEmpty())
    }

    fun `a new sound state of the player restarts the accumulator`() {
        val setup = setup()
        val player = setup.player()
        repeat(4) { player.walk() }
        player.sounds = PlayerSounds(player)
        assertEquals(player.steps.distance, 0.0f)
        assertEquals(player.steps.threshold, 1.0f)
    }

    private fun Setup.stepping(y: Double): LocalPlayerEntity {
        val player = player(y = y)
        player.steps.distance = 0.9f
        player.walk()
        assertEquals(player.physics.position.y, y)
        assertTrue(player.physics.onGround)
        return player
    }

    fun `7 carpet step and muffled step of the block below`() {
        val setup = setup("dirt")
        LevelEventTestUtil.soundSets(setup.session, "wool" to mapOf("step_sound" to "minecraft:block.wool.step", "volume" to 2.0f, "pitch" to 1.5f), "gravel" to mapOf("step_sound" to "minecraft:block.gravel.step", "volume" to 0.5f, "pitch" to 1.25f))
        setup.session.world.fill(BlockPosition(-8, 64, -8), BlockPosition(15, 64, 15), setup.session.state("white_carpet"))
        val player = setup.stepping(64.0625)
        assertEquals(setup.audio.played.size, 2)
        setup.audio.played[0].assert("block.wool.step", 0.15f * 2.0f, 1.5f, player.physics.position)
        setup.audio.played[1].assert("block.gravel.step", 0.05f * 0.5f, 0.8f * 1.25f, player.physics.position)
        assertEquals(setup.level.log, listOf("long", "long"))
    }

    private fun Setup.snow(layers: Int) = session.world.fill(BlockPosition(-8, 64, -8), BlockPosition(15, 64, 15), session.state("snow").withProperties(BlockProperties.SNOW_LAYERS to layers))

    fun `8 one snow layer on a grass block`() {
        val setup = setup("grass_block")
        setup.snow(1)
        setup.stepping(64.0)
        assertEquals(setup.audio.played.size, 2)
        setup.audio.played[0].assert("block.snow.step", 0.15f, 1.0f)
        setup.audio.played[1].assert("block.grass.step", 0.05f, 0.8f)
    }

    fun `9 two snow layers use the block below as the sound block`() {
        val setup = setup("grass_block")
        setup.snow(2)
        setup.stepping(64.125)
        assertEquals(setup.sounds, listOf("block.snow.step", "block.grass.step"))
        assertEquals(setup.audio.played[1].volume, 0.05f)
    }

    fun `10 three snow layers are the sound block themselves`() {
        val setup = setup("grass_block")
        setup.snow(3)
        setup.stepping(64.25)
        assertEquals(setup.audio.played.size, 1)
        setup.audio.played[0].assert("block.snow.step", 0.15f, 1.0f)
    }

    fun `11 lily pad over water`() {
        val setup = setup("water")
        setup.session.world.fill(BlockPosition(-8, 64, -8), BlockPosition(15, 64, 15), setup.session.state("lily_pad"))
        setup.stepping(64.09375)
        assertEquals(setup.audio.played.size, 1)
        setup.audio.played[0].assert("block.lily_pad.step", 0.15f, 1.0f)
    }

    fun `a set missing from the registry or without a step sound is silent but counts`() {
        val setup = setup("dirt")
        LevelEventTestUtil.soundSets(setup.session, "wool" to mapOf("fall_sound" to "minecraft:block.wool.fall"))
        setup.session.world.fill(BlockPosition(-8, 64, -8), BlockPosition(15, 64, 15), setup.session.state("white_carpet"))
        val player = setup.stepping(64.0625)
        assertTrue(setup.sounds.isEmpty())
        assertEquals(player.steps.threshold, 2.0f)
    }

    private fun Setup.water(from: Int = 64, to: Int = 72) = session.world.fill(BlockPosition(-8, from, -8), BlockPosition(15, to, 15), session.state("water"))

    fun `12 wading plays the swim sound from the velocity after the collision response and a muffled step`() {
        val setup = setup("sand")
        setup.water(64, 64)
        val player = setup.player(velocity = Vec3d(0.1, -0.02, 0.0))
        player.random = Draws(floats = listOf(0.75f, 0.25f))
        player.steps.distance = 0.95f
        player.physics().submersion.tick()
        player.physics().velocity.put(Vec3d(0.1, -0.02, 0.0))
        player.physics().move()
        assertTrue(player.physics.onGround)
        assertEquals(setup.audio.played.size, 2)
        setup.audio.played[0].assert("entity.player.swim", 0.0156525f, 1.0f + (0.75f - 0.25f) * 0.4f, player.physics.position)
        setup.audio.played[1].assert("block.sand.step", 0.05f, 0.8f, player.physics.position)
        assertEquals(player.draws, listOf("float", "float"))
        assertEquals(setup.level.log, listOf("long", "long"))
        assertEquals(player.steps.threshold, 2.0f)
    }

    fun `12 wading ignores the block above the sound block`() {
        val setup = setup("sand")
        setup.session.world.fill(BlockPosition(-8, 64, -8), BlockPosition(15, 64, 15), setup.session.state("snow").withProperties(BlockProperties.SNOW_LAYERS to 1))
        val player = setup.player()
        player.steps.distance = 0.95f
        player.physics().submersion.heights[setup.session.registries.fluid.water!!] = 0.5
        player.walk()
        assertEquals(setup.sounds, listOf("entity.player.swim", "block.sand.step"))
    }

    fun `13 the swimming flag gives the swim sound instead of a step`() {
        val setup = setup()
        setup.water()
        val player = setup.player(y = 66.0, onGround = false)
        player.isSwimming = true
        player.steps.distance = 0.9f
        player.physics().submersion.tick()
        player.physics().velocity.put(Vec3d(0.3, 0.0, 0.4))
        player.physics().move()
        assertEquals(setup.audio.played.size, 1)
        setup.audio.played[0].assert("entity.player.swim", 0.0782624f, 1.0f, player.physics.position)
        assertEquals(player.steps.threshold, 2.0f)
        assertEquals(player.draws, listOf("float", "float"))
    }

    fun `swimming while touching the bottom plays the swim sound`() {
        val setup = setup("sand")
        setup.water()
        val player = setup.player()
        player.isSwimming = true
        player.steps.distance = 0.9f
        player.physics().submersion.tick()
        player.walk()
        assertTrue(player.physics.onGround)
        assertEquals(setup.sounds, listOf("entity.player.swim"))
    }

    fun `14 lava neither steps nor advances the threshold`() {
        val setup = setup()
        setup.session.world.fill(BlockPosition(-8, 64, -8), BlockPosition(15, 72, 15), setup.session.state("lava"))
        val player = setup.player(y = 66.0, onGround = false)
        player.steps.distance = 0.9f
        player.physics().submersion.tick()
        player.physics().velocity.put(Vec3d(0.5, 0.0, 0.0))
        player.physics().move()
        assertEquals(player.steps.distance, 1.2f)
        assertTrue(setup.sounds.isEmpty())
        assertEquals(player.steps.threshold, 1.0f)
    }

    fun `15 swim volume`() {
        assertEquals(StepSounds.swimVolume(Vec3d(0.0, -3.0, 0.0)), 1.0f)
        assertEquals(StepSounds.swimVolume(Vec3d(0.1, 0.0, 0.0)), 0.0156525f, 1.0E-7f)
        assertEquals(StepSounds.swimVolume(Vec3d(0.3, 0.0, 0.4)), 0.0782624f, 1.0E-7f)
        assertEquals(StepSounds.swimVolume(Vec3d.EMPTY), 0.0f)
    }

    private fun LocalPlayerEntity.stepAt(tick: Int) {
        age = tick
        steps.distance = steps.threshold - 0.1f
        walk()
    }

    fun `16 and 17 crystal chime intensity and spacing`() {
        val setup = setup("amethyst_block")
        LevelEventTestUtil.soundSets(setup.session, "amethyst_block" to mapOf("step_sound" to "minecraft:block.amethyst_block.step"))
        val player = setup.player()
        player.random = Draws(floats = listOf(0.25f, 0.75f))
        player.stepAt(100)
        assertEquals(setup.audio.played.size, 2)
        setup.audio.played[0].assert("block.amethyst_block.step", 0.15f, 1.0f)
        setup.audio.played[1].assert("block.amethyst_block.chime", 0.184f, 0.5f + 0.084f * 0.25f, player.physics.position)
        assertEquals(player.steps.chimeIntensity, 0.07f)
        assertEquals(player.draws, listOf("float"))
        assertEquals(setup.level.log, listOf("long", "long"))

        player.stepAt(110)
        assertEquals(setup.sounds.drop(2), listOf("block.amethyst_block.step"))

        player.stepAt(120)
        assertEquals(setup.sounds.drop(3), listOf("block.amethyst_block.step", "block.amethyst_block.chime"))
        assertEquals(player.steps.chimeIntensity, 0.1359176f, 1.0E-7f)
        setup.audio.played[4].assert("block.amethyst_block.chime", 0.2631011f, 0.5f + 0.1631011f * 0.75f)
        assertEquals(player.steps.chimeTick, 120)
    }

    fun `18 no chime in the first 20 ticks`() {
        val setup = setup("amethyst_block")
        val player = setup.player()
        player.stepAt(15)
        assertEquals(setup.sounds, listOf("block.amethyst_block.step"))
        assertTrue(player.draws.isEmpty())
    }

    fun `12 the chime follows a wading step`() {
        val setup = setup("amethyst_block")
        val player = setup.player()
        player.physics().submersion.heights[setup.session.registries.fluid.water!!] = 0.5
        player.stepAt(100)
        assertEquals(setup.sounds, listOf("entity.player.swim", "block.amethyst_block.step", "block.amethyst_block.chime"))
        assertEquals(player.draws, listOf("float", "float", "float"))
    }

    /** A tick on ground on [floor] with the fall distance [distance]. */
    private fun landing(floor: String, distance: Float, y: Double = 64.0, configure: (LocalPlayerEntity) -> Unit = {}): Setup {
        val setup = setup(floor)
        val player = setup.player(y = y)
        configure(player)
        player.physics().fallDistance = distance
        player.forceTick()
        assertTrue(player.physics.onGround)
        assertEquals(player.physics().fallDistance, 0.0f)
        return setup
    }

    fun `19 a big fall onto stone`() {
        val setup = landing("stone", 10.0f)
        assertEquals(setup.audio.played.size, 2)
        setup.audio.played[0].assert("entity.player.big_fall", 1.0f, 1.0f, Vec3d(0.5, 64.0, 0.5))
        setup.audio.played[1].assert("block.stone.fall", 0.5f, 0.75f, Vec3d(0.5, 64.0, 0.5))
        assertEquals(setup.level.log, listOf("long", "long"))
    }

    fun `19 the block fall sound uses the set values`() {
        val setup = setup()
        LevelEventTestUtil.soundSets(setup.session, "stone" to mapOf("fall_sound" to "minecraft:block.stone.fall", "volume" to 2.0f, "pitch" to 1.2f))
        val player = setup.player()
        player.physics().fallDistance = 10.0f
        player.forceTick()
        setup.audio.played[1].assert("block.stone.fall", 1.0f, 0.75f * 1.2f)
    }

    fun `20 a small fall onto stone`() {
        assertEquals(landing("stone", 5.0f).sounds, listOf("entity.player.small_fall", "block.stone.fall"))
    }

    fun `21 the big fall starts above 4 damage`() {
        assertEquals(landing("stone", 7.9f).sounds, listOf("entity.player.small_fall", "block.stone.fall"))
        assertEquals(landing("stone", 8.0f).sounds, listOf("entity.player.big_fall", "block.stone.fall"))
    }

    fun `22 a fall without damage is silent`() {
        assertTrue(landing("stone", 3.0f).sounds.isEmpty())
        assertTrue(landing("stone", 3.5f).sounds.isEmpty())
    }

    fun `23 hay`() {
        assertEquals(landing("hay_block", 10.0f).sounds, listOf("entity.player.small_fall", "block.grass.fall"))
        assertTrue(landing("hay_block", 7.9f).sounds.isEmpty())
    }

    fun `24 a bed halves the distance`() {
        assertEquals(landing("red_bed", 10.0f, 63.5625).sounds, listOf("entity.player.small_fall", "block.wood.fall"))
        assertTrue(landing("red_bed", 7.9f, 63.5625).sounds.isEmpty())
    }

    fun `25 slime`() {
        assertTrue(landing("slime_block", 10.0f).sounds.isEmpty())
        assertTrue(landing("slime_block", 10.0f) { it.input = PlayerMovementInput(sneak = true) }.sounds.isEmpty())
    }

    fun `26 honey with damage`() {
        val setup = landing("honey_block", 10.0f, 63.9375)
        assertEquals(setup.sounds, listOf("block.honey_block.slide", "entity.player.small_fall", "block.honey_block.fall", "block.honey_block.fall"))
        setup.audio.played[0].assert("block.honey_block.slide", 1.0f, 1.0f, Vec3d(0.5, 63.9375, 0.5))
        setup.audio.played[3].assert("block.honey_block.fall", 0.5f, 0.75f)
        assertEquals(setup.level.log, listOf("long", "long", "long", "long"))
    }

    fun `27 honey without damage`() {
        assertEquals(landing("honey_block", 2.0f, 63.9375).sounds, listOf("block.honey_block.slide"))
    }

    private fun Setup.land(player: LocalPlayerEntity, state: BlockState?, distance: Double): List<String> {
        audio.played.clear()
        LandingSounds.player(player, state, distance)
        return sounds
    }

    fun `28 powder snow`() {
        val setup = setup()
        val player = setup.player()
        val snow = setup.session.state("powder_snow")
        assertTrue(setup.land(player, snow, 3.9).isEmpty())
        assertEquals(setup.land(player, snow, 4.0), listOf("entity.player.small_fall"))
        assertEquals(setup.land(player, snow, 5.0), listOf("entity.player.small_fall"))
        assertEquals(setup.land(player, snow, 7.0), listOf("entity.player.big_fall"))
        setup.audio.played[0].assert("entity.player.big_fall", 1.0f, 1.0f, player.physics.position)
        player.silent()
        assertTrue(setup.land(player, snow, 7.0).isEmpty())
    }

    fun `29 a player that may fly`() {
        val fly: (LocalPlayerEntity) -> Unit = { it.abilities = it.abilities.copy(allowFly = true) }
        assertTrue(landing("stone", 10.0f, configure = fly).sounds.isEmpty())
        val honey = landing("honey_block", 10.0f, 63.9375, fly)
        assertEquals(honey.audio.played.size, 1)
        honey.audio.played[0].assert("block.honey_block.slide", 1.0f, 1.0f)
        assertTrue(landing("honey_block", 10.0f, 63.9375) { fly(it); it.silent() }.sounds.isEmpty())

        val setup = setup()
        val player = setup.player()
        fly(player)
        assertEquals(setup.land(player, setup.session.state("powder_snow"), 10.0), listOf("entity.player.big_fall"))
    }

    fun `30 pointed dripstone tip pointing up`() {
        val setup = setup()
        val player = setup.player()
        val tip = setup.session.state("pointed_dripstone").withProperties(BlockProperties.VERTICAL_DIRECTION to VerticalDirections.UP, BlockProperties.DRIPSTONE_THICKNESS to Thicknesses.TIP)
        assertEquals(setup.land(player, tip, 1.0), listOf("entity.player.small_fall", "block.stone.fall"))
        assertTrue(setup.land(player, tip, 0.4).isEmpty())
        val down = tip.withProperties(BlockProperties.VERTICAL_DIRECTION to VerticalDirections.DOWN)
        assertTrue(setup.land(player, down, 3.0).isEmpty())
        val frustum = tip.withProperties(BlockProperties.DRIPSTONE_THICKNESS to Thicknesses.FRUSTUM)
        assertTrue(setup.land(player, frustum, 3.0).isEmpty())
        assertEquals(setup.land(player, frustum, 4.0), listOf("entity.player.small_fall", "block.stone.fall"))
    }

    fun `30 the block fall sound probes the player's own column`() {
        val setup = setup()
        val player = setup.player(x = 20.5)
        assertEquals(setup.land(player, setup.session.state("stone"), 10.0), listOf("entity.player.big_fall"))
    }

    fun `31 a silent player`() {
        assertTrue(landing("stone", 10.0f) { it.silent() }.sounds.isEmpty())
        val honey = landing("honey_block", 10.0f, 63.9375) { it.silent() }
        assertEquals(honey.audio.played.size, 1)
        honey.audio.played[0].assert("block.honey_block.fall", 0.5f, 0.75f)

        val setup = setup()
        val player = setup.player()
        player.silent()
        player.steps.distance = 0.9f
        player.walk()
        assertEquals(setup.sounds, listOf("block.stone.step"))
    }

    fun `32 safe fall distance attribute`() {
        assertEquals(landing("stone", 10.0f) { it.attributes.getOrCreate(MinecraftAttributes.SAFE_FALL_DISTANCE).base = 6.0 }.sounds, listOf("entity.player.small_fall", "block.stone.fall"))
    }

    fun `16 fall damage formula`() {
        val setup = setup()
        val player = setup.player()
        assertEquals(LandingSounds.damage(player, 10.0, 1.0), 7)
        assertEquals(LandingSounds.damage(player, 3.0, 1.0), 0)
        assertEquals(LandingSounds.damage(player, 10.0, 0.2), 1)
        assertEquals(LandingSounds.damage(player, 3.5, 2.0), 1)
        player.attributes.getOrCreate(MinecraftAttributes.FALL_DAMAGE_MULTIPLIER).base = 2.0
        assertEquals(LandingSounds.damage(player, 10.0, 1.0), 14)
        setup.session.tags(immune = listOf("player"))
        assertEquals(LandingSounds.damage(player, 10.0, 1.0), 0)
    }

    fun `33 the step comes before the landing sounds of the same tick`() {
        val setup = setup()
        val player = setup.player(velocity = Vec3d(0.5, -0.0784, 0.0))
        player.steps.distance = 0.95f
        player.physics().fallDistance = 10.0f
        player.forceTick()
        assertEquals(setup.sounds, listOf("block.stone.step", "entity.player.big_fall", "block.stone.fall"))
    }

    fun `34 a remote player has no step logic`() {
        val setup = setup()
        val session = setup.session
        val remote = RemotePlayerEntity(session, session.registries.entityType[PlayerEntity]!!, EntityData(session), Vec3d(0.5, 64.0, 0.5), EntityRotation.EMPTY, PlayerAdditional("Dummy"))
        remote.init()
        session.world.entities.add(null, UUID.randomUUID(), remote)
        repeat(8) { remote.physics.move(Vec3d(0.5, -0.1, 0.0)) }
        assertTrue(setup.sounds.isEmpty())
        assertTrue(setup.level.log.isEmpty())
    }

    fun `35 riding a walking horse plays nothing locally`() {
        val setup = setup()
        val player = setup.player()
        val horse = setup.session.spawn<LivingEntity>("horse", Vec3d(0.5, 64.0, 0.5))
        horse.equipment[EquipmentSlots.SADDLE] = ItemStack(setup.session.registries.item[minecraft("saddle")]!!)
        player.attachment.vehicle = horse
        horse.forceTick()
        val seeds = Draws()
        setup.session.world::soundSeeds.forceSet(seeds)
        repeat(11) { tick ->
            horse.physics.move(Vec3d(0.5, -0.1, 0.0))
            player.physics().move(Vec3d(0.5, 0.0, 0.0))
            val steps = when {
                tick < 3 -> 0
                tick < 4 -> 1
                tick < 6 -> 1
                tick < 7 -> 2
                tick < 10 -> 2
                else -> 3
            }
            assertEquals(seeds.log.size, steps, "tick ${tick + 1}")
        }
        assertEquals(seeds.log, listOf("long", "long", "long"))
        assertEquals(player.steps.distance, 0.0f)
        assertTrue(setup.sounds.isEmpty())
        assertTrue(setup.level.log.isEmpty())
    }

    fun `20 a controlled strider advances its threshold by 0 point 6`() {
        val setup = setup()
        val player = setup.player()
        val strider = setup.session.spawn<LivingEntity>("strider", Vec3d(0.5, 64.0, 0.5))
        strider.equipment[EquipmentSlots.SADDLE] = ItemStack(setup.session.registries.item[minecraft("saddle")]!!)
        player.items.inventory[EquipmentSlots.MAIN_HAND] = ItemStack(setup.session.registries.item[minecraft("warped_fungus_on_a_stick")]!!)
        player.attachment.vehicle = strider
        strider.forceTick()
        strider.physics.onGround = true
        val seeds = Draws()
        setup.session.world::soundSeeds.forceSet(seeds)
        repeat(10) { tick ->
            strider.physics.stepped(Vec3d(0.5, -0.1, 0.0))
            val steps = when {
                tick < 3 -> 0
                tick < 6 -> 1
                tick < 9 -> 2
                else -> 3
            }
            assertEquals(seeds.log.size, steps, "call ${tick + 1}")
        }
        assertEquals(seeds.log, listOf("long", "long", "long"))
        assertTrue(setup.sounds.isEmpty())
    }

    fun `36 a pending stuck slowdown zeroes the swim volume`() {
        val setup = setup()
        setup.water()
        val player = setup.player(y = 66.0, onGround = false)
        player.isSwimming = true
        player.steps.distance = 0.99f
        player.physics().submersion.tick()
        player.physics().slowMovement(setup.session.state("cobweb"), Vec3d(0.25, 0.05000000074505806, 0.25))
        player.physics().velocity.put(Vec3d(0.2, -0.1, 0.0))
        player.physics().move()
        assertEquals(setup.audio.played.size, 1)
        setup.audio.played[0].assert("entity.player.swim", 0.0f, 1.0f)
        assertEquals(player.draws, listOf("float", "float"))
        assertEquals(setup.level.log, listOf("long"))
        assertEquals(player.steps.threshold, 2.0f)
    }

    fun `37 a piston push with nothing left of the limit ends early`() {
        val setup = setup()
        val player = setup.player()
        player.physics().pistonMove(Vec3d(0.3, 0.0, 0.0))
        player.physics().pistonMove(Vec3d(0.3, 0.0, 0.0))
        assertEquals(player.physics.position.x, 0.5 + 0.51, 1.0E-12)
        val distance = player.steps.distance
        assertEquals(distance, (0.51 * 0.6f.toDouble()).toFloat(), 1.0E-6f)
        player.physics().onGround = true
        player.steps.threshold = 0.1f
        val position = player.physics.position

        player.physics().pistonMove(Vec3d(0.3, 0.0, 0.0))
        assertEquals(player.physics.position, position)
        assertEquals(player.steps.distance, distance)
        assertEquals(player.steps.threshold, 0.1f)
        assertTrue(player.physics.onGround)
        assertTrue(setup.sounds.isEmpty())

        player.physics().pistonMove(Vec3d(-0.3, 0.0, 0.0))
        assertEquals(player.physics.position.x, position.x - 0.3, 1.0E-12)

        setup.session.world.time = WorldTime(age = setup.session.world.time.age + 1L)
        player.physics().pistonMove(Vec3d(0.6, 0.0, 0.0))
        assertEquals(player.physics.position.x, position.x - 0.3 + 0.51, 1.0E-12)
    }

    fun `45 a piston push of positive zeros ends early, a negative zero moves`() {
        val setup = setup()
        val player = setup.player()
        player.steps.distance = 1.5f
        player.physics().pistonMove(Vec3d(0.0, 0.0, 0.0))
        assertTrue(player.physics.onGround)
        assertTrue(setup.sounds.isEmpty())
        assertEquals(player.steps.threshold, 1.0f)

        player.physics().pistonMove(Vec3d(0.0, -0.0, 0.0))
        assertFalse(player.physics.onGround)
    }

    fun `3 a piston push runs the step logic`() {
        val setup = setup()
        val player = setup.player()
        player.steps.distance = 0.9f
        player.physics().pistonMove(Vec3d(0.3, 0.0, 0.0))
        assertEquals(player.steps.distance, 0.9f + 0.18f, 1.0E-6f)
    }

    private fun Setup.honey(y: Double = 64.5, vertical: Double = -0.5, onGround: Boolean = false): LocalPlayerEntity {
        session[0, 64, 0] = session.state("honey_block")
        return player(x = 1.25, y = y, onGround = onGround, velocity = Vec3d(0.1, vertical, 0.0))
    }

    private fun Entity.visit(position: BlockPosition = BlockPosition(0, 64, 0)) {
        val state = session.world[position]!!
        (state.block as HoneyBlock).onEntityCollision(this, physics, position, state)
    }

    fun `38 honey side slide with the chance draw 0`() {
        val setup = setup(null)
        val player = setup.honey()
        player.physics().fallDistance = 3.0f
        val level = Draws(ints = listOf(0))
        LevelEventTestUtil.setRandom(setup.session, level)
        player.visit()
        assertEquals(player.physics.velocity.y, -0.1274, 1.0E-12)
        assertEquals(player.physics.velocity.x, 0.1 * -0.05 / (-0.5 / 0.98 + 0.08), 1.0E-12)
        assertEquals(player.physics().fallDistance, 0.0f)
        assertEquals(setup.audio.played.size, 1)
        setup.audio.played[0].assert("block.honey_block.slide", 1.0f, 1.0f, Vec3d(1.25, 64.5, 0.5))
        assertEquals(level.log, listOf("int 5", "long"))
        assertTrue(player.draws.isEmpty())
    }

    fun `39 honey side slide with another chance draw`() {
        for (draw in 1..4) {
            val setup = setup(null)
            val player = setup.honey()
            val level = Draws(ints = listOf(draw))
            LevelEventTestUtil.setRandom(setup.session, level)
            player.visit()
            assertEquals(player.physics.velocity.y, -0.1274, 1.0E-12)
            assertEquals(player.physics().fallDistance, 0.0f)
            assertTrue(setup.sounds.isEmpty())
            assertEquals(level.log, listOf("int 5"))
        }
    }

    fun `40 no slide on ground, above the block or falling slowly`() {
        for ((y, vertical, onGround) in listOf(Triple(64.5, -0.5, true), Triple(64.95, -0.5, false), Triple(64.5, -0.1, false))) {
            val setup = setup(null)
            val player = setup.honey(y, vertical, onGround)
            player.visit()
            assertEquals(player.physics.velocity.y, vertical)
            assertEquals(player.physics.velocity.x, 0.1)
            assertTrue(setup.sounds.isEmpty())
            assertTrue(setup.level.log.isEmpty())
        }
    }

    fun `41 a silent player still takes the chance draw`() {
        val setup = setup(null)
        val player = setup.honey()
        player.silent()
        val level = Draws(ints = listOf(0))
        LevelEventTestUtil.setRandom(setup.session, level)
        player.visit()
        assertEquals(player.physics.velocity.y, -0.1274, 1.0E-12)
        assertTrue(setup.sounds.isEmpty())
        assertEquals(level.log, listOf("int 5"))
    }

    fun `42 two honey blocks in one pass draw once`() {
        val setup = setup(null)
        val player = setup.honey()
        setup.session[0, 65, 0] = setup.session.state("honey_block")
        val level = Draws(ints = listOf(0, 0))
        LevelEventTestUtil.setRandom(setup.session, level)
        player.physics().applyInsideBlocks()
        assertEquals(player.physics.velocity.y, -0.1274, 1.0E-12)
        assertEquals(setup.sounds, listOf("block.honey_block.slide"))
        assertEquals(level.log, listOf("int 5", "long"))
    }

    fun `26 a flying player still slides`() {
        val setup = setup(null)
        val player = setup.honey()
        player.abilities = player.abilities.copy(allowFly = true, flying = true)
        val level = Draws(ints = listOf(0))
        LevelEventTestUtil.setRandom(setup.session, level)
        player.visit()
        assertEquals(setup.sounds, listOf("block.honey_block.slide"))
    }

    fun `43 other entities draw the chance by type and play nothing`() {
        val setup = setup(null)
        val session = setup.session
        session[0, 64, 0] = session.state("honey_block")
        val level = Draws(ints = listOf(0, 0, 0, 0))
        LevelEventTestUtil.setRandom(session, level)
        val seeds = Draws()
        session.world::soundSeeds.forceSet(seeds)

        val tnt = session.spawn<Entity>("tnt", Vec3d(1.5, 64.5, 0.5))
        tnt.physics.velocity.put(Vec3d(0.0, -0.5, 0.0))
        tnt.visit()
        assertTrue(tnt.physics.velocity.y > -0.5)
        assertEquals(level.log, listOf("int 5"))
        assertEquals(seeds.log, listOf("long"))

        val item = session.spawn<Entity>("item", Vec3d(1.3, 64.5, 0.5))
        item.physics.velocity.put(Vec3d(0.0, -0.5, 0.0))
        item.visit()
        assertTrue(item.physics.velocity.y > -0.5)
        assertEquals(level.log, listOf("int 5"))
        assertEquals(seeds.log, listOf("long"))

        val zombie = session.spawn<Entity>("zombie", Vec3d(1.25, 64.5, 0.5))
        zombie.physics.velocity.put(Vec3d(0.0, -0.5, 0.0))
        zombie.forceTick()
        assertEquals(zombie.physics.velocity.y, -0.5, 0.1)
        assertEquals(level.log, listOf("int 5"))
        zombie.visit()
        assertEquals(level.log, listOf("int 5", "int 5"))
        assertEquals(seeds.log, listOf("long", "long"))
        assertTrue(setup.sounds.isEmpty())
    }

    fun `24 primed TNT reconstructs the previous vertical velocity`() {
        val setup = setup(null)
        val session = setup.session
        session[0, 64, 0] = session.state("honey_block")
        val level = Draws(ints = listOf(1, 1))
        LevelEventTestUtil.setRandom(session, level)

        val slow = session.spawn<Entity>("tnt", Vec3d(1.5, 64.5, 0.5))
        slow.physics.velocity.put(Vec3d(0.0, -0.1, 0.0))
        slow.visit()
        assertEquals(slow.physics.velocity.y, -0.1)
        assertTrue(level.log.isEmpty())

        val fast = session.spawn<Entity>("tnt", Vec3d(1.5, 64.5, 0.5))
        fast.physics.velocity.put(Vec3d(0.0, -0.5, 0.0))
        fast.visit()
        assertEquals(fast.physics.velocity.y, -0.1274, 1.0E-12)
        assertEquals(level.log, listOf("int 5"))
    }

    private fun minecartPasses(experimental: Boolean): Int {
        val setup = setup(null)
        val session = setup.session
        if (experimental) session.features += minecraft("minecart_improvements")
        var passes = 0
        val block = object : TestBlock(minecraft("counter")), EntityCollisionHandler {
            override fun onEntityCollision(entity: Entity, physics: EntityPhysics<*>, position: BlockPosition, state: BlockState) {
                passes++
            }
        }
        session[0, 64, 0] = BlockState(block, emptyMap(), BlockStateFlags.of(block))
        val cart = session.spawn<Entity>("minecart", Vec3d(0.3, 64.1, 0.5))
        cart.physics.pistonMove(Vec3d(0.1, 0.0, 0.0))
        return passes
    }

    fun `27 a legacy minecart push runs the push pass and its own end pass`() {
        assertEquals(minecartPasses(experimental = false), 2)
    }

    fun `27 an experimental minecart push runs only the push pass`() {
        assertEquals(minecartPasses(experimental = true), 1)
    }

    private fun Setup.pushed(name: String, position: Vec3d, vertical: Double, level: Draws = Draws(ints = listOf(1, 1, 1, 1))): Pair<Entity, Draws> {
        LevelEventTestUtil.setRandom(session, level)
        val entity = session.spawn<Entity>(name, position)
        entity.physics.velocity.put(Vec3d(0.0, vertical, 0.0))
        return entity to level
    }

    fun `27 a push only grazing the honey cell within the 0,00001 shrink does not slide`() {
        val setup = setup(null)
        setup.session[0, 64, 0] = setup.session.state("honey_block")
        val (grazing, level) = setup.pushed("tnt", Vec3d(1.49 - 0.000005, 64.5, 0.5), -0.5)
        grazing.physics.pistonMove(Vec3d(0.0, 0.0, 0.01))
        assertEquals(grazing.physics.velocity.y, -0.5)
        assertTrue(level.log.isEmpty())

        val (inside, draws) = setup.pushed("tnt", Vec3d(1.48, 64.5, 0.5), -0.5)
        inside.physics.pistonMove(Vec3d(0.0, 0.0, 0.01))
        assertEquals(inside.physics.velocity.y, -0.1274, 1.0E-12)
        assertEquals(draws.log, listOf("int 5"))
    }

    fun `27 a downward push adds its descent after honey resets the fall distance, and water zeroes it`() {
        val setup = setup(null)
        setup.session[0, 64, 0] = setup.session.state("honey_block")
        val (tnt, level) = setup.pushed("tnt", Vec3d(1.48, 64.5, 0.5), -0.5)
        tnt.physics.fallDistance = 3.0f
        tnt.physics.pistonMove(Vec3d(0.0, -0.3, 0.0))
        assertEquals(tnt.physics.velocity.y, -0.1274, 1.0E-12)
        assertEquals(level.log, listOf("int 5"))
        assertEquals(tnt.physics.fallDistance, 0.3f, 1.0E-5f)

        setup.session[1, 64, 0] = setup.session.state("water")
        val (wet, draws) = setup.pushed("tnt", Vec3d(1.48, 64.5, 0.5), -0.5)
        wet.physics.fallDistance = 3.0f
        wet.physics.pistonMove(Vec3d(0.0, -0.3, 0.0))
        assertEquals(draws.log, listOf("int 5"))
        assertEquals(wet.physics.fallDistance, 0.0f)
    }

    fun `27 a positive Z push meets an upward column before the honey beyond it`() {
        for (name in listOf("tnt", "minecart", "experimental minecart")) {
            for (column in listOf(false, true)) {
                val setup = setup(null)
                val session = setup.session
                if (name.startsWith("experimental")) session.features += minecraft("minecart_improvements")
                session[0, 64, 1] = session.state("honey_block")
                if (column) session[0, 64, 0] = session.state("bubble_column").withProperties(BlockProperties.BUBBLE_COLUMN_DRAG to false)
                val (entity, level) = setup.pushed(name.removePrefix("experimental "), Vec3d(0.5, 64.2, 0.55), -0.2)
                entity.physics.pistonMove(Vec3d(0.0, 0.0, 0.01))
                if (column && name == "tnt") {
                    assertTrue(entity.physics.velocity.y > -0.2, "$name velocity ${entity.physics.velocity.y}")
                    assertTrue(level.log.isEmpty(), "$name draws ${level.log}")
                } else {
                    assertEquals(entity.physics.velocity.y, -0.1274, 1.0E-12, name)
                    assertEquals(level.log.first(), "int 5", name)
                }
            }
        }
    }

    fun `27 primed TNT sweeps a long fall past honey before drag`() {
        val setup = setup(null)
        setup.session[0, 64, 0] = setup.session.state("honey_block")
        val (tnt, level) = setup.pushed("tnt", Vec3d(1.45, 65.5, 0.5), -2.6)
        tnt.physics.tick()
        assertTrue(tnt.physics.position.y + 0.98 < 64.0)
        assertEquals(level.log, listOf("int 5"))
        assertEquals(tnt.physics.velocity.y, -0.1274 * 0.98, 1.0E-12)
    }

    fun `44 a bounce plays no local sound`() {
        val slime = setup("slime_block")
        val bouncing = slime.player(y = 64.5, onGround = false, velocity = Vec3d(0.0, -1.0, 0.0))
        bouncing.forceTick()
        assertTrue(bouncing.physics.velocity.y > 0.0)
        assertTrue(slime.sounds.isEmpty())
        assertTrue(slime.level.log.isEmpty())

        val setup = setup("shelf_mushroom")
        val seeds = Draws()
        setup.session.world::soundSeeds.forceSet(seeds)
        val player = setup.player(y = 64.5, onGround = false, velocity = Vec3d(0.0, -1.0, 0.0))
        player.forceTick()
        assertTrue(player.physics.velocity.y > 0.0)
        assertEquals(seeds.log, listOf("long"))
        repeat(2) { player.forceTick() }
        assertTrue(setup.sounds.none { "bounce" in it })
        assertTrue(setup.level.log.isEmpty())
    }

    fun `22a a bounce of an item or primed tnt requests no sound`() {
        for ((name, draws) in listOf("falling_block" to listOf("long"), "item" to emptyList(), "tnt" to emptyList())) {
            val setup = setup("shelf_mushroom")
            val seeds = Draws()
            setup.session.world::soundSeeds.forceSet(seeds)
            val (entity, level) = setup.pushed(name, Vec3d(0.5, 63.79, 0.78), -0.5)
            entity.physics.pistonMove(Vec3d(0.0, -0.5, 0.0), Directions.DOWN)
            assertTrue(entity.physics.velocity.y > 0.0, "$name velocity ${entity.physics.velocity.y}")
            assertEquals(seeds.log, draws, name)
            assertTrue(level.log.isEmpty(), name)
        }
    }

    private fun Setup.riding(type: String): Pair<LocalPlayerEntity, LivingEntity> {
        val player = player(y = 65.0, onGround = false)
        val vehicle = session.spawn<LivingEntity>(type, Vec3d(0.5, 64.0, 0.5))
        player.attachment.vehicle = vehicle
        audio.played.clear()
        return player to vehicle
    }

    private fun Setup.vehicle(vehicle: LivingEntity, state: String, distance: Double): List<String> {
        audio.played.clear()
        LandingSounds.vehicle(vehicle, session.state(state), distance)
        return sounds
    }

    fun `18 a controlled vehicle passes its fall to the player by type`() {
        val setup = setup()
        val (player, pig) = setup.riding("pig")
        assertEquals(setup.vehicle(pig, "stone", 10.0), listOf("entity.player.big_fall"))
        setup.audio.played[0].assert("entity.player.big_fall", 1.0f, 1.0f, player.physics.position)
        assertEquals(setup.vehicle(pig, "stone", 5.0), listOf("entity.player.small_fall"))
        assertTrue(setup.vehicle(pig, "stone", 3.0).isEmpty())
        assertTrue(setup.vehicle(pig, "slime_block", 10.0).isEmpty())
        assertTrue(setup.vehicle(pig, "powder_snow", 10.0).isEmpty())
        assertEquals(setup.vehicle(pig, "hay_block", 10.0), listOf("entity.player.small_fall"))
        assertEquals(setup.vehicle(pig, "honey_block", 10.0), listOf("entity.player.small_fall"))

        val horse = setup.riding("horse").second
        assertEquals(setup.vehicle(horse, "stone", 10.0), listOf("entity.player.big_fall"))
        horse.attributes.getOrCreate(MinecraftAttributes.SAFE_FALL_DISTANCE).base = 12.0
        assertTrue(setup.vehicle(horse, "stone", 10.0).isEmpty())

        val llama = setup.riding("llama").second
        assertTrue(setup.vehicle(llama, "stone", 7.9).isEmpty())
        assertEquals(setup.vehicle(llama, "stone", 8.0), listOf("entity.player.big_fall"))
        llama.attributes.getOrCreate(MinecraftAttributes.SAFE_FALL_DISTANCE).base = 3.0
        assertEquals(LandingSounds.damage(llama, 5.0, 1.0), 1)
        assertTrue(setup.vehicle(llama, "stone", 5.0).isEmpty())
        assertEquals(setup.vehicle(llama, "stone", 6.0), listOf("entity.player.small_fall"))

        val ghast = setup.riding("happy_ghast").second
        assertTrue(setup.vehicle(ghast, "stone", 10.0).isEmpty())

        setup.session.tags(immune = listOf("pig", "horse"))
        assertTrue(setup.vehicle(setup.riding("pig").second, "stone", 10.0).isEmpty())
        assertTrue(setup.vehicle(setup.riding("horse").second, "stone", 10.0).isEmpty())
    }

    fun `18 a controlled pig that lands plays the player's fall sound`() {
        val setup = setup()
        val (player, pig) = setup.riding("pig")
        pig.equipment[EquipmentSlots.SADDLE] = ItemStack(setup.session.registries.item[minecraft("saddle")]!!)
        player.items.inventory[EquipmentSlots.MAIN_HAND] = ItemStack(setup.session.registries.item[minecraft("carrot_on_a_stick")]!!)
        assertTrue(pig.clientControlled)
        pig.physics.fallDistance = 10.0f
        pig.physics.move(Vec3d(0.0, -0.1, 0.0))
        assertTrue(pig.physics.onGround)
        assertEquals(pig.physics.fallDistance, 0.0f)
        assertEquals(setup.sounds, listOf("entity.player.big_fall"))
        assertEquals(setup.audio.played[0].position, player.physics.position)
    }

    fun `26 a spectator runs no inside-block pass`() {
        val setup = setup(null)
        val player = setup.honey()
        player.testGamemode(Gamemodes.SPECTATOR)
        val level = Draws(ints = listOf(0))
        LevelEventTestUtil.setRandom(setup.session, level)
        player.forceTick()
        assertTrue(setup.sounds.isEmpty())
        assertTrue(level.log.none { it == "int 5" })
    }

    fun `18 a vehicle without the local player passes nothing`() {
        val setup = setup()
        setup.player()
        val pig = setup.session.spawn<LivingEntity>("pig", Vec3d(0.5, 64.0, 0.5))
        assertTrue(setup.vehicle(pig, "stone", 10.0).isEmpty())
        pig.physics.land(setup.session.state("stone"), 10.0)
        assertTrue(setup.sounds.isEmpty())
    }
}
