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

package org.libreblock.gui.rendering.entities.model.code

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.decoration.armorstand.ArmorStand
import org.libreblock.data.entities.entities.display.DisplayState
import org.libreblock.data.entities.entities.display.ItemDisplayEntity
import org.libreblock.data.entities.entities.monster.Blaze
import org.libreblock.data.entities.entities.monster.Shulker
import org.libreblock.data.entities.entities.monster.Zombie
import org.libreblock.data.entities.entities.player.local.Abilities
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.projectile.AbstractArrow
import org.libreblock.data.entities.interpolation.InterpolationPath
import org.libreblock.data.physics.PhysicsTestUtil.addModifier
import org.libreblock.data.physics.spec.MovementSpecUtil.set
import org.libreblock.data.physics.spec.MovementSpecUtil.spawn
import org.libreblock.data.physics.spec.MovementSpecUtil.state
import org.libreblock.data.physics.spec.MovementSpecUtil.tick
import org.libreblock.data.physics.spec.MovementSpecUtil.world
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.biomes.BiomePrecipitation
import org.libreblock.data.registries.effects.attributes.AttributeOperations
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.effects.attributes.container.AttributeModifier
import org.libreblock.data.registries.entities.DefaultEntityFactories
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.entities.FireImmunity
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.world.World
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.data.world.WorldTestUtil.initialize
import org.libreblock.data.world.biome.source.DummyBiomeSource
import org.libreblock.data.world.chunk.light.LightData
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.w
import org.libreblock.data.world.chunk.light.engine.LightLayer
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.weather.WorldWeather
import org.libreblock.physics.parts.InsideBlocksPhysics.applyInsideBlocks
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

/** rendering/entity-light-shadows part A: light probe, fire and packed entity light, with the spec's test vectors. */
@Test(groups = ["entities"])
class EntityLightTest {

    private fun <T : Entity> PlaySession.spawn(name: String, position: Vec3d = Vec3d(0.5, 64.0, 0.5)): T {
        val identifier = minecraft(name)
        val type = registries.entityType[identifier]!!
        val entity = type.build(this, position, EntityRotation.EMPTY, null, UUID.randomUUID())!!
        entity.init()
        world.entities.add(null, entity.uuid, entity)
        @Suppress("UNCHECKED_CAST")
        return entity as T
    }

    private fun Entity.set(field: EntityDataField, value: Any) {
        val registries = session.registries
        data[registries.getEntityDataIndex(field) ?: 100.also { registries.entityDataIndexMap[field] = it }] = value
    }

    private fun Entity.onFire() = set(Entity.FLAGS_DATA, 0x01.toByte())

    private fun light(block: Int, sky: Int): (BlockPosition) -> LightLevel = { LightLevel(block, sky) }

    private fun Entity.packed(block: Int, sky: Int) = EntityLight.pack(EntityLight.light(this, 1.0f, light(block, sky)))

    private fun zombie(session: PlaySession = createSession()): Entity {
        val type = session.registries.entityType[minecraft("zombie")]!!
        val zombie = type.copy(height = 1.95f, eyeHeight = 1.74f).build(session, Vec3d(10.5, 64.5, 10.5), EntityRotation.EMPTY, null, UUID.randomUUID())!!
        zombie.init()
        zombie.physics.tickOldPosition = Vec3d(10.5, 64.0, 10.5)
        return zombie
    }

    fun `zombie probe and packed light`() {
        val zombie = zombie()
        assertEquals(zombie.eyeHeight, 1.74f, 1.0E-6f)
        assertEquals(EntityLight.probe(Vec3d(10.5, 64.0, 10.5), Vec3d(10.5, 64.5, 10.5), 0.5f, 1.74f).y, 64.25 + 1.74f.toDouble())
        assertEquals(EntityLight.probe(zombie, 0.5f).y, 65.99, 1.0E-6)
        val cells = mapOf(BlockPosition(10, 65, 10) to LightLevel(7, 12))
        val lookup: (BlockPosition) -> LightLevel = { cells[it] ?: LightLevel.EMPTY }
        assertEquals(EntityLight.cell(zombie, 0.5f, lookup), BlockPosition(10, 65, 10))
        assertEquals(EntityLight.pack(EntityLight.light(zombie, 0.5f, lookup)), 12583024)
        zombie.onFire()
        assertEquals(EntityLight.pack(EntityLight.light(zombie, 0.5f, lookup)), 12583152)
    }

    fun `fire immune entity is not on fire`() {
        val session = createSession()
        val type = session.registries.entityType[minecraft("zombified_piglin")]!!.copy(fireImmunity = FireImmunity.IMMUNE)
        val piglin = type.build(session, Vec3d(0.5, 64.0, 0.5), EntityRotation.EMPTY, null, UUID.randomUUID())!!.apply { init() }
        piglin.onFire()
        assertFalse(piglin.showsFire)
        assertEquals(piglin.packed(3, 10), 10485808)
    }

    fun `only a burning entity is asked for its fire immunity`() {
        val session = createSession()
        var asked = 0
        val zombie = object : Zombie(session, session.registries.entityType[Zombie.identifier]!!, EntityData(session), Vec3d(0.5, 64.0, 0.5), EntityRotation.EMPTY) {
            override val isFireImmune: Boolean get() = super.isFireImmune.also { asked++ }
        }.apply { init() }
        asked = 0
        assertFalse(zombie.showsFire)
        assertEquals(asked, 0)
        zombie.burningTime = 20
        assertTrue(zombie.showsFire)
        assertEquals(asked, 1)
    }

    fun `blaze fire from its own flags`() {
        val session = createSession()
        val blaze = session.spawn<Entity>("blaze")
        blaze.set(Blaze::class.java.getDeclaredField("BLAZE_DATA").apply { isAccessible = true }.get(null) as EntityDataField, 0x01.toByte())
        assertTrue(blaze.showsFire)
        assertTrue(EntityLight.flame(blaze))
        val light = EntityLight.light(blaze, 1.0f, light(0, 6))
        assertEquals(EntityLight.pack(light), 6291696)
        assertEquals(EntityLight.flameLight(light), LightLevel(15, 6))

        val other = session.spawn<Entity>("blaze")
        other.onFire()
        other.burningTime = 20
        assertFalse(other.showsFire)
        assertFalse(EntityLight.flame(other))
        assertEquals(EntityLight.light(other, 1.0f, light(0, 6)).block, 15)
    }

    fun `never on fire types`() {
        val session = createSession()
        for (name in listOf("strider", "magma_cube", "shulker_bullet", "wither_skull")) {
            val entity = session.spawn<Entity>(name)
            entity.onFire()
            entity.burningTime = 100
            assertFalse(entity.showsFire, name)
        }
    }

    private fun burningPlayer(block: String = "fire", configure: (LocalPlayerEntity) -> Unit = {}): LocalPlayerEntity {
        val session = world()
        session[0, 64, 0] = session.state(block)
        val player = session.spawn(onGround = true)
        configure(player)
        player.tick()
        return player
    }

    fun `local player touching fire`() {
        val player = burningPlayer()
        assertEquals(player.burningTime, 160)
        assertTrue(player.showsFire)
        assertTrue(EntityLight.flame(player))
        assertEquals(EntityLight.light(player, 1.0f, light(3, 9)).block, 15)
    }

    fun `invulnerable player caps burning time`() {
        val player = burningPlayer { it.abilities = Abilities(invulnerable = true) }
        assertEquals(player.burningTime, 1)
        assertTrue(player.showsFire)
        assertTrue(EntityLight.flame(player))
    }

    fun `burning time attribute scales lava`() {
        val player = burningPlayer("lava") { it.addModifier(MinecraftAttributes.BURNING_TIME, -0.5, 0) }
        assertEquals(player.burningTime, 150)
    }

    fun `burning time attribute 0 gives no ignition`() {
        val player = burningPlayer { it.addModifier(MinecraftAttributes.BURNING_TIME, -1.0, 0) }
        assertEquals(player.burningTime, 0)
        assertFalse(player.showsFire)
        assertEquals(EntityLight.light(player, 1.0f, light(3, 9)).block, 3)
    }

    fun `rain extinguishes after the pass`() {
        val session = createSession(light = true)
        val rainy = Biome(libreblock("rainy"), temperature = 0.8f, downfall = 0.4f, precipitation = BiomePrecipitation.RAIN)
        session.world.initialize(2) { DummyBiomeSource(rainy) }
        session.world.fill(BlockPosition(-16, 63, -16), BlockPosition(16, 63, 16), session.state("stone"))
        session[0, 64, 0] = session.state("fire")
        session.world.weather = WorldWeather.SUNNY.withRain(1.0f)
        val player = session.spawn(onGround = true)
        player.tick()
        assertEquals(player.burningTime, 0)
        assertFalse(player.showsFire)
    }

    private fun steps(first: String, second: String): Int {
        val session = world()
        session[0, 64, 0] = session.state(first)
        session[2, 64, 0] = session.state(second)
        val player = session.spawn(x = 2.5, onGround = true)
        val physics = player.physics()
        physics.moves.clear()
        physics.moves += Vec3d(0.5, 64.0, 0.5) to Vec3d(0.5, 64.0, 0.5)
        physics.moves += Vec3d(0.5, 64.0, 0.5) to Vec3d(2.5, 64.0, 0.5)
        physics.applyInsideBlocks()
        return player.burningTime
    }

    fun `later step decides`() {
        assertEquals(steps("fire", "water"), 0)
        assertEquals(steps("water", "fire"), 160)
    }

    fun `fire before extinguishing within one step`() {
        val session = world()
        session[0, 64, 0] = session.state("fire")
        session[0, 65, 0] = session.state("powder_snow")
        val player = session.spawn(onGround = true)
        val physics = player.physics()
        physics.moves.clear()
        physics.moves += Vec3d(0.5, 64.0, 0.5) to Vec3d(0.5, 64.0, 0.5)
        physics.applyInsideBlocks()
        assertEquals(player.burningTime, 0)
    }

    fun `snowball base tick clears fire`() {
        val session = world()
        session[0, 64, 0] = session.state("fire")
        val snowball = session.spawn<Entity>("snowball", Vec3d(0.5, 64.5, 0.5))
        snowball.forceTick()
        assertEquals(snowball.burningTime, 0)
        assertFalse(snowball.showsFire)
    }

    fun `minecart keeps lava burning`() {
        val session = world()
        session[0, 64, 0] = session.state("lava")
        val minecart = session.spawn<Entity>("minecart", Vec3d(0.5, 64.0, 0.5))
        minecart.forceTick()
        assertEquals(minecart.burningTime, 300)
        session[0, 64, 0] = null
        minecart.forceTeleport(Vec3d(5.5, 64.0, 5.5))
        minecart.forceTick()
        assertEquals(minecart.burningTime, 300)
        assertTrue(minecart.showsFire)
        assertEquals(EntityLight.light(minecart, 1.0f, light(0, 0)).block, 15)
    }

    fun `the shared fire bit alone shows the flame on every kind of entity`() {
        val session = createSession()
        session.registries.parent = CreativeTestUtil.vanilla
        for (name in listOf("minecart", "chest_minecart", "oak_boat", "item_frame", "painting", "arrow", "item_display", "pig")) {
            val entity = session.spawn<Entity>(name)
            assertFalse(EntityLight.flame(entity), name)
            entity.data[session.registries.getEntityDataIndex(Entity.FLAGS_DATA)!!] = 0x01.toByte()
            assertTrue(EntityLight.flame(entity), name)
            repeat(3) { entity.forceTick() }
            assertTrue(EntityLight.flame(entity), name)
        }
    }

    fun `falling block light without flame`() {
        val session = createSession()
        val block = session.spawn<Entity>("falling_block")
        block.onFire()
        assertTrue(block.showsFire)
        assertFalse(EntityLight.flame(block))
        assertEquals(block.packed(2, 8), 8388848)

        val burning = session.spawn<Entity>("falling_block")
        burning.burningTime = 160
        assertTrue(burning.showsFire)
        assertFalse(EntityLight.flame(burning))
        assertEquals(burning.packed(2, 8) and 0xF0, 240)
    }

    private fun shulkerMove(configure: (Shulker) -> Unit = {}, from: Vec3d = Vec3d(0.5, 64.0, 0.5), to: Vec3d = Vec3d(2.5, 64.0, 0.5)): Shulker {
        val shulker = createSession().spawn<Shulker>("shulker", from)
        shulker.age = 5
        configure(shulker)
        shulker.moveOrInterpolate(InterpolationPath.linear(to), null, null)
        return shulker
    }

    fun `shulker re-records only the render previous position`() {
        val shulker = shulkerMove()
        assertEquals(shulker.physics.oldPosition, Vec3d(2.5, 64.0, 0.5))
        assertEquals(shulker.physics.tickOldPosition, Vec3d(0.5, 64.0, 0.5))
        assertEquals(EntityLight.probe(shulker, 0.0f).x, 0.5)
    }

    fun `shulker age 0 re-records nothing`() {
        val shulker = shulkerMove({ it.age = 0 })
        assertEquals(shulker.physics.oldPosition, Vec3d(0.5, 64.0, 0.5))
        assertEquals(shulker.physics.tickOldPosition, Vec3d(0.5, 64.0, 0.5))
    }

    fun `shulker passenger re-records nothing`() {
        val shulker = shulkerMove({ it.attachment.vehicle = it.session.spawn<Entity>("minecart") })
        assertEquals(shulker.physics.oldPosition, Vec3d(0.5, 64.0, 0.5))
        assertEquals(shulker.physics.tickOldPosition, Vec3d(0.5, 64.0, 0.5))
    }

    fun `shulker back to its last attach cell re-records nothing`() {
        val shulker = shulkerMove(from = Vec3d(2.5, 64.0, 0.5), to = Vec3d(0.5, 64.0, 0.5))
        assertEquals(shulker.oldAttachBlock, BlockPosition(2, 64, 0))
        shulker.moveOrInterpolate(InterpolationPath.linear(Vec3d(2.5, 64.0, 0.5)), null, null)
        assertEquals(shulker.physics.oldPosition, Vec3d(0.5, 64.0, 0.5))
        assertEquals(shulker.physics.tickOldPosition, Vec3d(2.5, 64.0, 0.5))
    }

    fun `experience orb block light`() {
        val orb = createSession().spawn<Entity>("experience_orb")
        assertEquals(orb.packed(10, 0), 240)
        assertEquals(orb.packed(3, 4), 4194464)
    }

    fun `glow item frame minimum`() {
        val frame = createSession().spawn<Entity>("glow_item_frame")
        assertEquals(frame.packed(2, 15), 15728720)
    }

    fun `full bright types`() {
        val session = createSession()
        for (name in listOf("allay", "vex", "blaze", "magma_cube", "wither", "wither_skull", "shulker_bullet", "dragon_fireball", "eye_of_ender", "fireball", "small_fireball")) {
            assertEquals(session.spawn<Entity>(name).packed(0, 4), EntityLight.pack(15, 4), name)
        }
    }

    fun `hurting projectiles are full bright, wind charges are not`() {
        val session = createSession()
        assertEquals(session.spawn<Entity>("small_fireball").packed(3, 12), EntityLight.pack(15, 12))
        assertEquals(session.spawn<Entity>("fireball").packed(3, 7), EntityLight.pack(15, 7))
        for (name in listOf("wind_charge", "breeze_wind_charge")) {
            val id = minecraft(name)
            val type = session.registries.entityType[id] ?: EntityType(id, null, 0.3125f, 0.3125f, factory = DefaultEntityFactories[id]!!)
            val charge = type.build(session, Vec3d(0.5, 64.0, 0.5), EntityRotation.EMPTY, null, UUID.randomUUID())!!.apply { init() }
            assertEquals(charge.packed(3, 12), EntityLight.pack(3, 12), name)
            assertEquals(charge.packed(3, 7), EntityLight.pack(3, 7), name)
            charge.onFire()
            assertEquals(charge.packed(3, 12), EntityLight.pack(15, 12), name)
        }
    }

    fun `display brightness override`() {
        val override = EntityLight.display(0x00F000F0, true)!!
        assertEquals(EntityLight.pack(override), 15728880)
        assertEquals(EntityLight.display(0x00F000F0, false), null)
        assertEquals(EntityLight.display(-1, true), null)
    }

    private fun markerStand(small: Boolean = false): Entity {
        val stand = createSession().spawn<Entity>("armor_stand")
        stand.set(ArmorStand.FLAGS_DATA, (0x10 or if (small) 0x01 else 0).toByte())
        return stand
    }

    fun `marker armor stand probe`() {
        val stand = markerStand()
        val cells = mapOf(BlockPosition(0, 64, 0) to LightLevel(5, 0), BlockPosition(0, 65, 0) to LightLevel(0, 9))
        assertEquals(EntityLight.cell(stand, 0.5f) { cells[it] ?: LightLevel.EMPTY }, BlockPosition(0, 65, 0))
        assertEquals(EntityLight.pack(EntityLight.light(stand, 0.5f) { cells[it] ?: LightLevel.EMPTY }), 9437184)

        val bright = cells + (BlockPosition(0, 64, 0) to LightLevel(5, 15))
        assertEquals(EntityLight.cell(stand, 0.5f) { bright[it] ?: LightLevel.EMPTY }, BlockPosition(0, 64, 0))
        assertEquals(EntityLight.pack(EntityLight.light(stand, 0.5f) { bright[it] ?: LightLevel.EMPTY }), 15728720)
    }

    fun `small marker armor stand box`() {
        val stand = markerStand(small = true)
        val visited = ArrayList<BlockPosition>()
        EntityLight.cell(stand, 0.5f) { visited += it; LightLevel.EMPTY }
        assertEquals(visited, listOf(BlockPosition(0, 64, 0)))
    }

    fun `probe inside stone`() {
        val zombie = zombie()
        assertEquals(zombie.packed(0, 0), 0)
    }

    private fun mob(name: String, height: Float, eyeHeight: Float, session: PlaySession = createSession(), position: Vec3d = Vec3d(0.5, 64.0, 0.5)): LivingEntity {
        val type = session.registries.entityType[minecraft(name)] ?: EntityType(minecraft(name), null, 0.6f, height, factory = DefaultEntityFactories[minecraft(name)]!!)
        val mob = type.copy(height = height, eyeHeight = eyeHeight).build(session, position, EntityRotation.EMPTY, null, UUID.randomUUID()) as LivingEntity
        mob.init()
        return mob
    }

    private fun Entity.eyeCell() = EntityLight.cell(this, 1.0f) { LightLevel.EMPTY }.y

    private fun LivingEntity.scale(scale: Double) = attributes.add(MinecraftAttributes.SCALE, AttributeModifier(null, libreblock("test_scale"), scale - 1.0, AttributeOperations.ADD))

    fun `a dying or scaled mob is lit at its standing eye`() {
        val dying = mob("zombie", 1.95f, 1.74f)
        dying.heal(-dying.health.toFloat())
        assertEquals(dying.health, 0.0)
        assertEquals(dying.eyeCell(), 65)
        dying.pose = Poses.DYING
        assertEquals(dying.eyeHeight, 1.74f, 1.0E-6f)
        assertEquals(dying.eyeCell(), 65)

        val tall = mob("zombie", 1.95f, 1.74f)
        tall.scale(16.0)
        assertEquals(tall.eyeHeight, 27.84f, 1.0E-4f)
        assertEquals(tall.eyeCell(), 91)
        tall.pose = Poses.SLEEPING
        assertEquals(tall.eyeHeight, 0.2f)
        assertEquals(tall.eyeCell(), 64)
    }

    fun `the eye of a dying player is not scaled`() {
        val player = world().spawn()
        player.scale(2.0)
        assertEquals(player.eyeCell(), 67)
        player.pose = Poses.DYING
        assertEquals(player.eyeHeight, 1.62f)
        assertEquals(player.eyeCell(), 65)
    }

    fun `light at the feet of a tall mob does not count`() {
        val enderman = mob("enderman", 2.9f, 2.55f)
        val light = EntityLight.light(enderman, 1.0f) { if (it == BlockPosition(0, 64, 0)) LightLevel(14, 0) else LightLevel.EMPTY }
        assertEquals(EntityLight.pack(light), 0)
    }

    fun `mobs immune to fire take the light of the lava or fire at their eye`() {
        assertEquals(mob("strider", 1.7f, 1.445f).packed(15, 0), 240)
        assertEquals(mob("zombified_piglin", 1.95f, 1.79f).packed(10, 0), 160)
    }

    private fun World.mob() = mob("zombie", 1.95f, 1.74f, session, Vec3d(8.5, 7.0, 8.5))
    private fun Entity.stored() = EntityLight.light(this, 1.0f, session.world::getLight)

    fun `the block at the eye gives its stored level`() {
        for ((block, expected) in listOf("stone" to 0, "glowstone" to 15, "lava" to 15, "fire" to 15, "soul_fire" to 10)) {
            val world = w()
            val mob = world.mob()
            world[8, 8, 8] = LightEngineTestUtil.state(block)
            world.lightTasks.frame()
            assertEquals(mob.stored().block, expected, block)
            if (block == "stone") assertEquals(EntityLight.pack(mob.stored()), 0)
        }
    }

    fun `a block changed before the frame lights or darkens the mob in it`() {
        val world = w()
        val mob = world.mob()
        world[9, 8, 8] = LightEngineTestUtil.TORCH
        world.lightTasks.frame()
        assertEquals(mob.stored().block, 13)
        world.applyServerBlockChange(BlockPosition(9, 8, 8), null)
        world.lightTasks.frame()
        assertEquals(mob.stored().block, 0)
    }

    fun `a moving block neither emits nor blocks light`() {
        val moving = LightEngineTestUtil.state("moving_piston")
        val world = w()
        val mob = world.mob()
        world[9, 8, 8] = LightEngineTestUtil.GLOWSTONE
        world.lightTasks.frame()
        assertEquals(mob.stored().block, 14)
        world[9, 8, 8] = moving
        world.lightTasks.frame()
        assertEquals(mob.stored().block, 0)
        world[10, 8, 8] = LightEngineTestUtil.GLOWSTONE
        world.lightTasks.frame()
        assertEquals(mob.stored().block, 13)
        world[9, 8, 8] = LightEngineTestUtil.STONE
        world.lightTasks.frame()
        assertEquals(mob.stored().block, 11)
    }

    fun `light of the 25th of 40 waiting tasks is seen from the third frame on`() {
        val world = w()
        val mob = world.mob()
        val section = 1 - world.dimension.minSection
        val data = LightData(BitSet(), BitSet().apply { set(section) }, BitSet(), BitSet(), emptyList(), listOf(ByteArray(LightLayer.SIZE) { 0x77 }))
        val empty = LightData(BitSet(), BitSet(), BitSet(), BitSet(), emptyList(), emptyList())
        for (i in 1..40) if (i == 25) world.lightTasks.update(ChunkPosition(0, 0), data) else world.lightTasks.update(ChunkPosition(100 + i, 0), empty)
        val seen = List(3) {
            world.lightTasks.frame()
            mob.stored().block
        }
        assertEquals(seen, listOf(0, 0, 7))
    }

    fun `leash light keeps the plain sky level`() {
        val session = createSession()
        val orb = session.spawn<Entity>("experience_orb")
        assertEquals(EntityLight.leash(orb, 1.0f, light(3, 4)), LightLevel(10, 4))
    }

    fun `display brightness overrides the leash block level only with a display state`() {
        val display = createSession().spawn<ItemDisplayEntity>("item_display")
        assertEquals(EntityLight.leash(display, 0.5f, light(3, 4)), LightLevel(3, 4))
        display.interpolation.tick(1, 0, 0) { DisplayState(brightness = 0x00F000F0) }
        assertEquals(EntityLight.leash(display, 0.5f, light(3, 4)), LightLevel(15, 4))
    }

    private fun arrowHit(target: String): Int {
        val session = createSession()
        val arrow = session.spawn<AbstractArrow>("arrow")
        arrow.onFire()
        val entity = session.spawn<Entity>(target, Vec3d(3.5, 64.0, 0.5))
        AbstractArrow::class.java.getDeclaredMethod("onHitEntity", Entity::class.java).apply { isAccessible = true }.invoke(arrow, entity)
        return entity.burningTime
    }

    fun `burning arrow hit`() {
        assertEquals(arrowHit("minecart"), 100)
        assertEquals(arrowHit("zombie"), 0)
    }

    fun `item entity resting in fire burns every tick and stops once out`() {
        val session = world()
        session[0, 64, 0] = session.state("fire")
        val item = session.spawn<Entity>("item", Vec3d(0.5, 64.0, 0.5))
        repeat(5) {
            item.forceTick()
            assertEquals(item.burningTime, 160, "tick $it")
        }
        assertTrue(item.physics.onGround)
        session[0, 64, 0] = null
        item.forceTick()
        assertEquals(item.burningTime, 0)
    }

    fun `experience orb base tick clears fire`() {
        val session = world()
        session[0, 64, 0] = session.state("fire")
        val orb = session.spawn<Entity>("experience_orb", Vec3d(0.5, 64.0, 0.5))
        orb.forceTick()
        orb.forceTick()
        assertEquals(orb.burningTime, 160)
        session[0, 64, 0] = null
        orb.forceTick()
        assertEquals(orb.burningTime, 0)
    }

    fun `piston move of the local player runs its own pass`() {
        val session = world()
        session[1, 64, 0] = session.state("fire")
        val player = session.spawn(onGround = true)
        val physics = player.physics()
        physics.moves.clear()
        val start = physics.tickStart
        physics.move(Vec3d(1.0, 0.0, 0.0), pushed = true)
        assertEquals(physics.position.x, 1.5, 1.0E-9)
        assertEquals(player.burningTime, 160)
        assertTrue(physics.moves.isEmpty())
        assertEquals(physics.tickStart, start)
    }

    fun `piston move of an item entity ignites it`() {
        val session = world()
        session[1, 64, 0] = session.state("lava")
        val item = session.spawn<Entity>("item", Vec3d(0.5, 64.0, 0.5))
        item.physics.move(Vec3d(1.0, 0.0, 0.0), pushed = true)
        assertEquals(item.burningTime, 300)
    }
}
