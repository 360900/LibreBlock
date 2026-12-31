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

package org.libreblock.protocol.packets.s2c.play

import de.bixilon.kmath.vec.vec2.d.Vec2d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.SoundCategories
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.bossbar.Bossbar
import org.libreblock.data.bossbar.BossbarFlags
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.player.Avatar
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.SkinParts
import org.libreblock.data.entities.entities.player.local.Abilities
import org.libreblock.data.entities.entities.player.local.HealthCondition
import org.libreblock.data.registries.blocks.properties.BedParts
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.effects.attributes.AttributeOperations
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.effects.attributes.container.AttributeModifier
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.misc.event.world.LevelEventTestUtil
import org.libreblock.data.world.World
import org.libreblock.data.world.WorldTestUtil.initialize
import org.libreblock.data.world.audio.AbstractAudioPlayer
import org.libreblock.data.world.audio.ElytraSound
import org.libreblock.data.world.audio.MusicFrequencies
import org.libreblock.data.world.audio.MusicManager
import org.libreblock.data.world.audio.SoundInstance
import org.libreblock.data.world.environment.AttributeModifier.Override as EnvironmentOverride
import org.libreblock.data.world.environment.BackgroundMusic
import org.libreblock.data.world.environment.DimensionEnvironment
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.data.world.environment.MusicTrack
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.physics.ItemUsing
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.read
import org.libreblock.protocol.packets.s2c.play.entity.spawn.EntityDestroyS2CP
import org.libreblock.test.testGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.Assert.expectThrows
import org.testng.annotations.Test
import java.util.*

/** The data a respawn keeps, other/gaps-7 Part 3. */
@Test(groups = ["protocol"])
class RespawnDataTest {
    private val overworld = "13 6D 69 6E 65 63 72 61 66 74 3A 6F 76 65 72 77 6F 72 6C 64"

    private class RecordingAudio : AbstractAudioPlayer {
        val glideStartPoses = mutableListOf<Poses?>()
        override fun play(sound: SoundInstance) {
            if (sound is ElytraSound) glideStartPoses += sound.player.pose
        }
        override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) = Unit
        override fun stopAll() = glideStartPoses.clear()
        override fun stop(sound: ResourceLocation) = Unit
    }

    private fun session(): PlaySession {
        val session = PlayPacketTestUtil.session()
        session::sessionId.forceSet(UUID.randomUUID())
        session::world.forceSet(World(session))
        session::util.forceSet(SessionUtil(session))
        return session
    }

    /** The old player of the Part 3 vectors. */
    private fun PlaySession.old(health: Float = 7.0f, maxHealth: Double = 20.0, modifier: Boolean = true) {
        player.healthCondition = HealthCondition(hp = health)
        player.isSprinting = true
        player.data[Avatar.SKIN_PARTS_DATA] = SkinParts.RIGHT_SLEEVE.bitmask.toByte()
        player.forceRotate(EntityRotation(30.0f, 10.0f))
        player.physics.velocity.x = 0.1
        player.attributes.getOrCreate(MinecraftAttributes.MAX_HEALTH).base = maxHealth
        if (modifier) player.attributes.add(MinecraftAttributes.MAX_HEALTH, AttributeModifier(id = minecraft("test"), amount = 4.0, operation = AttributeOperations.ADD))
    }

    private fun PlaySession.respawn(keep: Int) = read(this, "00 $overworld 00 00 00 00 00 3F ${"%02x".format(keep)}", ::RespawnS2CP).handle(this)

    private fun PlaySession.server(protocol: Int) = this::connection.forceSet(TestNetwork(this).apply { serverProtocol = protocol })

    /** The translation sets both bits for servers without the flag. */
    fun `a respawn after death on a server before 1_16 keeps nothing of the dead player`() {
        for ((protocol, fresh) in listOf(47 to true, 404 to true, 578 to true, 754 to false)) {
            val session = session()
            session.server(protocol)
            session.old()
            session.player.applySetHealth(0.0f, 20, 5.0f)
            session.respawn(3)
            assertEquals(session.player.isDeadOrDying, !fresh, "$protocol")
            assertEquals(session.player.health, if (fresh) 20.0 else 0.0, "$protocol")
        }
        val session = session()
        session.server(404)
        session.old()
        session.respawn(3)
        assertEquals(session.player.health, 7.0)
    }

    fun `an unknown dimension type is named`() {
        val error = expectThrows(IllegalArgumentException::class.java) { read(session(), "63 $overworld 00 00 00 00 00 3F 00", ::RespawnS2CP) }
        assertEquals(error.message, "Unknown dimension type 99!")
    }

    fun `every respawn keeps the recipes of the connection`() {
        for (keep in listOf(0, 3)) {
            val session = session()
            val sets = mapOf(minecraft("furnace_input") to setOf(1))
            session.player.items.recipes.propertySets = sets
            session.respawn(keep)
            assertEquals(session.player.items.recipes.propertySets, sets)
        }
    }

    fun `a screen chosen before a respawn does not open its menu after it`() {
        val session = session()
        val chosenAt = session.player.items.serverChanges
        session.respawn(3)
        assertFalse(session.player.items.activate(session.player.items.inventory, chosenAt))
    }

    fun `every respawn starts with an empty drop throttle`() {
        for (keep in listOf(0, 3)) {
            val session = session()
            session.player.items.creative.sync.throttle = 1280
            session.respawn(keep)
            assertEquals(session.player.items.creative.sync.throttle, 0)
        }
    }

    private val PlaySession.maxHealth get() = player.attributes[MinecraftAttributes.MAX_HEALTH]

    private fun PlaySession.assertKept(maxHealth: Double) {
        assertEquals(player.health, 7.0)
        assertTrue(player.isSprinting)
        assertEquals(player.skinParts, setOf(SkinParts.RIGHT_SLEEVE))
        assertEquals(player.physics.rotation, EntityRotation(30.0f, 10.0f))
        assertEquals(player.physics.velocity.x, 0.1)
        assertEquals(this.maxHealth, maxHealth)
    }

    private fun PlaySession.assertReset(maxHealth: Double) {
        assertEquals(player.health, 20.0)
        assertEquals(player.physics.rotation, EntityRotation(-180.0f, 0.0f))
        assertEquals(player.physics.velocity.x, 0.0)
        assertFalse(player.isSprinting)
        assertTrue(player.skinParts.isEmpty(), "skin layers must start at the metadata default")
        assertEquals(this.maxHealth, maxHealth)
    }

    fun `byte 3 keeps everything`() = session().run { old(); respawn(3); assertKept(24.0) }
    fun `byte 2 keeps entity data without modifiers`() = session().run { old(); respawn(2); assertKept(20.0) }
    fun `byte 1 keeps modifiers only`() = session().run { old(); respawn(1); assertReset(24.0) }
    fun `byte 0 keeps nothing`() = session().run { old(); respawn(0); assertReset(20.0) }
    fun `byte 4 is byte 0`() = session().run { old(); respawn(4); assertReset(20.0) }
    fun `byte 0xFF is byte 3`() = session().run { old(); respawn(0xFF); assertKept(24.0) }

    fun `the new player waits at the origin for its position`() = session().run {
        old()
        player.forceTeleport(Vec3d(100.0, 70.0, 100.0))
        respawn(0)
        assertEquals(player.physics.position, Vec3d.EMPTY)
        assertEquals(player.renderInfo.eyePosition, Vec3d(0.0, player.eyeHeight.toDouble(), 0.0))
    }

    fun `kept entity data copies the current sprint flag as last sent`() = session().run {
        old()
        assertFalse(player.physics().sender.sprinting)
        respawn(2)
        assertTrue(player.isSprinting)
        assertTrue(player.physics().sender.sprinting)
    }

    fun `without entity data nothing is sprinting`() = session().run {
        old()
        respawn(0)
        assertFalse(player.isSprinting)
        assertFalse(player.physics().sender.sprinting)
        assertEquals(player.physics().sender.inputFlags, 0)
    }

    fun `a default health is not copied`() = session().run {
        old(health = 1.0f)
        respawn(2)
        assertEquals(player.health, 20.0)
    }

    fun `base values are kept without entity data`() = session().run {
        old(maxHealth = 40.0, modifier = false)
        respawn(0)
        assertEquals(player.health, 20.0)
        assertEquals(maxHealth, 40.0)
    }

    fun `the inventory starts empty`() = session().run {
        player.items.inventory[EquipmentSlots.MAIN_HAND] = ItemStack(registries.item[minecraft("dirt")]!!, 12)
        respawn(3)
        assertNull(player.items.inventory[EquipmentSlots.MAIN_HAND])
    }

    fun `death removes the local player from the level and respawn brings it back under its id`() = session().run {
        player.id = 7
        world.entities.add(7, UUID(1, 2), player)
        player.discard()
        assertTrue(player.removed)
        val deadline = System.nanoTime() + 10_000_000_000L
        while (player in world.entities && System.nanoTime() < deadline) Thread.sleep(1L)
        assertFalse(player in world.entities)
        assertNull(world.entities[7])
        assertNull(world.entities[UUID(1, 2)])
        respawn(0)
        assertFalse(player.removed)
        assertSame(world.entities[7], player)
        assertSame(world.entities[UUID(1, 2)], player)
    }

    fun `a local player removed from the level joins it again under its old id`() = session().run {
        player.id = 7
        world.entities.add(7, UUID(1, 2), player)
        read(this, "01 07", ::EntityDestroyS2CP).handle(this)
        assertTrue(player.removed)
        assertFalse(player in world.entities)
        assertNull(world.entities[7])
        assertNull(world.entities[UUID(1, 2)])
        respawn(0)
        assertFalse(player.removed)
        assertTrue(player in world.entities)
        assertSame(world.entities[7], player)
        assertSame(world.entities[UUID(1, 2)], player)
        assertEquals(player.id, 7)
    }

    fun `item use and riptide spin start fresh`() = session().run {
        player.using = ItemUsing(Hands.MAIN, ItemStack(registries.item[minecraft("bow")]!!), 20)
        player.handsBusy = true
        player.autoSpinAttackTicks = 20
        player.autoSpinAttackDamage = 8.0f
        respawn(3)
        assertNull(player.using)
        assertFalse(player.handsBusy)
        assertEquals(player.autoSpinAttackTicks, 0)
        assertEquals(player.autoSpinAttackDamage, 0.0f)
    }

    /** The stop on a dimension change runs in the new level, so the end's dragon music sets the wait. */
    fun `a dimension change stops music after the level is replaced`() = session().run {
        bossbarManager.bossbars[UUID.randomUUID()] = Bossbar(flags = BossbarFlags(darkSky = false, dragonBar = true, fog = false))
        read(this, "00 11 6D 69 6E 65 63 72 61 66 74 3A 74 68 65 5F 65 6E 64 00 00 00 00 00 3F 00", ::RespawnS2CP).handle(this)
        assertEquals(world.music.delay, 100)
    }

    fun `the move up runs in the new level`() = session().run {
        world.initialize(1)
        world.dimension = DimensionProperties(minY = -64, height = 384) // the old level would move the player up from 0
        world.border.center = Vec2d(100.0, 100.0)
        world.border.setSize(20.0)
        player.forceTeleport(Vec3d(10.5, 64.0, 0.5))
        read(this, "00 11 6D 69 6E 65 63 72 61 66 74 3A 74 68 65 5F 65 6E 64 00 00 00 00 00 3F 00", ::RespawnS2CP).handle(this)
        assertEquals(player.physics.position, Vec3d.EMPTY)
    }

    /** Without dragon music the stop still reads the previous level's background music cached by the camera probe. */
    fun `a dimension change waits for the previous level's cached music`() = session().run {
        val music = BackgroundMusic(default = MusicTrack(minecraft("music.game"), 12000, 24000, false))
        world.dimension = DimensionProperties(environment = DimensionEnvironment(attributes = mapOf(EnvironmentAttributes.BACKGROUND_MUSIC to EnvironmentOverride(music))))
        world.music.changeFrequency(MusicFrequencies.CONSTANT)
        assertEquals(world.environment[EnvironmentAttributes.BACKGROUND_MUSIC, 1.0f], music)
        respawn(0)
        assertEquals(world.name, minecraft("overworld"))
        assertEquals(world.music.delay, 200)
        assertNull(MusicManager.situational(this, world.environment.evaluate(EnvironmentAttributes.BACKGROUND_MUSIC)))
    }

    /** The stop reads the abilities of the player before the respawn's survival mode applies: creative-only music still counts. */
    fun `a dimension change stops music with the old abilities`() = session().run {
        val creative = BackgroundMusic(creative = MusicTrack(minecraft("music.creative"), 12000, 24000, false))
        world.dimension = DimensionProperties(environment = DimensionEnvironment(attributes = mapOf(EnvironmentAttributes.BACKGROUND_MUSIC to EnvironmentOverride(creative))))
        player.testGamemode(Gamemodes.CREATIVE)
        player.abilities = Gamemodes.CREATIVE.rewrite(Abilities())
        world.music.changeFrequency(MusicFrequencies.CONSTANT)
        assertEquals(world.environment[EnvironmentAttributes.BACKGROUND_MUSIC, 1.0f], creative)
        respawn(0)
        assertEquals(world.music.delay, 200)
        assertFalse(MusicManager.creative(player.abilities))
        assertNull(MusicManager.situational(this, creative))
    }

    fun `limited crafting, last death location and portal cooldown`() = session().run {
        player.limitedCrafting = true
        read(this, "00 $overworld 00 00 00 01 $overworld 00 00 00 00 00 00 00 00 05 3F 03", ::RespawnS2CP).handle(this)
        assertFalse(player.limitedCrafting)
        assertEquals(player.lastDeathPosition?.dimension?.identifier, minecraft("overworld"))
        assertEquals(player.portalCooldown, 5)
    }

    fun `every respawn creates a new local player with the listed state`() = session().run {
        val old = player; old.id = 42; old.autoSpinAttackTicks = 5
        val statistics = org.libreblock.data.registries.statistics.StatisticsCounter(); old.statistics = statistics; val book = old.recipeBook
        old.reducedDebugInfo = true; old.showDeathScreen = false; old.distortion.tickPortal(true)
        val portal = old.distortion.portal; val portal0 = old.distortion.portal0
        respawn(0); val next = player
        assertNotSame(next, old); assertTrue(old.removed); assertEquals(next.id, 42); assertEquals(next.autoSpinAttackTicks, 0)
        assertSame(next.statistics, statistics); assertSame(next.recipeBook, book); assertTrue(next.reducedDebugInfo); assertFalse(next.showDeathScreen)
        assertEquals(next.distortion.portal, portal); assertEquals(next.distortion.portal0, portal0)
    }

    fun `item activation animation survives respawn`() = session().run {
        val stack = ItemStack(registries.item[minecraft("dirt")]!!, 3); val old = player.totemActivation
        old.activate(stack, 0.25f, -0.5f, 17); respawn(0)
        val totem = player.totemActivation
        assertNotSame(totem, old); assertTrue(totem.active); assertEquals(totem.remainingTicks, 17)
        assertEquals(totem.offX, 0.25f); assertEquals(totem.offY, -0.5f); assertEquals(totem.item?.item, stack.item); assertEquals(totem.item?.count, 3)
    }

    private fun PlaySession.scoreIndex(): Int = generateSequence(registries) { it.parent }.mapNotNull { it.entityDataIndexMap.entries.firstOrNull { entry -> "PLAYER_SCORE" in entry.key.toString() }?.value }.first()

    private fun PlaySession.sleepThenRespawn(keep: Int) {
        val index = generateSequence(registries) { it.parent }.firstNotNullOf { registries -> registries.entityDataIndexMap.entries.firstOrNull { "LIVING_ENTITY_BED_POSITION" in it.key.names }?.value }
        player.data[index] = BlockPosition(0, 64, -1)
        repeat(40) { player.sleepTimer.tick(true) }
        respawn(keep)
        player.forceTick()
        assertEquals(player.sleepTimer.value, 0)
        load.stop()
    }

    fun `kept sleep without a bed ends in the first tick and leaves no timer`() = session().run {
        sleepThenRespawn(2)
        world.initialize(1)
        assertTrue(player.isSleeping)
        val position = player.physics.position
        player.forceTick()
        assertFalse(player.isSleeping)
        assertEquals(player.sleepTimer.value, 0)
        assertEquals(player.physics.position.x, position.x)
        assertEquals(player.physics.position.z, position.z)
    }

    fun `kept sleep with a bed goes on from an empty timer`() = session().run {
        sleepThenRespawn(2)
        world.initialize(1)
        val foot = LevelEventTestUtil.state(LevelEventTestUtil.session(), "red_bed", BlockProperties.FACING to Directions.NORTH, BlockProperties.BED_PART to BedParts.FOOT)
        world[BlockPosition(0, 64, 0)] = foot
        world[BlockPosition(0, 64, -1)] = foot.withProperties(BlockProperties.BED_PART to BedParts.HEAD)
        player.forceTick()
        assertTrue(player.isSleeping)
        assertEquals(player.sleepTimer.value, 1)
        assertEquals(player.physics.position.x, 0.5)
        assertEquals(player.physics.position.z, -0.5)
    }

    fun `a respawn without entity data wakes the player`() = session().run {
        sleepThenRespawn(1)
        assertFalse(player.isSleeping)
        assertEquals(player.pose, Poses.STANDING)
        assertEquals(player.physics.rotation.yaw, -180.0f)
    }

    fun `a jump key held through a respawn counts as pressed`() = session().run {
        world.initialize(1)
        player.input = PlayerMovementInput(jump = true)
        player.forceTick()
        assertTrue(player.physics().keys.jump)
        respawn(3)
        assertFalse(player.physics().keys.jump)
    }

    fun `copied pose rebuilds the bounding box`() = session().run {
        old()
        player.data[Entity.POSE_DATA] = Poses.SNEAKING
        respawn(2)
        val box = player.physics.aabb!!
        assertEquals(box.max.y - box.min.y, 1.5)
    }

    fun `copied fall flying starts the elytra sound before applying the pose`() = session().run {
        old()
        player.data[Entity.POSE_DATA] = Poses.ELYTRA_FLYING
        player.isFlyingWithElytra = true
        val audio = RecordingAudio()
        world.audio = audio
        respawn(2)
        assertEquals(audio.glideStartPoses, listOf(Poses.STANDING))
        assertEquals(player.pose, Poses.ELYTRA_FLYING)
    }

    fun `a glide kept through a dimension change is heard in the new level`() = session().run {
        old()
        player.isFlyingWithElytra = true
        val audio = RecordingAudio()
        world.audio = audio
        world.name = minecraft("the_nether")
        audio.play(ElytraSound(player, player.sounds))
        respawn(2)
        assertTrue(player.isFlyingWithElytra)
        assertEquals(audio.glideStartPoses, listOf(Poses.STANDING)) // the new one alone
    }

    fun `entity data fields differing from default follow the bit`() {
        session().run {
            old(); player.data[scoreIndex()] = 7
            respawn(2)
            assertEquals(player.score, 7); assertEquals(player.health, 7.0); assertTrue(player.isSprinting)
        }
        session().run {
            old(); player.data[scoreIndex()] = 7
            respawn(0)
            assertEquals(player.score, 0)
        }
    }
}
