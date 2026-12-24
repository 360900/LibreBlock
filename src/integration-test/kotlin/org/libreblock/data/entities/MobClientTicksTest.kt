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
package org.libreblock.data.entities

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.camera.target.TargetHandler
import org.libreblock.data.SoundCategories
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.damage.DamageSource
import org.libreblock.data.entities.entities.AgeableMob
import org.libreblock.data.entities.entities.Breeze
import org.libreblock.data.entities.entities.Cushion
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.ExperienceOrb
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.Mob
import org.libreblock.data.entities.entities.WindCharge
import org.libreblock.data.entities.entities.animal.Cat
import org.libreblock.data.entities.entities.animal.Chicken
import org.libreblock.data.entities.entities.animal.Fox
import org.libreblock.data.entities.entities.animal.Goat
import org.libreblock.data.entities.entities.animal.Panda
import org.libreblock.data.entities.entities.animal.Parrot
import org.libreblock.data.entities.entities.animal.PolarBear
import org.libreblock.data.entities.entities.animal.Rabbit
import org.libreblock.data.entities.entities.animal.Sheep
import org.libreblock.data.entities.entities.animal.Sniffer
import org.libreblock.data.entities.entities.animal.Wolf
import org.libreblock.data.entities.entities.animal.horse.AbstractHorse
import org.libreblock.data.entities.entities.animal.horse.Camel
import org.libreblock.data.entities.entities.animal.water.Squid
import org.libreblock.data.entities.entities.animation.ElytraAnimation
import org.libreblock.data.entities.entities.boss.enderdragon.EndCrystal
import org.libreblock.data.entities.entities.boss.enderdragon.EnderDragon
import org.libreblock.data.entities.entities.boss.wither.WitherBoss
import org.libreblock.data.entities.entities.decoration.ItemFrame
import org.libreblock.data.entities.entities.decoration.LeashFenceKnotEntity
import org.libreblock.data.entities.entities.decoration.Painting
import org.libreblock.data.entities.entities.item.ItemEntity
import org.libreblock.data.entities.entities.monster.Creeper
import org.libreblock.data.entities.entities.monster.Guardian
import org.libreblock.data.entities.entities.monster.Phantom
import org.libreblock.data.entities.entities.monster.Shulker
import org.libreblock.data.entities.entities.monster.Slime
import org.libreblock.data.entities.entities.monster.Vex
import org.libreblock.data.entities.entities.monster.Warden
import org.libreblock.data.entities.entities.monster.raid.Ravager
import org.libreblock.data.entities.entities.npc.villager.Villager
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.projectile.AbstractArrow
import org.libreblock.data.entities.entities.projectile.Projectile
import org.libreblock.data.entities.entities.projectile.ProjectileMotion
import org.libreblock.data.entities.entities.projectile.ThrownTrident
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.data.registries.blocks.MinecraftBlocks
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.Tilts
import org.libreblock.data.registries.blocks.types.fluid.FluidBlock
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.entities.DefaultEntityFactories
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.entities.damage.DamageType
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.misc.event.world.LevelEventTestUtil
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.particle.data.BlockParticleData
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.data.world.audio.EntityFollowingSound
import org.libreblock.data.world.chunk.chunk.ChunkData
import org.libreblock.data.world.difficulty.Difficulties
import org.libreblock.data.world.difficulty.WorldDifficulty
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.gui.rendering.entities.renderer.boss.EnderDragonModel
import org.libreblock.gui.rendering.entities.renderer.boss.EnderDragonRenderer
import org.libreblock.data.physics.spec.MovementSpecUtil.packets
import org.libreblock.data.physics.spec.MovementSpecUtil.spawn
import org.libreblock.data.physics.spec.MovementSpecUtil.state
import org.libreblock.physics.VanillaMath
import org.libreblock.protocol.packets.c2s.play.entity.move.PositionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.PositionRotationC2SP
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.tick.SessionTicker
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.test.IT
import org.libreblock.test.testEntryGamemode
import org.libreblock.util.math.ApproxMath
import org.testng.Assert.*
import org.testng.annotations.Test
import java.util.*
import kotlin.math.PI
import kotlin.math.sqrt

/** entity/mob-client-ticks test vectors and behaviors. */
@Test(groups = ["entities"])
class MobClientTicksTest {
    private val particles = listOf("smoke", "bubble", "crit", "item", "poof", "entity_effect", "portal", "sneeze", "block", "dragon_breath", "explosion", "explosion_emitter", "large_smoke")

    private fun session(size: Int = 0): Pair<PlaySession, LevelEventTestUtil.Recorder> {
        val session = createSession(size)
        val (recorder, _) = LevelEventTestUtil.setup(session)
        for (id in particles) if (session.registries.particleType[minecraft(id)] == null) session.registries.particleType.add(null, ParticleType(minecraft(id)))
        return session to recorder
    }

    private fun <T : Entity> spawn(session: PlaySession, id: String, position: Vec3d = Vec3d.EMPTY, entityId: Int? = null): T {
        val identifier = minecraft(id)
        val type = session.registries.entityType[identifier] ?: EntityType(identifier, null, 0.6f, 1.8f, factory = DefaultEntityFactories[identifier]!!)
        val entity = type.build(session, position, EntityRotation.EMPTY, null, UUID.randomUUID())!!
        entity.init()
        session.world.entities.add(entityId, null, entity)
        return entity.unsafeCast()
    }

    private fun player(session: PlaySession, id: Int? = null, name: String = "Dummy") = RemotePlayerEntity(session, IT.REGISTRIES.entityType[PlayerEntity]!!, EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY, PlayerAdditional(name)).apply {
        init()
        session.world.entities.add(id, UUID.randomUUID(), this)
    }

    private fun Any.force(name: String, value: Any?) {
        var type: Class<*>? = this::class.java
        while (type != null) {
            try {
                return type.getDeclaredField(name).apply { isAccessible = true }.set(this, value)
            } catch (_: NoSuchFieldException) {
                type = type.superclass
            }
        }
        throw NoSuchFieldException(name)
    }

    private fun Entity.set(name: String, value: Any?) {
        var registries: Registries? = session.registries
        while (registries != null) {
            registries.entityDataIndexMap.entries.firstOrNull { name in it.key.names }?.let { return data.set(it.value, value) }
            registries = registries.parent
        }
        throw NoSuchElementException(name)
    }

    private fun assertVec(actual: Vec3d, x: Double, y: Double, z: Double, delta: Double = 1.0E-5) {
        assertEquals(actual.x, x, delta, "x of $actual")
        assertEquals(actual.y, y, delta, "y of $actual")
        assertEquals(actual.z, z, delta, "z of $actual")
    }

    private class Fixed(val int: Int = 0, val float: Float = 0.5f) : Random() {
        override fun nextInt(bound: Int) = int.coerceAtMost(bound - 1)
        override fun nextFloat() = float
        override fun nextDouble() = 0.5
        override fun nextGaussian() = 0.0
    }


    fun `snowball powers a target block`() {
        val (session, _) = session(1)
        val target = BlockPosition(10, 64, 5)
        session.world[target] = IT.REGISTRIES.block[MinecraftBlocks.TARGET]!!.states.default
        val snowball = spawn<Projectile>(session, "snowball", Vec3d(10.75, 66.0, 5.5))
        snowball.physics.velocity.put(Vec3d(0.0, -1.5, 0.0))
        snowball.tick()
        assertVec(snowball.physics.position, 10.75, 65.0, 5.5)
        assertEquals(session.world[target]!![BlockProperties.REDSTONE_POWER], 8)
    }

    fun `ender dragon flap`() {
        val (session, _) = session()
        val dragon = spawn<EnderDragon>(session, "ender_dragon", Vec3d(0.0, 70.0, 0.0))
        dragon.set("ENDER_DRAGON_PHASE", 0)
        assertFalse(dragon.isSitting)
        dragon.physics.velocity.put(Vec3d(0.3, 1.0, 0.4))
        dragon.tick()
        assertEquals(dragon.oldFlap, 0.0f)
        assertEquals(dragon.flap, 0.06666667f, 1.0E-7f)
    }

    fun `ender dragon flap speed falls with horizontal speed and rises with vertical speed`() {
        val (session, _) = session()
        for ((velocity, flap) in listOf(Vec3d(0.0, 0.0, 0.0) to 0.2f, Vec3d(0.4, -1.0, 0.0) to 0.02f)) {
            val dragon = spawn<EnderDragon>(session, "ender_dragon", Vec3d(0.0, 70.0, 0.0))
            dragon.set("ENDER_DRAGON_PHASE", 0)
            dragon.physics.velocity.put(velocity)
            dragon.tick()
            assertEquals(dragon.flap, flap, 1.0E-6f)
        }
    }

    fun `ender dragon without ai holds the flap at a half`() {
        val (session, _) = session()
        val dragon = spawn<EnderDragon>(session, "ender_dragon", Vec3d(0.0, 70.0, 0.0))
        dragon.set("ENDER_DRAGON_PHASE", 0)
        dragon.set("MOB_FLAGS", 0x01.toByte())
        dragon.tick()
        assertEquals(dragon.flap, 0.5f)
        assertEquals(EnderDragonRenderer.EntityFlight(dragon).flap(1.0f), 0.5f)
    }

    fun `ender dragon model flight reads the entity history`() {
        val (session, _) = session()
        val dragon = spawn<EnderDragon>(session, "ender_dragon", Vec3d(0.0, 70.0, 0.0))
        dragon.set("ENDER_DRAGON_PHASE", 0)
        dragon.tick()
        dragon.physics.forceTeleport(Vec3d(0.0, 72.0, 0.0))
        dragon.tick()
        val flight = EnderDragonRenderer.EntityFlight(dragon)
        assertEquals(flight.y(0, 1.0f), 72.0, 1.0E-9)
        assertEquals(flight.y(0, 0.5f), 71.0, 1.0E-9)
        assertEquals(flight.y(1, 0.5f), 70.0, 1.0E-9)
        assertEquals(flight.y(5, 0.0f), 70.0, 1.0E-9)
        assertEquals(flight.yaw(0, 0.5f), 0.0f)
        assertEquals(flight.flap(0.5f), dragon.oldFlap + 0.5f * (dragon.flap - dragon.oldFlap), 1.0E-6f)
    }

    fun `ender dragon sub parts`() {
        val (session, _) = session()
        val dragon = spawn<EnderDragon>(session, "ender_dragon", Vec3d(0.0, 70.0, 0.0))
        dragon.set("ENDER_DRAGON_PHASE", 0)
        dragon.tick()
        assertVec(dragon.body.position, 0.0, 70.0, -0.5)
        assertVec(dragon.wing1.position, 4.5, 72.0, 0.0)
        assertVec(dragon.wing2.position, -4.5, 72.0, 0.0)
        assertVec(dragon.head.position, 0.0, 70.0, -6.5)
        assertVec(dragon.neck.position, 0.0, 70.0, -5.5)
        assertVec(dragon.tail[0].position, 0.0, 71.5, 3.5)
        assertVec(dragon.tail[1].position, 0.0, 71.5, 5.5)
        assertVec(dragon.tail[2].position, 0.0, 71.5, 7.5)
        assertEquals(dragon.parts.size, 8)
    }

    fun `ender dragon parts are entities`() {
        val (session, _) = session()
        val dragon = spawn<EnderDragon>(session, "ender_dragon", Vec3d(0.0, 70.0, 0.0), 40)
        // entity/interpolation-tracking 10c and 5: ids id + 1 to id + 8, registered while the dragon is tracked
        assertEquals(dragon.parts.map { it.id }, (41..48).toList())
        assertEquals(session.world.entities.dragonParts, dragon.parts.toList())
        // entity/types: head 1 × 1, neck 3 × 3, body 5 × 3, tails 2 × 2, wings 4 × 2, eye height 0.85 × h
        assertEquals(dragon.parts.map { it.dimensions.x to it.dimensions.y }, listOf(1.0f to 1.0f, 3.0f to 3.0f, 5.0f to 3.0f, 2.0f to 2.0f, 2.0f to 2.0f, 2.0f to 2.0f, 4.0f to 2.0f, 4.0f to 2.0f))
        assertEquals(dragon.head.eyeHeight, 0.85f)
        assertEquals(dragon.body.eyeHeight, 2.5500002f)
        assertEquals(dragon.wing1.eyeHeight, 1.7f)
        dragon.set("ENDER_DRAGON_PHASE", 0)
        dragon.tick()
        val box = dragon.head.physics.aabb!!
        assertVec(box.min, -0.5, 70.0, -7.0)
        assertVec(box.max, 0.5, 71.0, -6.0)
        // combat/interaction 17: the parts can be picked, the dragon itself can not
        assertTrue(dragon.parts.all { TargetHandler.canPick(it) })
        assertFalse(TargetHandler.canPick(dragon))
        assertEquals(TargetHandler.pickRadius(dragon.head), 0.0)
        assertNull(session.world.entities[41])
        session.world.entities.remove(dragon)
        assertTrue(session.world.entities.dragonParts.isEmpty())
    }

    fun `ender dragon landing pitch`() {
        val (session, _) = session()
        val dragon = spawn<EnderDragon>(session, "ender_dragon", Vec3d(0.5, 80.5, 0.5))
        assertEquals(dragon.landingPitch(64), -11.25f)
        dragon.physics.forceTeleport(Vec3d(0.5, 66.5, 0.5))
        assertEquals(dragon.landingPitch(64), -45.0f)
    }

    fun `ender dragon landing pose uses the podium heightmap`() {
        val (session, _) = session()
        val dragon = spawn<EnderDragon>(session, "ender_dragon", Vec3d(0.5, 80.5, 0.5))
        val chunk = session.world.chunks.update(ChunkPosition(0, 0), ChunkData(), false)
        chunk.heightmaps[5]!![0] = 128
        assertEquals(dragon.podiumDistanceSquared(), 2304.0, 1e-9)
        assertEquals(EnderDragonModel.offset(6, 0.0, 0.0, 3, dragon.podiumDistanceSquared()), 6.0f / 576.0f, 1e-6f)
    }

    fun `wither right head`() {
        val (session, _) = session()
        val wither = spawn<WitherBoss>(session, "wither", Vec3d(0.0, 64.0, 0.0))
        assertVec(wither.headAnchor(0), 0.0, 67.0, 0.0)
        assertVec(wither.headAnchor(1), 1.3, 66.2, 0.0)
        assertVec(wither.headAnchor(2), -1.3, 66.2, 0.0)
        val target = spawn<LivingEntity>(session, "pig", entityId = 9)
        target.physics.forceTeleport(Vec3d(1.3, 76.2 - target.eyeHeight, 10.0))
        wither.set("WITHER_BOSS_LEFT_HEAD_TARGET_ENTITY_ID", 9)
        wither.tick()
        assertEquals(wither.sidePitch[0], -40.0f)
        assertEquals(wither.sideYaw[0], 0.0f, 1.0E-4f)
        assertEquals(wither.oldSidePitch[0], 0.0f)
        wither.tick()
        assertEquals(wither.sidePitch[0], -45.0f, 1.5f)
    }

    fun `guardian tail speed and spikes`() {
        val (session, _) = session(1)
        val water = IT.REGISTRIES.block[WaterFluid]!!.unsafeCast<FluidBlock>().states.withProperties(FluidBlock.LEVEL to 0)
        session.world.fill(BlockPosition(-5, 0, -5), BlockPosition(5, 8, 5), water)
        val guardian = spawn<Guardian>(session, "guardian", Vec3d(0.5, 4.0, 0.5))
        guardian.physics.submersion.tick()
        guardian.set("GUARDIAN_IS_MOVING", true)
        guardian.tailSpeed = 0.2f
        guardian.spikes = 0.0f
        guardian.tick()
        assertEquals(guardian.tailSpeed, 4.0f)
        assertEquals(guardian.spikes, 0.0f)
        guardian.tick()
        assertEquals(guardian.tailSpeed, 3.65f, 1.0E-6f)
        assertEquals(guardian.spikes, 0.0f)
    }

    fun `guardian out of water`() {
        val (session, _) = session()
        val guardian = spawn<Guardian>(session, "guardian")
        guardian.tick()
        assertEquals(guardian.tailSpeed, 2.0f)
    }

    fun `guardian beam progress`() {
        val (session, _) = session()
        val guardian = spawn<Guardian>(session, "guardian")
        guardian.clientAttackTime = 40
        assertEquals(guardian.beamProgress(0.5f), 0.50625f)
        val elder = spawn<Guardian>(session, "elder_guardian")
        elder.clientAttackTime = 40
        assertEquals(elder.beamProgress(0.5f), 0.675f)
    }

    fun `wolf tail angle and wet shade`() {
        val (session, _) = session()
        val wolf = spawn<Wolf>(session, "wolf")
        assertEquals(wolf.tailAngle, 3.1415927f / 5.0f)
        wolf.set("TAMABLE_ENTITY_FLAGS", 0x04.toByte())
        assertTrue(wolf.isTamed)
        wolf.attributes.getOrCreate(MinecraftAttributes.MAX_HEALTH).base = 40.0
        wolf.set("LIVING_ENTITY_HEALTH", 20.0f)
        assertEquals(wolf.tailAngle, 1.0995574f, 1.0E-6f)
        wolf.set("WOLF_ANGER_TIME", session.world.time.age + 100L)
        assertTrue(wolf.isAngry)
        assertEquals(wolf.tailAngle, 1.5393804f, 1.0E-6f)
        assertEquals(wolf.wetShade(0.5f), 1.0f)
        wolf.force("wet", true)
        wolf.force("oldShake", 1.0f)
        wolf.force("shake", 1.05f)
        assertEquals(wolf.wetShade(0.5f), 0.878125f, 1.0E-6f)
    }

    fun `warden heartbeat delay`() {
        val (session, _) = session()
        val warden = spawn<Warden>(session, "warden")
        assertEquals(warden.heartbeatDelay, 40)
        warden.set("WARDEN_ANGER", 40)
        assertEquals(warden.heartbeatDelay, 25)
        warden.set("WARDEN_ANGER", 80)
        assertEquals(warden.heartbeatDelay, 10)
    }

    fun `warden events start the attack and sonic boom trackers`() {
        val (session, _) = session()
        val warden = spawn<Warden>(session, "warden")
        warden.age = 12
        warden.set("ENTITY_POSE", Poses.ROARING)
        assertTrue(warden.roar.started)
        warden.handleEvent(4)
        assertFalse(warden.roar.started)
        assertEquals(warden.attack.start, 12)
        warden.age = 30
        warden.handleEvent(62)
        assertEquals(warden.sonicBoom.start, 30)
        assertEquals(warden.attack.start, 12)
        warden.set("ENTITY_POSE", Poses.SNIFFING)
        assertEquals(warden.sonicBoom.start, 30)
        assertEquals(warden.sniff.start, 30)
    }

    fun `warden emerging spawns block particles of the supporting block, none over an invisible render shape`() {
        val (session, recorder) = session(1)
        session.world[BlockPosition(0, 0, 0)] = session.registries.block[minecraft("stone")]!!.states.default
        val warden = spawn<Warden>(session, "warden", Vec3d(0.5, 1.0, 0.5))
        warden.setOnGround(true)
        warden.set("ENTITY_POSE", Poses.EMERGING)
        warden.tick()
        val blocks = recorder.spawns.filter { it.type == minecraft("block") }
        assertEquals(blocks.size, 30)
        assertTrue(blocks.all { (it.data as BlockParticleData).blockState?.block?.identifier == minecraft("stone") })
        session.world[BlockPosition(0, 0, 0)] = session.registries.block[minecraft("barrier")]!!.states.default
        warden.setOnGround(true)
        warden.tick()
        assertEquals(recorder.spawns.count { it.type == minecraft("block") }, 30)
    }

    fun `every client tick ticks every entity`() {
        val (session, _) = session()
        val player = player(session)
        val age = player.age
        repeat(3) {
            session.world.entities.tick()
            for (i in 0 until 100) if (player.age < age + it + 1) Thread.sleep(10)
        }
        assertEquals(player.age, age + 3)
    }

    private class LoggedDraws(vararg ints: Int) : Random() {
        private val ints = ints.toMutableList()
        val log = mutableListOf<String>()

        override fun nextInt(bound: Int): Int {
            log += "n($bound)"
            return ints.removeFirstOrNull() ?: 0
        }

        override fun nextFloat(): Float {
            log += "float"
            return 0.5f
        }
    }

    private fun parrotDraws(vararg ints: Int, prepare: (PlaySession, Parrot) -> Unit): List<String> {
        val (session, _) = session(1)
        val parrot = LevelEventTestUtil.parrot(session, Vec3d(0.5, 64.0, 0.5))
        prepare(session, parrot)
        val random = LoggedDraws(*ints)
        LevelEventTestUtil.setRandom(session, random)
        parrot.tick()
        return random.log
    }

    fun `a parrot draws for the mobs it can imitate`() {
        val silentZombie = { session: PlaySession -> spawn<Entity>(session, "zombie", Vec3d(3.5, 64.0, 0.5)).data[Entity.SILENT_DATA] = true }
        val roll = listOf("n(400)", "n(2)")
        assertEquals(parrotDraws(0, 0) { session, _ ->
            spawn<Entity>(session, "zombie", Vec3d(2.5, 64.0, 0.5))
            silentZombie(session)
            spawn<Entity>(session, "enderman", Vec3d(4.5, 64.0, 0.5))
        }, roll + listOf("n(1)", "float", "float"))
        assertEquals(parrotDraws(0, 0) { session, _ -> silentZombie(session) }, roll)
        val zombies = { session: PlaySession -> for (x in listOf(-19.0, 20.0, 22.5)) spawn<Entity>(session, "zombie", Vec3d(x, 64.0, 0.5)) }
        assertEquals(parrotDraws(0, 0) { session, _ -> zombies(session) }, roll + listOf("n(2)", "float", "float"))
        assertEquals(parrotDraws(0, 1) { session, _ -> zombies(session) }, roll)
        assertEquals(parrotDraws(1) { session, _ -> zombies(session) }, listOf("n(400)"))
        assertEquals(parrotDraws(0) { session, parrot ->
            zombies(session)
            parrot.data[Entity.SILENT_DATA] = true
        }, listOf("n(400)"))
        assertEquals(parrotDraws(0, 0) { session, _ -> LevelEventTestUtil.parrot(session, Vec3d(1.5, 64.0, 0.5)) }, roll)
        assertEquals(Parrot.IMITATED.size, 42)
    }

    fun `the ambient sound of a parrot draws an imitation from the level, except on peaceful`() {
        val own = listOf("n(1000)", "float", "float")
        for (silent in listOf(false, true)) for ((difficulty, draw, level) in listOf(
            Triple(Difficulties.NORMAL, 5, listOf("n(1000)", "n(400)")),
            Triple(Difficulties.NORMAL, 0, listOf("n(1000)", "n(42)", "n(400)")),
            Triple(Difficulties.PEACEFUL, 5, listOf("n(400)")),
        )) {
            val (session, _) = session(1)
            session.world.difficulty = WorldDifficulty(difficulty, false)
            val parrot = LevelEventTestUtil.parrot(session, Vec3d(0.5, 64.0, 0.5))
            parrot.data[Entity.SILENT_DATA] = silent
            val random = LoggedDraws(4)
            parrot.force("random", random)
            val levelRandom = LoggedDraws(*if (difficulty == Difficulties.PEACEFUL) intArrayOf(1) else if (draw == 0) intArrayOf(0, 7, 1) else intArrayOf(draw, 1))
            LevelEventTestUtil.setRandom(session, levelRandom)
            parrot.ambientSoundTime = 5
            parrot.tick()
            assertEquals(random.log.take(3), own, "$difficulty $draw $silent")
            assertEquals(levelRandom.log, level, "$difficulty $draw $silent")
            assertEquals(parrot.ambientSoundTime, -120)
        }
    }

    fun `the ambient timer of a parrot`() {
        val (session, _) = session(1)
        val parrot = LevelEventTestUtil.parrot(session, Vec3d(0.5, 64.0, 0.5))
        parrot.force("random", LoggedDraws(5))
        parrot.ambientSoundTime = 5
        parrot.tick()
        assertEquals(parrot.ambientSoundTime, 6)
        parrot.force("random", LoggedDraws(4))
        parrot.ambientSoundTime = 5
        parrot.tick()
        assertEquals(parrot.ambientSoundTime, -120)
        parrot.tick()
        assertEquals(parrot.ambientSoundTime, -119)
        repeat(120) { parrot.tick() }
        assertEquals(parrot.ambientSoundTime, 1)
        parrot.tick()
        assertEquals(parrot.ambientSoundTime, -120)
    }

    fun `imitation sounds`() {
        assertEquals(Parrot.imitationSound(minecraft("zombie")), minecraft("entity.parrot.imitate.zombie"))
        assertEquals(Parrot.imitationSound(minecraft("cave_spider")), minecraft("entity.parrot.imitate.spider"))
        assertEquals(Parrot.IMITATE_VOLUME, 0.7f)
        assertEquals(Parrot.IMITATED.mapTo(HashSet()) { Parrot.imitationSound(it) }.size, 41)
    }

    fun `shoulder parrots read the optional variant`() {
        val (session, _) = session()
        val player = player(session)
        assertNull(player.leftShoulderParrot)
        player.set("PLAYER_LEFT_SHOULDER_DATA", 2)
        assertEquals(player.leftShoulderParrot, Parrot.ParrotVariants.GREEN)
        player.set("PLAYER_RIGHT_SHOULDER_DATA", 99)
        assertEquals(player.rightShoulderParrot, Parrot.ParrotVariants.GREY)
        player.set("PLAYER_RIGHT_SHOULDER_DATA", -2)
        assertEquals(player.rightShoulderParrot, Parrot.ParrotVariants.RED_BLUE)
    }

    fun `sheep head eat position`() {
        val (session, _) = session()
        val sheep = spawn<Sheep>(session, "sheep")
        assertEquals(sheep.headEatPosition(0.5f), 0.0f)
        sheep.handleEvent(10)
        assertEquals(sheep.eatAnimation, 40)
        sheep.tick()
        assertEquals(sheep.eatAnimation, 39)
        sheep.force("eatAnimation", 38)
        assertEquals(sheep.headEatPosition(0.5f), 0.625f)
        assertEquals(sheep.headEatAngle(0.5f), 3.1415927f / 5.0f)
        sheep.force("eatAnimation", 20)
        assertEquals(sheep.headEatPosition(0.5f), 1.0f)
        sheep.force("eatAnimation", 2)
        assertEquals(sheep.headEatPosition(0.5f), 0.375f)
    }

    fun `goat ramming head pitch`() {
        val (session, _) = session()
        val goat = spawn<Goat>(session, "goat")
        goat.handleEvent(58)
        repeat(10) { goat.tick() }
        assertEquals(goat.lowerTick, 10)
        assertEquals(goat.rammingHeadPitch, 0.2617994f, 1.0E-4f)
        goat.data[AgeableMob.BABY] = true
        repeat(10) { goat.tick() }
        assertEquals(goat.lowerTick, 20)
        assertEquals(goat.rammingHeadPitch, 0.9162979f, 1.0E-4f)
        goat.data[AgeableMob.BABY] = false
        goat.handleEvent(59)
        goat.tick()
        assertEquals(goat.lowerTick, 18)
        assertEquals(goat.rammingHeadPitch, (27.0 * Math.PI / 180.0).toFloat(), 1.0E-4f)

        val quick = spawn<Goat>(session, "goat")
        quick.handleEvent(58)
        repeat(3) { quick.tick() }
        assertEquals(quick.lowerTick, 3)
        quick.handleEvent(59)
        quick.tick()
        assertEquals(quick.lowerTick, 1)
    }

    fun `creeper swelling`() {
        val (session, _) = session()
        val creeper = spawn<Creeper>(session, "creeper")
        creeper.force("oldSwell", 14)
        creeper.force("swell", 15)
        assertEquals(creeper.swelling(0.5f), 0.51785713f, 1.0E-7f)
    }

    fun `shulker render offset`() {
        val (session, _) = session()
        val shulker = spawn<Shulker>(session, "shulker", Vec3d(0.5, 64.0, 0.5))
        shulker.force("age", 1)
        shulker.physics.forceTeleport(Vec3d(3.2, 64.2, 0.7))
        assertVec(shulker.physics.position, 3.5, 64.0, 0.5)
        assertEquals(shulker.teleportInterp, 6)
        assertEquals(shulker.oldAttachBlock, BlockPosition(0, 64, 0))
        shulker.force("teleportInterp", 3)
        assertVec(shulker.renderOffset(0.0f)!!, -0.75, 0.0, 0.0)
    }

    fun `horse stand animation`() {
        val (session, _) = session()
        val horse = spawn<AbstractHorse>(session, "horse")
        horse.data[AbstractHorse.FLAGS_DATA] = 0x20.toByte()
        horse.tick()
        assertEquals(horse.stand, 0.45f, 1.0E-6f)
        horse.tick()
        assertEquals(horse.stand, 0.72f, 1.0E-6f)
        assertEquals(horse.eat, 0.0f)
        horse.data[AbstractHorse.FLAGS_DATA] = 0x00.toByte()
        horse.force("stand", 1.0f)
        horse.tick()
        assertEquals(horse.stand, 0.83f, 1.0E-6f)
        horse.data[AbstractHorse.FLAGS_DATA] = 0x50.toByte()
        horse.tick()
        assertEquals(horse.eat, 0.45f, 1.0E-6f)
        assertEquals(horse.mouth, 0.75f, 1.0E-6f)
    }

    fun `panda eat counter`() {
        val (session, recorder) = session()
        val panda = spawn<Panda>(session, "panda")
        panda.set("PANDA_FLAGS", 0x08.toByte())
        panda.equipment[EquipmentSlots.MAIN_HAND] = ItemStack(session.registries.item[minecraft("bamboo")]!!)
        panda.set("PANDA_EAT_TIMER", 4)
        panda.tick()
        assertEquals(recorder.spawns.count { it.type == minecraft("item") }, 0)
        assertEquals(panda.eatTimer, 5)
        panda.tick()
        assertEquals(recorder.spawns.count { it.type == minecraft("item") }, 6)
        assertEquals(panda.eatTimer, 6)
        assertEquals(panda.sitAmount, 0.3f, 1.0E-6f)
    }

    fun `panda sneeze`() {
        val (session, recorder) = session()
        val panda = spawn<Panda>(session, "panda")
        panda.set("PANDA_FLAGS", 0x02.toByte())
        panda.set("PANDA_SNEEZE_TIMER", 20)
        panda.tick()
        assertFalse(panda.isSneezing)
        assertEquals(panda.sneezeTimer, 0)
        val sneeze = recorder.spawns.single { it.type == minecraft("sneeze") }
        assertEquals(sneeze.position.y, panda.physics.eyeY - 0.1)
    }

    fun `panda sit and sneeze trackers`() {
        val (session, _) = session()
        val panda = spawn<Panda>(session, "panda")
        panda.set("PANDA_FLAGS", 0x02.toByte())
        panda.set("PANDA_SNEEZE_TIMER", 0)
        repeat(20) { panda.tick() }
        assertTrue(panda.isSneezing)
        assertEquals(panda.sneezeTimer, 20)
        panda.tick()
        assertFalse(panda.isSneezing)
        assertEquals(panda.sneezeTimer, 0)

        panda.set("PANDA_FLAGS", 0x08.toByte())
        repeat(7) { panda.tick() }
        assertEquals(panda.sitAmount, 1.0f, 1.0E-5f)
        panda.set("PANDA_FLAGS", 0x00.toByte())
        for (expected in floatArrayOf(0.81f, 0.62f, 0.43f, 0.24f, 0.05f, 0.0f)) {
            panda.tick()
            assertEquals(panda.sitAmount, expected, 1.0E-4f)
        }
    }

    fun `elytra default target`() {
        val (session, _) = session()
        val pig = spawn<LivingEntity>(session, "pig")
        val elytra = ElytraAnimation()
        elytra.tick(pig)
        assertEquals(elytra.x, 0.07853982f, 1.0E-7f)
        assertEquals(elytra.y, 0.0f)
        assertEquals(elytra.z, -0.07853982f, 1.0E-7f)
        assertEquals(elytra.x(0.0f), 0.0f)
        pig.tick()
        assertEquals(pig.elytra.x, 0.07853982f, 1.0E-7f)
    }

    fun `elytra crouching and fall flying targets`() {
        val (session, _) = session()
        val pig = spawn<LivingEntity>(session, "pig")
        fun assertTarget(x: Float, y: Float, z: Float) {
            val elytra = ElytraAnimation()
            elytra.tick(pig)
            assertEquals(elytra.x, x * 0.3f, 1.0E-6f)
            assertEquals(elytra.y, y * 0.3f, 1.0E-6f)
            assertEquals(elytra.z, z * 0.3f, 1.0E-6f)
            elytra.tick(pig)
            assertEquals(elytra.x, x * 0.51f, 1.0E-6f)
            assertEquals(elytra.x(0.5f), x * 0.405f, 1.0E-6f)
        }
        val pi = PI.toFloat()
        pig.pose = Poses.SNEAKING
        assertTarget(2.0f * pi / 9.0f, 0.08726646f, -pi / 4.0f)
        pig.isFlyingWithElytra = true
        pig.physics.velocity.put(Vec3d(0.1, 0.3, 0.0))
        assertTarget(pi / 9.0f, 0.0f, -pi / 2.0f)
        pig.physics.velocity.put(Vec3d(sqrt(0.75), -0.5, 0.0))
        val ratio = 0.646447f
        assertTarget(pi / 12.0f + ratio * (pi / 9.0f - pi / 12.0f), 0.0f, -pi / 12.0f + ratio * (pi / 12.0f - pi / 2.0f))
    }

    fun `ambient sound timer`() {
        val (session, _) = session()
        val pig = spawn<Mob>(session, "pig")
        pig.force("random", Fixed())
        pig.tick()
        assertEquals(pig.ambientSoundTime, 1)
        pig.tick()
        assertEquals(pig.ambientSoundTime, -120)
        val zombie = spawn<Mob>(session, "zombie")
        zombie.force("random", Fixed())
        repeat(2) { zombie.tick() }
        assertEquals(zombie.ambientSoundTime, -80)
        val guardian = spawn<Mob>(session, "guardian")
        guardian.force("random", Fixed())
        repeat(2) { guardian.tick() }
        assertEquals(guardian.ambientSoundTime, -160)
    }

    fun `polar bear stand`() {
        val (session, _) = session()
        val bear = spawn<PolarBear>(session, "polar_bear")
        val height = bear.dimensions.y
        bear.set("POLAR_BEAR_STANDING", true)
        repeat(3) { bear.tick() }
        assertEquals(bear.stand, 3)
        assertEquals(bear.oldStand, 2)
        assertEquals(bear.dimensions.y, height * (1.0f + 2.0f / 6.0f), 1.0E-5f)
        bear.tick()
        assertEquals(bear.stand, 4)
        assertEquals(bear.oldStand, 3)
        assertEquals(bear.stand(0.5f), 0.583333f, 1.0E-4f)
        repeat(8) { bear.tick() }
        assertEquals(bear.stand, 6)
        assertEquals(bear.stand(1.0f), 1.0f)
        bear.set("POLAR_BEAR_STANDING", false)
        repeat(9) { bear.tick() }
        assertEquals(bear.stand, 0)
        assertEquals(bear.dimensions.y, height)
    }

    fun `scale applies after the goat long jump and polar bear stand factors`() {
        val (session, _) = session()
        val goat = spawn<Goat>(session, "goat")
        goat.attributes.getOrCreate(MinecraftAttributes.SCALE).base = 1.3
        goat.data[Entity.POSE_DATA] = Poses.LONG_JUMPING
        assertEquals(goat.dimensions.y, 1.183f)
        assertEquals(goat.eyeHeight, 1.00555f)
        val bear = spawn<PolarBear>(session, "polar_bear")
        bear.attributes.getOrCreate(MinecraftAttributes.SCALE).base = 1.3
        bear.set("POLAR_BEAR_STANDING", true)
        repeat(3) { bear.tick() }
        assertEquals(bear.dimensions.y, 2.4266665f)
    }

    fun `player box follows the scale attribute`() {
        val (session, _) = session()
        val player = player(session)
        player.attributes.getOrCreate(MinecraftAttributes.SCALE).base = 2.0
        player.tick()
        val box = player.physics.aabb!!
        assertEquals(box.max.y - box.min.y, 3.6, 1.0E-6)
        assertEquals(box.max.x - box.min.x, 1.2, 1.0E-6)
    }

    fun `cat lie down amounts`() {
        val (session, _) = session()
        val cat = spawn<Cat>(session, "cat")
        cat.set("CAT_IS_LYING", true)
        cat.tick()
        assertEquals(cat.lieDown, 0.15f)
        assertEquals(cat.lieDownTail, 0.08f)
        assertEquals(cat.relaxStateOne, 0.0f)
        assertFalse(cat.lyingOnSleepingPlayer)
        cat.set("CAT_IS_LYING", false)
        cat.tick()
        assertEquals(cat.lieDown, 0.0f)
        assertEquals(cat.oldLieDown, 0.15f)

        val lying = spawn<Cat>(session, "cat")
        lying.set("CAT_IS_LYING", true)
        lying.tick()
        lying.tick()
        assertEquals(lying.lieDown, 0.30f, 1.0E-5f)
        assertEquals(lying.oldLieDown + 0.5f * (lying.lieDown - lying.oldLieDown), 0.225f, 1.0E-5f)
        assertEquals(lying.oldLieDownTail + 0.5f * (lying.lieDownTail - lying.oldLieDownTail), 0.12f, 1.0E-5f)
        repeat(5) { lying.tick() }
        assertEquals(lying.lieDown, 1.0f, 1.0E-5f)
        assertEquals(lying.lieDownTail, 0.56f, 1.0E-5f)
    }

    fun `fox eat particles use the table sine look vector`() {
        val (session, recorder) = session()
        val fox = spawn<Fox>(session, "fox")
        fox.forceRotate(EntityRotation(57.29578f, 0.0f))
        fox.equipment[EquipmentSlots.MAIN_HAND] = ItemStack(session.registries.item[minecraft("stone")]!!)
        assertTrue(fox.handleEvent(45))
        val spawns = recorder.spawns.filter { it.type == minecraft("item") }
        assertEquals(spawns.size, 8)
        val angle = -57.29578f * VanillaMath.DEGREES_TO_RADIANS
        for (spawn in spawns) assertVec(spawn.position, VanillaMath.sin(angle) / 2.0, 0.0, VanillaMath.cos(angle) / 2.0, 0.0)
    }

    fun `fox eat particles at right angles use pinned table values`() {
        val (session, recorder) = session()
        val fox = spawn<Fox>(session, "fox")
        fox.forceRotate(EntityRotation(90.0f, 90.0f))
        fox.equipment[EquipmentSlots.MAIN_HAND] = ItemStack(session.registries.item[minecraft("stone")]!!)
        fox.random = Fixed()
        assertTrue(fox.handleEvent(45))
        val spawns = recorder.spawns.filter { it.type == minecraft("item") }
        assertEquals(spawns.size, 8)
        for (spawn in spawns) {
            assertEquals(spawn.position, Vec3d.EMPTY)
            assertEquals(spawn.velocity, Vec3d(-(0.5 * 0.1 + 0.1), 0.05, 0.0))
        }
    }

    fun `fox interest and crouch trackers`() {
        val (session, _) = session()
        val fox = spawn<Fox>(session, "fox")
        fox.set("FOX_FLAGS", (0x08 or 0x04).toByte())
        fox.tick()
        fox.tick()
        assertEquals(fox.oldInterested, 0.4f, 1.0E-5f)
        assertEquals(fox.interested, 0.64f, 1.0E-5f)
        assertEquals(fox.headRoll(1.0f), 0.221168f, 1.0E-4f)
        assertEquals(fox.crouch, 0.4f, 1.0E-5f)
        fox.set("FOX_FLAGS", 0x04.toByte())
        fox.tick()
        assertEquals(fox.crouch, 0.6f, 1.0E-5f)
        fox.set("FOX_FLAGS", 0x00.toByte())
        fox.tick()
        assertEquals(fox.crouch, 0.0f, 1.0E-5f)

        fox.set("FOX_FLAGS", 0x04.toByte())
        for (expected in listOf(0.2f, 0.4f, 0.6f)) {
            fox.tick()
            assertEquals(fox.crouch, expected, 1.0E-5f)
        }
        fox.set("FOX_FLAGS", 0x00.toByte())
        fox.tick()
        assertEquals(fox.crouch, 0.0f, 1.0E-5f)
    }

    fun `camel pose time and transition`() {
        val (session, _) = session()
        val camel = spawn<Camel>(session, "camel")
        session.world.updateTime(1000L)
        camel.lastPoseTick = -1000L
        assertEquals(camel.poseTime, 0L)
        assertTrue(camel.isCamelSitting)
        assertTrue(camel.inPoseTransition)
        camel.lastPoseTick = 947L
        assertEquals(camel.poseTime, 53L)
        assertFalse(camel.isCamelSitting)
        assertFalse(camel.inPoseTransition)
    }

    fun `chicken flap in the air`() {
        val (session, _) = session()
        val chicken = spawn<Chicken>(session, "chicken", Vec3d(0.0, 100.0, 0.0))
        chicken.tick()
        assertEquals(chicken.flap.speed, 1.0f)
        assertEquals(chicken.flap.flap, 1.8f, 1.0E-6f)
        assertEquals(chicken.flap.oldFlap, 0.0f)
    }

    fun `rabbit jump and idle`() {
        val (session, _) = session()
        val rabbit = spawn<Rabbit>(session, "rabbit")
        rabbit.force("random", Fixed(int = 7))
        rabbit.tick()
        assertTrue(rabbit.idleHeadTilt.started)
        rabbit.handleEvent(1)
        rabbit.tick()
        assertEquals(rabbit.jumpTicks, 1)
        rabbit.tick()
        assertTrue(rabbit.hop.started)
        assertFalse(rabbit.idleHeadTilt.started)
        repeat(14) { rabbit.tick() }
        assertEquals(rabbit.jumpDuration, 0)
        assertEquals(rabbit.jumpTicks, 0)
    }

    fun `villager unhappy counter`() {
        val (session, _) = session()
        val villager = spawn<Villager>(session, "villager")
        villager.unhappyTimer = 2
        repeat(3) { villager.tick() }
        assertEquals(villager.unhappyTimer, 0)
    }

    fun `creeper swell follows the fuse state`() {
        val (session, _) = session()
        val creeper = spawn<Creeper>(session, "creeper")
        creeper.set("CREEPER_STATE", 1)
        repeat(2) { creeper.tick() }
        assertEquals(creeper.swell, 2)
        assertEquals(creeper.oldSwell, 1)
        creeper.set("CREEPER_STATE", -1)
        repeat(5) { creeper.tick() }
        assertEquals(creeper.swell, 0)
    }

    fun `ender pearl bursts on an entity hit`() {
        val (session, recorder) = session()
        spawn<LivingEntity>(session, "pig", Vec3d(3.0, 0.0, 0.0), 4)
        val pearl = spawn<Projectile>(session, "ender_pearl", Vec3d(0.0, 0.3, 0.0))
        pearl.physics.velocity.put(Vec3d(4.0, 0.03, 0.0))
        pearl.tick()
        assertEquals(pearl.physics.position.x, 2.55, 1.0E-6)
        assertEquals(recorder.spawns.count { it.type == minecraft("portal") }, 32)
        assertNull(pearl.lastDeflectedBy)
    }

    fun `owner is not hit before the projectile left it`() {
        val (session, _) = session()
        val owner = spawn<LivingEntity>(session, "pig", Vec3d(3.0, 0.0, 0.0), 4)
        val snowball = spawn<Projectile>(session, "snowball", Vec3d(2.0, 0.3, 0.0))
        snowball.owner = owner
        snowball.physics.velocity.put(Vec3d(4.0, 0.03, 0.0))
        snowball.tick()
        assertEquals(snowball.physics.position.x, 2.0 + 4.0 * 0.99f.toDouble(), 1.0E-9)
    }

    fun `arrow stops at a mob and is discarded by a boat`() {
        val (session, _) = session()
        spawn<LivingEntity>(session, "pig", Vec3d(3.0, 0.0, 0.0), 4)
        val arrow = spawn<AbstractArrow>(session, "arrow", Vec3d(0.0, 0.3, 0.0))
        arrow.physics.velocity.put(Vec3d(4.0, 0.0, 0.0))
        arrow.tick()
        assertEquals(arrow.physics.position.x, 2.55, 1.0E-6)
        assertFalse(arrow.removed)
        assertFalse(arrow.inGround)

        val (other, _) = session()
        spawn<Entity>(other, "oak_boat", Vec3d(3.0, 0.0, 0.0), 4)
        val second = spawn<AbstractArrow>(other, "arrow", Vec3d(0.0, 0.3, 0.0))
        second.physics.velocity.put(Vec3d(4.0, 0.0, 0.0))
        second.tick()
        assertTrue(second.removed)
    }

    fun `piercing arrow passes a mob`() {
        val (session, _) = session()
        spawn<LivingEntity>(session, "pig", Vec3d(3.0, 0.0, 0.0), 4)
        val arrow = spawn<AbstractArrow>(session, "arrow", Vec3d(0.0, 0.3, 0.0))
        arrow.pierce = 1
        arrow.physics.velocity.put(Vec3d(4.0, 0.0, 0.0))
        arrow.tick()
        assertEquals(arrow.physics.position.x, 4.0, 1.0E-9)
        assertFalse(arrow.removed)
    }

    fun `arrow records the owner last hurt mob`() {
        val (session, _) = session()
        val owner = spawn<LivingEntity>(session, "pig", Vec3d(-5.0, 0.0, 0.0), 3)
        val target = spawn<LivingEntity>(session, "pig", Vec3d(3.0, 0.0, 0.0), 4)
        val arrow = spawn<AbstractArrow>(session, "arrow", Vec3d(0.0, 0.3, 0.0))
        arrow.owner = owner
        arrow.physics.velocity.put(Vec3d(4.0, 0.0, 0.0))
        assertNull(owner.lastHurtMob)
        arrow.tick()
        assertEquals(owner.lastHurtMob, target)
    }

    fun `arrow skips a player its player owner cannot harm`() {
        val (session, _) = session()
        val team = Team("blue", friendlyFire = false)
        session.scoreboard.teams[team.name] = team
        val owner = player(session, 3, "Owner").apply { forceTeleport(Vec3d(-5.0, 0.0, 0.0)) }
        session.scoreboard.join(team, owner.additional.name)
        val target = player(session, 4, "Target").apply { forceTeleport(Vec3d(3.0, 0.0, 0.0)) }
        val shoot = {
            val arrow = spawn<AbstractArrow>(session, "arrow", Vec3d(0.0, 0.3, 0.0))
            arrow.owner = owner
            arrow.physics.velocity.put(Vec3d(4.0, 0.0, 0.0))
            arrow.tick()
            arrow.removed = true
            arrow.physics.position.x
        }
        assertTrue(shoot() < 3.0)
        session.scoreboard.join(team, target.additional.name)
        assertEquals(shoot(), 4.0, 1.0E-9)
        team.friendlyFire = true
        assertTrue(shoot() < 3.0)
    }

    fun `hurting projectiles skip entities with physics disabled`() {
        val (session, _) = session()
        val pig = spawn<LivingEntity>(session, "pig", Vec3d(3.0, 0.0, 0.0), 4)
        pig.noPhysics = true
        for (type in listOf("fireball", "wind_charge")) {
            val projectile = spawn<Projectile>(session, type, Vec3d(0.0, 0.3, 0.0))
            projectile.physics.velocity.put(Vec3d(4.0, 0.0, 0.0))
            projectile.tick()
            assertTrue(projectile.physics.position.x > 3.5, type)
            projectile.removed = true
        }
    }

    fun `shulker peek pushes physics entities in the swept box`() {
        val (session, _) = session(1)
        val shulker = spawn<Shulker>(session, "shulker", Vec3d(0.5, 64.0, 0.5))
        val top = spawn<LivingEntity>(session, "pig", Vec3d(0.5, 65.0, 0.5))
        val ghost = spawn<LivingEntity>(session, "pig", Vec3d(0.5, 65.0, 0.5))
        ghost.noPhysics = true
        val side = spawn<LivingEntity>(session, "pig", Vec3d(1.2, 63.5, 0.5))
        shulker.set("SHULKER_PEEK", 100.toByte())
        shulker.tick()
        assertTrue(top.physics.position.y > 65.0)
        assertEquals(ghost.physics.position.y, 65.0)
        assertEquals(side.physics.position.y, 63.5)
    }

    /** The session ticker sends the movement packets after the entity ticks, so they carry a push from an entity ticked after the player. */
    fun `movement packets go out after every entity tick`() {
        val (session, _) = session(1)
        session.world.loaded = true
        val shulker = spawn<Shulker>(session, "shulker", Vec3d(0.5, 64.0, 0.5))
        val player = session.spawn(y = 65.0)
        session.packets()
        player.forceTick()
        assertTrue(session.packets().none { it is PositionC2SP || it is PositionRotationC2SP })
        // the player already ticked: the client tick skips it and only ticks the shulker, which still pushes it
        player.removed = true
        shulker.set("SHULKER_PEEK", 100.toByte())
        try {
            clientTick(session)
        } finally {
            player.removed = false
        }
        val pushed = player.physics.position.y
        assertTrue(pushed > 65.0)
        val sent = session.packets().mapNotNull { (it as? PositionC2SP)?.position ?: (it as? PositionRotationC2SP)?.position }.single()
        assertEquals(sent.y, pushed)
    }

    /** The entity and block entity ticks run on worker threads; the movement send waits for the slowest of them. */
    fun `movement packets wait for slow entity and block entity ticks`() {
        val (session, _) = session(1)
        session.world.loaded = true
        val player = session.spawn(y = 65.0)
        player.forceTick()
        session.packets()
        val slow = object : Projectile(session, session.registries.entityType[minecraft("snowball")]!!, EntityData(session), Vec3d(0.5, 64.0, 0.5), EntityRotation.EMPTY) {
            override fun tick() {
                Thread.sleep(200)
                player.forceTeleport(Vec3d(0.5, 70.0, 0.5))
            }
        }
        slow.init()
        session.world.entities.add(null, null, slow)
        val position = BlockPosition(1, 64, 1)
        val state = session.state("stone")
        session.world[position] = state
        session.world.chunks[position.chunkPosition]!![position.sectionHeight]!!.entities[position.inSectionPosition] = object : BlockEntity(session, position, state) {
            override fun tick() {
                Thread.sleep(200)
                player.forceTeleport(Vec3d(3.5, player.physics.position.y, 0.5))
            }
        }
        // the player already ticked: the client tick skips it, so only the slow ticks move it
        player.removed = true
        try {
            clientTick(session)
        } finally {
            player.removed = false
        }
        val sent = session.packets().mapNotNull { (it as? PositionC2SP)?.position ?: (it as? PositionRotationC2SP)?.position }.single()
        assertEquals(sent, Vec3d(3.5, 70.0, 0.5))
    }

    /** One client tick through the session ticker's own task list. */
    private fun clientTick(session: PlaySession) {
        val ticker = SessionTicker(session).apply { init() }
        val paused = TickTimer.GAME.paused
        try {
            TickTimer.GAME.paused = false
            SessionTicker::class.java.getDeclaredMethod("tick").apply { isAccessible = true }.invoke(ticker)
        } finally {
            TickTimer.GAME.paused = paused
        }
    }

    fun `phantom flap sound ignores the silent flag`() {
        val (session, _) = session()
        val phantom = spawn<Phantom>(session, "phantom")
        phantom.set("ENTITY_SILENT", true)
        phantom.force("random", Fixed())
        var age = 0
        while (!(phantom.flap(age) > 0.0f && phantom.flap(age + 1) <= 0.0f)) age++
        phantom.age = age
        phantom.tick()
        val audio = session.world.audio as LevelEventTestUtil.Audio
        val sound = audio.started.filterIsInstance<EntityFollowingSound>().single()
        assertEquals(sound.sound, minecraft("entity.phantom.flap"))
        assertEquals(sound.category, SoundCategories.HOSTILE)
        assertEquals(sound.entity, phantom)
        val expected = 0.95f + 0.5f * 0.05f
        assertEquals(sound.volume, expected)
        assertEquals(sound.pitch, expected)
        assertTrue(sound.canPlay())
    }

    fun `trident deals damage once`() {
        val (session, _) = session()
        spawn<LivingEntity>(session, "pig", Vec3d(3.0, 0.0, 0.0), 4)
        val trident = spawn<ThrownTrident>(session, "trident", Vec3d(0.0, 0.3, 0.0))
        trident.physics.velocity.put(Vec3d(4.0, 0.0, 0.0))
        trident.tick()
        assertTrue(trident.dealtDamage)
        assertEquals(trident.physics.position.x, 2.55, 1.0E-6)
        trident.physics.forceTeleport(Vec3d(0.0, 0.3, 0.0))
        trident.physics.velocity.put(Vec3d(4.0, 0.0, 0.0))
        trident.tick()
        assertEquals(trident.physics.position.x, 4.0, 1.0E-9)
        assertTrue(trident.rendersAt(1.0E9, 1.0))
    }

    fun `wind charge and breeze deflection`() {
        val (session, _) = session()
        val breeze = spawn<Breeze>(session, "breeze")
        val charge = spawn<WindCharge>(session, "wind_charge", Vec3d(50.0, 0.0, 0.0))
        assertFalse(breeze.deflects(charge))
        val box = charge.physics.aabb!!
        assertEquals(box.min.y, -0.15f.toDouble(), 1.0E-9)
    }

    fun `render distance rules`() {
        val (session, _) = session()
        val snowball = spawn<Entity>(session, "snowball")
        assertFalse(snowball.rendersAt(12.0, 1.0))
        assertTrue(snowball.rendersAt(12.25, 1.0))
        assertTrue(snowball.rendersAt(63.9 * 63.9, 1.0))
        assertFalse(snowball.rendersAt(64.0 * 64.0, 1.0))
        snowball.force("age", 2)
        assertTrue(snowball.rendersAt(12.0, 1.0))

        val arrow = spawn<Entity>(session, "arrow")
        assertTrue(arrow.rendersAt(319.0 * 319.0, 1.0))
        assertFalse(arrow.rendersAt(320.0 * 320.0, 1.0))
        assertTrue(arrow.rendersAt(320.0 * 320.0, 1.5))

        val bullet = spawn<Entity>(session, "shulker_bullet")
        assertTrue(bullet.rendersAt(16383.0, 1.0))
        assertFalse(bullet.rendersAt(16384.0, 1.0))
        assertFalse(bullet.isOnFire)

        val bobber = spawn<Entity>(session, "fishing_bobber")
        assertTrue(bobber.rendersAt(4095.0, 1.0))
        assertFalse(bobber.rendersAt(4096.0, 1.0))

        val rocket = spawn<Entity>(session, "firework_rocket")
        assertTrue(rocket.rendersAt(4095.0, 1.0))
        assertFalse(rocket.rendersAt(4096.0, 1.0))

        val skull = spawn<Entity>(session, "wither_skull")
        assertFalse(skull.isOnFire)
        assertTrue(skull.rendersAt(79.0 * 79.0, 1.0))
        assertFalse(skull.rendersAt(81.0 * 81.0, 1.0))

        val phantom = spawn<Entity>(session, "phantom")
        assertTrue(phantom.rendersAt(1.0E9, 1.0))
    }

    fun `baby flag refreshes the dimensions`() {
        val (session, _) = session()
        val pig = spawn<LivingEntity>(session, "pig")
        val adult = pig.physics.aabb!!
        pig.data[AgeableMob.BABY] = true
        val baby = pig.physics.aabb!!
        assertTrue(baby.max.y - baby.min.y < adult.max.y - adult.min.y)
    }

    fun `sniffer digging needs a visible block below`() {
        val (session, recorder) = session(1)
        val below = BlockPosition(0, 0, 2)
        session.world[below] = session.registries.block[minecraft("barrier")]!!.states.default
        val sniffer = spawn<Sniffer>(session, "sniffer", Vec3d(0.5, 1.0, 0.5))
        sniffer.set("STATE", Sniffer.States.DIGGING)
        sniffer.age = 40
        sniffer.tick()
        assertEquals(recorder.spawns.count { it.type == minecraft("block") }, 0)
        session.world[below] = session.registries.block[minecraft("stone")]!!.states.default
        sniffer.tick()
        val blocks = recorder.spawns.filter { it.type == minecraft("block") }
        assertEquals(blocks.size, 30)
        assertTrue(blocks.all { (it.data as BlockParticleData).blockState?.block?.identifier == minecraft("stone") })
    }

    fun `breeze ground particles check visibility and air fallback`() {
        fun blocks(inside: String, pose: Poses): List<BlockParticleData> {
            val (session, recorder) = session(1)
            session.world[BlockPosition(0, 1, 0)] = session.registries.block[minecraft(inside)]!!.states.default
            session.world[BlockPosition(0, 0, 0)] = session.registries.block[minecraft("stone")]!!.states.default
            val breeze = spawn<Breeze>(session, "breeze", Vec3d(0.5, 1.0, 0.5))
            if (pose != Poses.STANDING) breeze.set("ENTITY_POSE", pose)
            breeze.tick()
            return recorder.spawns.filter { it.type == minecraft("block") }.map { it.data as BlockParticleData }
        }

        assertTrue(blocks("barrier", Poses.STANDING).isEmpty())
        val standing = blocks("air", Poses.STANDING)
        assertEquals(standing.size, 1)
        assertEquals(standing[0].blockState?.block?.identifier, minecraft("stone"))
        val jump = blocks("barrier", Poses.LONG_JUMPING)
        assertEquals(jump.size, 3)
        assertTrue(jump.all { it.blockState?.block?.identifier == minecraft("barrier") })
        val jumpAir = blocks("air", Poses.LONG_JUMPING)
        assertEquals(jumpAir.size, 3)
        assertTrue(jumpAir.all { it.blockState?.block?.identifier == minecraft("stone") })
    }

    fun `squid heading uses the approximate arctangent`() {
        val (session, _) = session(1)
        val water = IT.REGISTRIES.block[WaterFluid]!!.unsafeCast<FluidBlock>().states.withProperties(FluidBlock.LEVEL to 0)
        session.world.fill(BlockPosition(-5, 0, -5), BlockPosition(5, 8, 5), water)
        val squid = spawn<Squid>(session, "squid", Vec3d(0.5, 4.0, 0.5))
        squid.physics.velocity.put(Vec3d(1.0, 0.2, 0.5))
        squid.tick()
        val velocity = squid.physics.velocity
        val heading = -ApproxMath.atan2(velocity.x, velocity.z).toFloat() * 180.0f / VanillaMath.PI
        val yaw = heading * 0.1f
        val pitch = (-ApproxMath.atan2(sqrt(velocity.x * velocity.x + velocity.z * velocity.z), velocity.y).toFloat() * 180.0f / VanillaMath.PI) * 0.1f
        assertNotEquals((-ApproxMath.atan2(velocity.x, velocity.z).toFloat() * (180.0 / Math.PI).toFloat()) * 0.1f, yaw)
        assertEquals(squid.bodyYaw, yaw, 0.0f)
        assertEquals(squid.physics.rotation.yaw, yaw, 0.0f)
        assertEquals(squid.bodyPitch, pitch, 0.0f)

        squid.bodyYaw = 1000.0f
        squid.tick()
        val turned = 1000.0f + (-ApproxMath.atan2(squid.physics.velocity.x, squid.physics.velocity.z).toFloat() * 180.0f / VanillaMath.PI - 1000.0f) * 0.1f
        assertEquals(squid.bodyYaw, turned, 0.0f)
        assertEquals(squid.physics.rotation.yaw, turned, 0.0f)
    }

    fun `projectile hurtability follows the damage and entity rules`() {
        val (session, _) = session()
        val arrowType = DamageType(minecraft("arrow"), 0.1, "arrow", "never")
        val fireType = DamageType(minecraft("in_fire"), 0.1, "inFire", "never")
        val bypassType = DamageType(minecraft("out_of_world"), 0.0, "outOfWorld", "never")
        session.registries.damageType.add(5000, arrowType)
        session.registries.damageType.add(5001, fireType)
        session.registries.damageType.add(5002, bypassType)
        session.tags = TagManager(
            mapOf(
                minecraft("damage_type") to TagList(
                    mapOf(
                        minecraft("is_fire") to Tag<RegistryItem>(setOf(fireType, bypassType)),
                        minecraft("bypasses_invulnerability") to Tag<RegistryItem>(setOf(bypassType)),
                    )
                )
            )
        )
        fun arrow(owner: Entity? = null) = DamageSource(arrowType, owner)

        val crystal = spawn<EndCrystal>(session, "end_crystal")
        assertTrue(ProjectileMotion.hurts(crystal, null, DamageSource(arrowType)))
        assertTrue(ProjectileMotion.hurts(crystal, null, DamageSource(bypassType)))
        val dragon = spawn<EnderDragon>(session, "ender_dragon")
        assertFalse(ProjectileMotion.hurts(crystal, dragon, DamageSource(arrowType, dragon)))

        val frame = spawn<ItemFrame>(session, "item_frame")
        assertTrue(ProjectileMotion.hurts(frame, null, DamageSource(arrowType)))
        session.player.testEntryGamemode(Gamemodes.CREATIVE)
        assertTrue(ProjectileMotion.hurts(frame, session.player, arrow(session.player)))
        assertTrue(ProjectileMotion.hurts(frame, null, DamageSource(bypassType)))
        session.player.testEntryGamemode(Gamemodes.SURVIVAL)

        val painting = spawn<Painting>(session, "painting")
        assertTrue(ProjectileMotion.hurts(painting, null, DamageSource(arrowType)))
        val knot = spawn<LeashFenceKnotEntity>(session, "leash_knot")
        assertTrue(ProjectileMotion.hurts(knot, null, DamageSource(arrowType)))

        val cushion = spawn<Cushion>(session, "cushion")
        assertTrue(ProjectileMotion.hurts(cushion, session.player, arrow(session.player)))
        session.player.abilities = session.player.abilities.copy(mayBuild = false)
        assertFalse(ProjectileMotion.hurts(cushion, session.player, arrow(session.player)))
        session.player.abilities = session.player.abilities.copy(mayBuild = true)

        val item = spawn<ItemEntity>(session, "item")
        val stone = ItemStack(session.registries.item[minecraft("stone")]!!)
        item.data[ItemEntity.ITEM_DATA] = stone
        assertTrue(ProjectileMotion.hurts(item, null, DamageSource(arrowType)))
        item.data[ItemEntity.ITEM_DATA] = ItemStack(stone.item, components = ItemComponents(mapOf(minecraft("damage_resistant") to mapOf("types" to Codecs.IdSet(null, intArrayOf(5000))))))
        assertFalse(ProjectileMotion.hurts(item, null, DamageSource(arrowType)))
        item.data[ItemEntity.ITEM_DATA] = ItemStack(stone.item, components = ItemComponents(mapOf(minecraft("damage_resistant") to mapOf("types" to Codecs.IdSet(null, intArrayOf(5001))))))
        assertFalse(ProjectileMotion.hurts(item, null, DamageSource(fireType)))
        assertTrue(ProjectileMotion.hurts(item, null, DamageSource(bypassType)))

        val orb = spawn<ExperienceOrb>(session, "experience_orb")
        assertTrue(ProjectileMotion.hurts(orb, null, DamageSource(arrowType)))
    }

    fun `projectile block hit skips air blocks`() {
        val session = session(1).first
        val position = BlockPosition(0, 64, 0)
        var hits = 0
        val projectile = object : Projectile(session, session.registries.entityType[minecraft("snowball")]!!, EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY) {
            fun dispatch(block: ProjectileMotion.BlockHit) = handleHit(Hit(block.position, block, null))
            override fun onHitBlock(hit: ProjectileMotion.BlockHit) {
                hits++
            }
        }
        session.world[position] = session.registries.block[minecraft("air")]!!.states.default
        projectile.dispatch(ProjectileMotion.BlockHit(Vec3d(0.5, 64.5, 0.5), position))
        assertEquals(hits, 0)
        session.world[position] = session.registries.block[minecraft("stone")]!!.states.default
        projectile.dispatch(ProjectileMotion.BlockHit(Vec3d(0.5, 64.5, 0.5), position))
        assertEquals(hits, 1)
    }

    fun `projectile hit handles null hits and blocks`() {
        val session = session(1).first
        var hits = 0
        val projectile = object : Projectile(session, session.registries.entityType[minecraft("snowball")]!!, EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY) {
            fun dispatch(hit: Hit?) = handleHit(hit)
            override fun onHitBlock(hit: ProjectileMotion.BlockHit) {
                hits++
            }
        }
        val position = Vec3d(0.5, 64.5, 0.5)
        assertFalse(projectile.dispatch(null))
        assertFalse(projectile.dispatch(Projectile.Hit(position, null, null)))
        assertFalse(projectile.dispatch(Projectile.Hit(position, ProjectileMotion.BlockHit(position), null)))
        assertEquals(hits, 0)
        assertFalse(projectile.dispatch(Projectile.Hit(position, ProjectileMotion.BlockHit(position, border = true), null)))
        assertEquals(hits, 1)
    }

    fun `no clip arrows keep the arrow movement path`() {
        val (session, _) = session(1)
        for (x in 0..3) session.world[BlockPosition(x, 64, 0)] = session.registries.block[minecraft("stone")]!!.states.default
        val arrow = spawn<AbstractArrow>(session, "arrow", Vec3d(0.5, 64.5, 0.5))
        arrow.set("ABSTRACT_ARROW_FLAGS", 0x02.toByte())
        assertTrue(arrow.noPhysics)
        arrow.physics.velocity.put(Vec3d(3.0, 0.0, 0.0))
        arrow.tick()
        assertEquals(arrow.physics.position, Vec3d(3.5, 64.5, 0.5))
        assertFalse(arrow.inGround)
        assertEquals(arrow.physics.velocity.x, 3.0 * AbstractArrow.AIR_DRAG, 1.0E-12)
    }

    fun `loyalty tridents return on the no physics arrow path`() {
        val (session, _) = session(1)
        val owner = spawn<ItemEntity>(session, "item", Vec3d(30.5, 64.5, 0.5))
        val trident = spawn<ThrownTrident>(session, "trident", Vec3d(0.5, 64.5, 0.5))
        trident.owner = owner
        trident.set("THROWN_TRIDENT_LOYALTY_LEVEL", 1.toByte())
        trident.inGround = true
        for (x in 0..2) session.world[BlockPosition(x, 64, 0)] = session.registries.block[minecraft("stone")]!!.states.default
        repeat(5) { trident.tick() }
        assertEquals(trident.returnTicks, 0)
        trident.tick()
        assertEquals(trident.returnTicks, 1)
        assertTrue(trident.noPhysics)
        assertTrue(trident.physics.position.x > 0.5)
        assertTrue(trident.physics.velocity.x > 0.0)
        repeat(10) { trident.tick() }
        assertEquals(trident.returnTicks, 11)
        assertTrue(trident.physics.position.x > 1.0)
        assertTrue(trident.noPhysics)
    }

    fun `vex disables physics during the living tick`() {
        val (session, _) = session()
        val vex = spawn<Vex>(session, "vex")
        var duringTick: Boolean? = null
        vex.force("random", object : Random() {
            override fun nextInt(bound: Int): Int {
                duringTick = vex.noPhysics
                return 0
            }
        })
        vex.tick()
        assertEquals(duringTick, true)
        assertFalse(vex.noPhysics)
        assertFalse(vex.hasGravity)
    }

    fun `ravager movement speed updates in the movement step`() {
        val (session, _) = session()
        val ravager = spawn<Ravager>(session, "ravager")
        val speed = ravager.attributes.getOrCreate(MinecraftAttributes.MOVEMENT_SPEED)
        speed.base = 0.0
        ravager.tick()
        assertEquals(speed.base, 0.03, 1.0E-9)
        ravager.handleEvent(4)
        ravager.tick()
        assertEquals(speed.base, 0.0, 0.0)
    }

    fun `no physics entities move through blocks`() {
        val (session, _) = session(1)
        val stone = session.registries.block[minecraft("stone")]!!.states.default
        for (x in 1..3) session.world[BlockPosition(x, 64, 0)] = stone
        val pig = spawn<LivingEntity>(session, "pig", Vec3d(0.5, 64.0, 0.5))
        pig.physics.move(Vec3d(3.0, 0.0, 0.0))
        assertTrue(pig.physics.horizontalCollision)
        assertTrue(pig.physics.position.x < 1.0)
        pig.physics.forceTeleport(Vec3d(0.5, 64.0, 0.5))
        pig.noPhysics = true
        pig.physics.move(Vec3d(3.0, 0.0, 0.0))
        assertFalse(pig.physics.horizontalCollision)
        assertEquals(pig.physics.position, Vec3d(3.5, 64.0, 0.5))
    }

    fun `muted mob sound draws stay in the entity random`() {
        val (session, _) = session()
        val cat = spawn<Cat>(session, "cat")
        cat.set("CAT_IS_LYING", true)
        var catFloats = 0
        cat.force("random", object : Random() {
            override fun nextInt(bound: Int) = 0
            override fun nextFloat(): Float {
                catFloats++
                return 0.5f
            }

            override fun nextDouble() = 0.5
            override fun nextGaussian() = 0.0
        })
        cat.tick()
        assertEquals(catFloats, 2)

        val fox = spawn<Fox>(session, "fox")
        fox.set("FOX_FLAGS", 0x80.toByte())
        var foxFloats = 0
        fox.force("random", object : Random() {
            override fun nextInt(bound: Int) = 0
            override fun nextFloat(): Float {
                foxFloats++
                return 0.01f
            }

            override fun nextDouble() = 0.5
            override fun nextGaussian() = 0.0
        })
        fox.tick()
        assertEquals(foxFloats, 3)

        val slime = spawn<Slime>(session, "slime")
        var slimeFloats = 0
        slime.force("random", object : Random() {
            override fun nextInt(bound: Int) = 0
            override fun nextFloat(): Float {
                slimeFloats++
                return 0.5f
            }

            override fun nextDouble() = 0.5
            override fun nextGaussian() = 0.0
        })
        slime.setOnGround(true)
        slime.tick()
        val width = slime.dimensions.x
        val expectedParticles = generateSequence(0) { it + 1 }.takeWhile { it < width * 2.0f * 16.0f }.count()
        assertEquals(slimeFloats, expectedParticles * 2 + 2)
    }

    fun `baby squid refreshes its box`() {
        val (session, _) = session()
        val squid = spawn<Squid>(session, "squid", Vec3d(0.5, 4.0, 0.5))
        val adult = squid.physics.aabb!!.max.x - squid.physics.aabb!!.min.x
        squid.data[AgeableMob.BABY] = true
        val baby = squid.physics.aabb!!.max.x - squid.physics.aabb!!.min.x
        assertEquals(baby, squid.dimensions.x.toDouble(), 1.0E-6)
        assertTrue(baby < adult)
    }

    fun `dolphin trail draws one scale per tick`() {
        val (session, particles) = session(1)
        if (session.registries.particleType[minecraft("dolphin")] == null) session.registries.particleType.add(null, ParticleType(minecraft("dolphin")))
        val water = IT.REGISTRIES.block[WaterFluid]!!.unsafeCast<FluidBlock>().states.withProperties(FluidBlock.LEVEL to 0)
        session.world.fill(BlockPosition(-5, 0, -5), BlockPosition(5, 8, 5), water)
        val dolphin = spawn<Entity>(session, "dolphin", Vec3d(0.5, 4.0, 0.5))
        dolphin.random = Random(1)
        dolphin.physics.submersion.tick()
        dolphin.physics.velocity.put(Vec3d(0.0, 0.0, 0.3))
        dolphin.tick()
        val trail = particles.spawns.filter { it.type == minecraft("dolphin") }
        assertEquals(trail.size, 4)
        assertEquals(trail[0].position.z + trail[1].position.z, trail[2].position.z + trail[3].position.z, 1.0E-9)
    }

    fun `muted ambient sound draws voice pitch`() {
        val (session, _) = session()
        val pig = spawn<Mob>(session, "pig")
        var floats = 0
        pig.force("random", object : Random() {
            override fun nextInt(bound: Int) = 0
            override fun nextFloat(): Float {
                floats++
                return 0.5f
            }

            override fun nextDouble() = 0.5
            override fun nextGaussian() = 0.0
        })
        pig.tick()
        assertEquals(floats, 0)
        pig.tick()
        assertEquals(floats, 2)
    }

    fun `fish out of water hop draws voice pitch`() {
        val (session, _) = session()
        val cod = spawn<Entity>(session, "cod")
        cod.physics.onGround = true
        cod.physics.force("verticalCollision", true)
        val values = floatArrayOf(0.25f, 0.75f, 0.0f, 0.5f)
        var draws = 0
        cod.force("random", object : Random() {
            override fun nextFloat() = values[draws++ % values.size]
            override fun nextInt(bound: Int) = 0
            override fun nextDouble() = 0.5
            override fun nextGaussian() = 0.0
        })
        cod.tick()
        assertEquals(draws, 4)
        assertEquals(cod.physics.velocity.x, -0.025f.toDouble() * 0.98, 1.0E-12)
        assertEquals(cod.physics.velocity.z, 0.025f.toDouble() * 0.98, 1.0E-12)
    }

    fun `projectile hits ender dragon parts`() {
        val (session, _) = session()
        val dragon = spawn<EnderDragon>(session, "ender_dragon", Vec3d(0.0, 70.0, 0.0), 40)
        dragon.set("ENDER_DRAGON_PHASE", 0)
        dragon.tick()
        val arrow = spawn<AbstractArrow>(session, "arrow", Vec3d(0.0, 70.5, -10.0))
        arrow.physics.velocity.put(Vec3d(0.0, 0.0, 4.0))
        arrow.tick()
        assertEquals(arrow.physics.position.z, dragon.head.physics.aabb!!.min.z, 1.0E-6)
    }

    fun `projectile starting inside a block runs the block hook`() {
        val (session, _) = session(1)
        val target = BlockPosition(10, 64, 5)
        session.world[target] = IT.REGISTRIES.block[MinecraftBlocks.TARGET]!!.states.default
        val snowball = spawn<Projectile>(session, "snowball", Vec3d(10.5, 64.5, 5.5))
        snowball.physics.velocity.put(Vec3d(0.5, 0.0, 0.0))
        snowball.tick()
        assertEquals(session.world[target]!![BlockProperties.REDSTONE_POWER], 15)
        assertEquals(snowball.physics.position.x, 10.500495, 1.0E-6)
    }

    fun `ender dragon breath uses the normalized look vector`() {
        val (session, recorder) = session()
        val dragon = spawn<EnderDragon>(session, "ender_dragon")
        dragon.set("ENDER_DRAGON_PHASE", 5)
        dragon.tick()
        dragon.tick()
        val breath = recorder.spawns.filter { it.type == minecraft("dragon_breath") }
        assertEquals(breath.size, 48)
        val raw = EntityEffects.viewVector(-45.0f, dragon.physics.headYaw)
        val length = raw.length()
        val velocity = breath[1].velocity
        assertEquals(velocity.x, -raw.x / length * 0.08f, 1.0E-12)
        assertEquals(velocity.y, -raw.y / length * 0.6f, 1.0E-12)
        assertEquals(velocity.z, -raw.z / length * 0.08f, 1.0E-12)
    }

    fun `ender dragon tail y keeps double history precision`() {
        val (session, _) = session()
        val dragon = spawn<EnderDragon>(session, "ender_dragon", Vec3d(0.0, 70.1, 0.0))
        dragon.set("ENDER_DRAGON_PHASE", 0)
        repeat(13) {
            if (it > 0) dragon.physics.forceTeleport(Vec3d(0.0, 70.0, 0.0))
            dragon.tick()
        }
        val st = VanillaMath.sin((dragon.historyY(5) - dragon.historyY(10)).toFloat() * 10.0f * VanillaMath.DEGREES_TO_RADIANS)
        val expected = dragon.physics.position.y + (dragon.historyY(12) - dragon.historyY(5) - ((2.0f + 1.5f) * st).toDouble() + 1.5)
        assertEquals(dragon.tail[0].position.y, expected, 1.0E-12)
    }

    fun `shulker peek does not push entities on its own vehicle stack`() {
        val (session, _) = session(1)
        val shulker = spawn<Shulker>(session, "shulker", Vec3d(0.5, 64.0, 0.5))
        val passenger = spawn<LivingEntity>(session, "pig", Vec3d(0.5, 65.0, 0.5))
        val other = spawn<LivingEntity>(session, "pig", Vec3d(0.5, 65.0, 0.5))
        passenger.attachment.vehicle = shulker
        passenger.physics.forceTeleport(Vec3d(0.5, 65.0, 0.5))
        shulker.set("SHULKER_PEEK", 100.toByte())
        shulker.tick()
        assertEquals(passenger.physics.position.y, 65.0)
        assertTrue(other.physics.position.y > 65.0)
    }

    private class Seeds : Random() {
        var draws = 0

        override fun nextLong(): Long {
            draws++
            return super.nextLong()
        }
    }

    private fun PlaySession.seeds() = Seeds().also { world.force("soundSeeds", it) }

    fun `creeper primed sound draws one seed when the swell starts`() {
        val (session, _) = session()
        val creeper = spawn<Creeper>(session, "creeper")
        val seeds = session.seeds()
        creeper.tick()
        assertEquals(seeds.draws, 0)
        creeper.set("CREEPER_IS_IGNITED", true)
        repeat(3) { creeper.tick() }
        assertEquals(seeds.draws, 1)

        val silent = spawn<Creeper>(session, "creeper")
        silent.set("ENTITY_SILENT", true)
        silent.set("CREEPER_STATE", 1)
        silent.tick()
        assertEquals(silent.swell, 1)
        assertEquals(seeds.draws, 1)
    }

    fun `trident hit sound draws one seed except on an enderman`() {
        for ((target, draws) in listOf("pig" to 1, "enderman" to 0)) {
            val (session, _) = session()
            spawn<LivingEntity>(session, target, Vec3d(3.0, 0.0, 0.0), 4)
            val trident = spawn<ThrownTrident>(session, "trident", Vec3d(0.0, 0.3, 0.0))
            trident.physics.velocity.put(Vec3d(4.0, 0.0, 0.0))
            val seeds = session.seeds()
            trident.tick()
            assertTrue(trident.dealtDamage, target)
            assertEquals(seeds.draws, draws, target)
        }
    }

    fun `arrow hit sound draws one seed after its pitch only when the target is hurt`() {
        for ((target, draws) in listOf("oak_boat" to 1, "pig" to 0)) {
            for (silent in listOf(false, true)) {
                val (session, _) = session()
                spawn<Entity>(session, target, Vec3d(3.0, 0.0, 0.0), 4)
                val arrow = spawn<AbstractArrow>(session, "arrow", Vec3d(0.0, 0.3, 0.0))
                arrow.set("ENTITY_SILENT", silent)
                arrow.physics.velocity.put(Vec3d(4.0, 0.0, 0.0))
                val log = mutableListOf<String>()
                arrow.force("random", object : Random() {
                    override fun nextFloat() = 0.5f.also { log += "pitch" }
                })
                session.world.force("soundSeeds", object : Random() {
                    override fun nextLong() = 0L.also { log += "seed" }
                })
                arrow.tick()
                assertEquals(arrow.removed, draws == 1, target)
                assertEquals(log, if (draws == 0) emptyList() else if (silent) listOf("pitch") else listOf("pitch", "seed"), "$target, silent $silent")
            }
        }
    }

    fun `arrow and trident block hit sound draws one seed`() {
        for (name in listOf("arrow", "trident")) {
            for (silent in listOf(false, true)) {
                val (session, _) = session(1)
                session.world[BlockPosition(10, 64, 5)] = IT.REGISTRIES.block[MinecraftBlocks.TARGET]!!.states.default
                val arrow = spawn<AbstractArrow>(session, name, Vec3d(10.5, 66.0, 5.5))
                arrow.set("ENTITY_SILENT", silent)
                arrow.physics.velocity.put(Vec3d(0.0, -1.5, 0.0))
                val seeds = session.seeds()
                arrow.tick()
                assertTrue(arrow.inGround, name)
                assertEquals(seeds.draws, if (silent) 0 else 1, "$name, silent $silent")
                arrow.tick()
                assertEquals(seeds.draws, if (silent) 0 else 1, "$name, silent $silent")
            }
        }
    }

    fun `projectile tilts a big dripleaf and draws its sound seed`() {
        val (session, _) = session(1)
        val position = BlockPosition(10, 64, 5)
        session.world[position] = IT.REGISTRIES.block[MinecraftBlocks.BIG_DRIPLEAF]!!.states.default
        val snowball = spawn<Projectile>(session, "snowball", Vec3d(10.5, 66.0, 5.5))
        snowball.physics.velocity.put(Vec3d(0.0, -1.5, 0.0))
        val seeds = session.seeds()
        snowball.tick()
        assertEquals(session.world[position]!![BlockProperties.DRIPSTONE_TILT], Tilts.FULL)
        assertEquals(seeds.draws, 1)
    }

    fun `dash ready sound draws one seed when the cooldown ends`() {
        for (name in listOf("camel", "camel_husk", "nautilus", "zombie_nautilus")) {
            val (session, _) = session()
            val mob = spawn<LivingEntity>(session, name)
            mob.force("dashCooldown", 2)
            val seeds = session.seeds()
            mob.tick()
            assertEquals(seeds.draws, 0, name)
            repeat(2) { mob.tick() }
            assertEquals(seeds.draws, 1, name)
        }
    }
}
