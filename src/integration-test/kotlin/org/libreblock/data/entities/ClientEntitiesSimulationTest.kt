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
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.SoundCategories
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.AreaEffectCloud
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.ExperienceOrb
import org.libreblock.data.entities.entities.LightningBolt
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.animal.horse.Camel
import org.libreblock.data.entities.entities.decoration.armorstand.ArmorStand
import org.libreblock.data.entities.entities.item.ItemEntity
import org.libreblock.data.entities.entities.item.PrimedTNT
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.projectile.AbstractArrow
import org.libreblock.data.entities.entities.projectile.FishingBobber
import org.libreblock.data.entities.entities.projectile.LlamaSpit
import org.libreblock.data.entities.entities.projectile.ThrowableProjectile
import org.libreblock.data.entities.entities.projectile.ThrownEyeOfEnder
import org.libreblock.data.entities.entities.vehicle.boat.Boat
import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.data.entities.interpolation.InterpolationPath
import org.libreblock.data.entities.leash.Leash
import org.libreblock.data.entities.leash.QuadLeash
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.types.fluid.FluidBlock
import org.libreblock.data.registries.blocks.types.fluid.water.BubbleColumnBlock
import org.libreblock.data.registries.entities.DefaultEntityFactories
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.misc.event.world.LevelEventTestUtil
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.time.WorldTime
import org.libreblock.gui.rendering.models.item.EntityItemOwner
import org.libreblock.physics.entities.item.ExperienceOrbPhysics
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil
import org.libreblock.protocol.packets.s2c.play.entity.EntityEventS2CP
import org.libreblock.protocol.packets.s2c.play.entity.ProjectilePowerS2CP
import org.libreblock.test.IT
import org.testng.Assert.*
import org.testng.annotations.Test
import java.util.*

/** entity/client-entities, client simulation, events and leash test vectors. */
@Test(groups = ["entities"])
class ClientEntitiesSimulationTest {
    private val particles = listOf("smoke", "heart", "bubble", "crit", "item", "poof", "entity_effect", "spit", "end_rod")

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

    private fun player(session: PlaySession, id: Int? = null) = RemotePlayerEntity(session, IT.REGISTRIES.entityType[PlayerEntity]!!, EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY, PlayerAdditional("Dummy")).apply {
        init()
        session.world.entities.add(id, UUID.randomUUID(), this)
    }

    private val bed = LivingEntity::class.java.getDeclaredField("BED_POSITION_DATA").apply { isAccessible = true }.get(null) as EntityDataField

    private class Counting : Random() {
        var gaussians = 0
        var doubles = 0
        override fun nextGaussian(): Double = gaussians++.let { 0.5 }
        override fun nextDouble(): Double = doubles++.let { 0.5 }
    }

    private fun Entity.setRandom(random: Random) {
        Entity::class.java.getDeclaredField("random").apply { isAccessible = true }.set(this, random)
    }

    fun `vector 22 item skips the move`() {
        val (session, _) = session(1)
        val item = spawn<ItemEntity>(session, "item", Vec3d(0.0, 10.0, 0.0), entityId = 1)
        item.preTick()
        item.preTick()
        item.physics.onGround = true
        item.physics.tick()
        assertEquals(item.physics.position, Vec3d(0.0, 10.0, 0.0))
        item.preTick()
        item.physics.onGround = true
        item.physics.tick()
        assertNotEquals(item.physics.position, Vec3d(0.0, 10.0, 0.0))
    }

    fun `vector 23 tnt fuse`() {
        val (session, recorder) = session()
        val tnt = spawn<PrimedTNT>(session, "tnt")
        tnt.data[session.registries.getEntityDataIndex(PrimedTNT.FUSE_TIME_DATA)!!] = 1
        assertEquals(tnt.fuseTime, 1)
        tnt.tick()
        assertTrue(tnt.removed)
        assertEquals(recorder.spawns.size, 0)
    }

    fun `tnt smoke while burning`() {
        val (session, recorder) = session()
        val tnt = spawn<PrimedTNT>(session, "tnt")
        tnt.tick()
        assertFalse(tnt.removed)
        assertEquals(recorder.spawns.single().type, minecraft("smoke"))
        assertEquals(recorder.spawns.single().position.y, tnt.physics.position.y + 0.5)
    }

    fun `vector 24 villager hearts`() {
        val (session, recorder) = session()
        val villager = spawn<Entity>(session, "villager")
        val random = Counting()
        villager.setRandom(random)
        assertTrue(villager.handleEvent(12))
        assertEquals(recorder.spawns.map { it.type }, List(5) { minecraft("heart") })
        assertEquals(random.gaussians, 15)
        assertEquals(random.doubles, 15)
    }

    fun `vector 25 snowball ignores 53`() {
        val (session, recorder) = session()
        val snowball = spawn<Entity>(session, "snowball")
        assertTrue(snowball.handleEvent(53))
        assertTrue(snowball.handleEvent(20))
        assertEquals(recorder.spawns.size, 0)
        snowball.handleEvent(3)
        assertEquals(recorder.spawns.size, 8)
    }

    fun `vector 26 boat event 71 not simulated`() {
        val (session, _) = session()
        val boat = spawn<Boat>(session, "boat")
        assertTrue(boat.handleEvent(71))
        assertEquals(boat.physics.velocity.y, 0.0)
    }

    fun `vector 27 orb follow`() {
        val (session, _) = session()
        val orb = spawn<ExperienceOrb>(session, "experience_orb")
        val physics = orb.physics as ExperienceOrbPhysics
        physics.follow(Vec3d(0.0, 4.0, 0.0))
        assertEquals(physics.velocity.x, 0.0)
        assertEquals(physics.velocity.y, 0.025, 1.0E-12)
        assertEquals(physics.velocity.z, 0.0)
    }

    fun `vector 28 arrow block hit`() {
        val (session, _) = session()
        val arrow = spawn<AbstractArrow>(session, "arrow", Vec3d(1.0, 2.0, 3.0))
        arrow.critical = true
        arrow.onBlockHit(Vec3d(0.3, -0.2, 0.0))
        assertEquals(arrow.physics.position, Vec3d(1.0 - 0.05000000074505806, 2.0 + 0.05000000074505806, 3.0))
        assertEquals(arrow.physics.velocity.unsafe, Vec3d.EMPTY)
        assertTrue(arrow.inGround)
        assertEquals(arrow.shake, 7)
        assertFalse(arrow.critical)
    }

    fun `a block hit draws the pitch, then the seed unless silent`() {
        for (name in listOf("arrow", "trident")) for (silent in listOf(false, true)) {
            val (session, _) = session()
            val arrow = spawn<AbstractArrow>(session, name, Vec3d(1.0, 2.0, 3.0))
            if (silent) arrow.data[session.registries.getEntityDataIndex(Entity.SILENT_DATA)!!] = true
            assertEquals(arrow.isSilent, silent)
            val draws = ArrayList<Any>()
            arrow.setRandom(object : Random() {
                override fun nextFloat(): Float = 0.5f.also { draws += Pair(arrow.physics.position, arrow.physics.velocity.unsafe) }
            })
            session.world::soundSeeds.forceSet(object : Random() {
                override fun nextLong(): Long = 1L.also { draws += "seed" }
            })
            arrow.onBlockHit(Vec3d(0.3, -0.2, 0.0))
            val pitch = Pair(arrow.physics.position, Vec3d.EMPTY)
            assertEquals(draws, if (silent) listOf(pitch) else listOf(pitch, "seed"), "$name $silent")
        }
        assertEquals(AbstractArrow.hitPitch(0.0f), 1.3333334f)
        assertEquals(AbstractArrow.hitPitch(0.5f), 1.2f)
    }

    fun `vector 29 trident water drag`() {
        val (session, recorder) = session(1)
        val water = IT.REGISTRIES.block[WaterFluid]!!.unsafeCast<FluidBlock>().states.withProperties(FluidBlock.LEVEL to 0)
        session.world.fill(BlockPosition(-5, 0, -5), BlockPosition(5, 5, 5), water)
        val trident = spawn<AbstractArrow>(session, "trident", Vec3d(0.5, 2.0, 0.5))
        trident.physics.submersion.tick()
        trident.physics.velocity.put(Vec3d(1.0, 0.0, 0.0))
        trident.tick()
        assertEquals(trident.physics.velocity.x, 0.9900000095367432)
        val bubbles = recorder.spawns.filter { it.type == minecraft("bubble") }
        assertEquals(bubbles.size, 4)
        assertEquals(bubbles.first().velocity, Vec3d(0.9900000095367432, 0.0, 0.0))

        val arrow = spawn<AbstractArrow>(session, "arrow", Vec3d(0.5, 2.0, 0.5))
        arrow.physics.submersion.tick()
        arrow.physics.velocity.put(Vec3d(1.0, 0.0, 0.0))
        arrow.tick()
        assertEquals(arrow.physics.velocity.x, 0.6000000238418579)
    }

    fun `eye of ender in water makes bubbles`() {
        val (session, recorder) = session(1)
        val water = IT.REGISTRIES.block[WaterFluid]!!.unsafeCast<FluidBlock>().states.withProperties(FluidBlock.LEVEL to 0)
        session.world.fill(BlockPosition(-5, 0, -5), BlockPosition(5, 5, 5), water)
        val eye = spawn<ThrownEyeOfEnder>(session, "eye_of_ender", Vec3d(0.5, 2.0, 0.5))
        eye.physics.velocity.put(Vec3d(0.4, 0.0, 0.0))
        eye.tick()
        val bubbles = recorder.spawns.filter { it.type == minecraft("bubble") }
        assertEquals(bubbles.size, 4)
        assertEquals(bubbles.first().position.x, 0.8, 1.0E-9)
        assertEquals(eye.physics.position.x, 0.9, 1.0E-9)
    }

    fun `gliding rope point rolls by the view vector at the partial tick`() {
        val (session, _) = session()
        val player = player(session)
        player.isFlyingWithElytra = true
        player.physics.velocity.put(Vec3d(1.0, 0.0, 0.0))
        player.physics.forceSetRotation(EntityRotation(90.0f, 0.0f))
        player.physics.forceSetHeadYaw(90.0f)
        player.oldHeadYaw = 0.0f
        val expected = EntityAngles.rotateZ(Vec3d(-0.22, -0.11, 0.85), -90.0f)
        val point = Leash.ropePoint(player, 0.0f)
        assertEquals(point.x, expected.x, 1.0E-5)
        assertEquals(point.y, expected.y, 1.0E-5)
        assertEquals(point.z, expected.z, 1.0E-5)
    }

    fun `vector 31 area effect cloud count`() {
        assertEquals(AreaEffectCloud.particleCount(3.0f), 29)
    }

    fun `area effect cloud base tick clears the burning time`() {
        val (session, _) = session()
        val cloud = spawn<AreaEffectCloud>(session, "area_effect_cloud")
        cloud.burningTime = 100
        cloud.tick()
        assertEquals(cloud.burningTime, 0)
    }

    fun `vector 32 hook stays hooked`() {
        val (session, _) = session()
        val target = spawn<Entity>(session, "zombie", entityId = 5)
        val hook = spawn<FishingBobber>(session, "fishing_bobber")
        hook.owner = player(session)
        val index = session.registries.getEntityDataIndex(FishingBobber.HOOKED_ENTITY_DATA)!!
        hook.data[index] = 6
        assertSame(hook.hooked, target)
        hook.tick()
        assertEquals(hook.state, FishingBobber.States.HOOKED_IN_ENTITY)
        hook.data[index] = 0
        hook.tick()
        assertEquals(hook.state, FishingBobber.States.HOOKED_IN_ENTITY)
    }

    fun `hook bobs over a waterlogged block`() {
        val (session, _) = session(1)
        session.world[BlockPosition(0, 0, 0)] = IT.REGISTRIES.block[minecraft("oak_slab")]!!.states.default.withProperties(BlockProperties.WATERLOGGED to true)
        val hook = spawn<FishingBobber>(session, "fishing_bobber", Vec3d(0.5, 0.7, 0.5))
        hook.owner = player(session)
        hook.physics.velocity.put(Vec3d(1.0, -1.0, 1.0))
        hook.tick()
        assertEquals(hook.state, FishingBobber.States.BOBBING)
        assertEquals(hook.physics.velocity.unsafe, Vec3d(0.3, -0.2, 0.3))
    }

    fun `hook pull leaves an eye of ender alone`() {
        val (session, _) = session()
        val eye = spawn<ThrownEyeOfEnder>(session, "eye_of_ender", entityId = 5)
        val hook = spawn<FishingBobber>(session, "fishing_bobber", Vec3d(0.0, 0.0, 4.0))
        hook.owner = player(session)
        hook.data[session.registries.getEntityDataIndex(FishingBobber.HOOKED_ENTITY_DATA)!!] = 6
        assertTrue(hook.handleEvent(31))
        assertEquals(eye.physics.velocity.unsafe, Vec3d.EMPTY)
    }

    fun `rod is cast only while the active hook exists`() {
        val (session, _) = session()
        val owner = player(session, 2)
        val stale = spawn<FishingBobber>(session, "fishing_bobber")
        stale.setObjectData(2)
        val hook = spawn<FishingBobber>(session, "fishing_bobber")
        hook.setObjectData(2)
        assertSame(owner.fishing, hook)
        assertTrue(EntityItemOwner(owner).fishing)
        session.world.entities.remove(hook)
        assertNull(owner.fishing)
        assertFalse(EntityItemOwner(owner).fishing)
    }

    fun `vector 33 wind charge power`() {
        val (session, _) = session()
        val charge = spawn<Entity>(session, "wind_charge", entityId = 7)
        charge.physics.velocity.put(Vec3d(1.0, 0.0, 0.0))
        PlayPacketTestUtil.read(session, "07 3F D0 00 00 00 00 00 00", ::ProjectilePowerS2CP).handle(session)
        charge.tick()
        assertEquals(charge.physics.velocity.unsafe, Vec3d(1.25, 0.0, 0.0))
    }

    fun `acceleration power is only the default until its packet`() {
        val (session, _) = session()
        PlayPacketTestUtil.read(session, "07 3F C9 99 99 99 99 99 9A", ::ProjectilePowerS2CP).handle(session)
        val fireball = spawn<Entity>(session, "fireball", entityId = 7)
        fireball.physics.velocity.put(Vec3d(1.0, 0.0, 0.0))
        fireball.tick()
        assertEquals(fireball.physics.velocity.x, 1.045, 1.0E-6)
        val position = fireball.physics.position
        PlayPacketTestUtil.read(session, "07 3F C9 99 99 99 99 99 9A", ::ProjectilePowerS2CP).handle(session)
        assertEquals(fireball.physics.velocity.x, 1.045, 1.0E-6)
        assertEquals(fireball.physics.position, position)
        fireball.tick()
        assertEquals(fireball.physics.velocity.x, 1.18275, 1.0E-6)
        val pig = spawn<Entity>(session, "pig", entityId = 8)
        PlayPacketTestUtil.read(session, "08 3F C9 99 99 99 99 99 9A", ::ProjectilePowerS2CP).handle(session)
        assertEquals(pig.physics.velocity.unsafe, Vec3d.EMPTY)
    }

    fun `vector 20 wolf leash offset`() {
        val (session, _) = session()
        val wolf = spawn<LivingEntity>(session, "wolf")
        val offset = wolf.leashOffset(0.5f)
        assertEquals(offset.y, (0.6f * wolf.eyeHeight).toDouble())
        wolf.bodyYaw = 90.0f
        wolf.oldBodyYaw = 90.0f
        val start = Leash.start(wolf, 0.5f) - wolf.physics.position
        assertEquals(start.x, -offset.z, 1.0E-6)
        assertEquals(start.y, offset.y, 1.0E-6)
        assertEquals(start.z, 0.0, 1.0E-6)
        val rotated = org.libreblock.data.entities.interpolation.EntityAngles.rotateY(Vec3d(0.0, 0.408, 0.24), -90.0f)
        assertEquals(rotated.x, -0.24, 1.0E-6)
        assertEquals(rotated.z, 0.0, 1.0E-6)
    }

    fun `vector 21 horse quad offset`() {
        val offset = QuadLeash.HORSE.offsets(1.3965f, 1.6f).first()
        assertEquals(offset.x, -0.321195, 1.0E-6)
        assertEquals(offset.y, 1.392, 1.0E-6)
        assertEquals(offset.z, 0.78204, 1.0E-6)
    }

    fun `quad ropes need a quad holder`() {
        val (session, _) = session()
        val horse = spawn<Entity>(session, "horse")
        val ghast = spawn<Entity>(session, "happy_ghast")
        val zombie = spawn<Entity>(session, "zombie")
        assertEquals(Leash.ropes(horse, ghast, 0.0f).size, 4)
        assertEquals(Leash.ropes(horse, zombie, 0.0f).size, 1)
        assertEquals(Leash.ropes(spawn(session, "llama"), ghast, 0.0f).size, 1)
    }

    fun `leash holder resolves lazily`() {
        val (session, _) = session()
        val leashed = spawn<Entity>(session, "wolf")
        leashed.attachment.link(9)
        assertNull(leashed.attachment.leashHolder)
        val holder = spawn<Entity>(session, "zombie", entityId = 9)
        assertSame(leashed.attachment.leashHolder, holder)
        assertEquals(leashed.attachment.leashHolderId, 0)
    }

    fun `guardian event on wrong type is an error`() {
        val (session, _) = session()
        spawn<Entity>(session, "zombie", entityId = 3)
        assertThrows { PlayPacketTestUtil.read(session, "00 00 00 03 15", ::EntityEventS2CP).handle(session) }
    }

    fun `living death event`() {
        val (session, _) = session()
        val zombie = spawn<LivingEntity>(session, "zombie")
        assertTrue(zombie.handleEvent(3))
        assertTrue(zombie.isDeadOrDying)
        assertEquals(zombie.pose, Poses.DYING)
    }

    fun `a dying remote player keeps the pose of its metadata`() {
        val (session, _) = session()
        val player = player(session)
        player.data[Entity.POSE_DATA] = Poses.SNEAKING
        player.refreshDimensions()
        val dimensions = player.dimensions
        assertTrue(player.handleEvent(3))
        player.tick()
        assertEquals(player.pose, Poses.SNEAKING)
        assertEquals(player.dimensions, dimensions)
        assertEquals(player.eyeHeight, 1.27f)
        player.data[Entity.POSE_DATA] = Poses.DYING
        player.refreshDimensions()
        player.tick()
        assertEquals(player.pose, Poses.DYING)
        assertEquals(player.dimensions.x, 0.2f)
        assertEquals(player.dimensions.y, 0.2f)
        assertEquals(player.eyeHeight, 1.62f)
    }

    fun `dead mob still runs its movement step`() {
        val (session, _) = session()
        val zombie = spawn<LivingEntity>(session, "zombie")
        assertTrue(zombie.handleEvent(3))
        zombie.walk.hurt()
        zombie.lerpHeadTo(90.0f)
        zombie.physics.velocity.put(Vec3d(1.0, 0.0, 0.0))
        zombie.tick()
        assertEquals(zombie.walk.speed, 0.0f)
        assertEquals(zombie.physics.headYaw, 30.0f, 1.0E-4f)
        assertEquals(zombie.physics.velocity.x, 0.98, 1.0E-9)
    }

    fun `sleeping remote player still lerps its velocity`() {
        val (session, _) = session()
        val player = player(session)
        player.data[bed] = BlockPosition(0, 0, 0)
        player.setVelocityFromPacket(Vec3d(3.0, 0.0, 0.0))
        player.tick()
        assertEquals(player.physics.velocity.x, 1.0, 1.0E-9)
    }

    fun `sleeping pitch reset keys on the bed position`() {
        val (session, _) = session()
        val zombie = spawn<LivingEntity>(session, "zombie")
        zombie.data[Entity.POSE_DATA] = Poses.SLEEPING
        zombie.physics.setRotation(0.0f, 30.0f)
        zombie.tick()
        assertEquals(zombie.physics.rotation.pitch, 30.0f)
        zombie.data[bed] = BlockPosition(0, 0, 0)
        zombie.data[Entity.POSE_DATA] = Poses.STANDING
        zombie.tick()
        assertEquals(zombie.physics.rotation.pitch, 0.0f)
    }

    fun `item keeps falling far below the world`() {
        val (session, _) = session()
        val y = session.world.dimension.minY - 30.0
        val item = spawn<ItemEntity>(session, "item", Vec3d(0.0, y, 0.0))
        item.physics.tick()
        assertTrue(item.physics.position.y < y)
    }

    fun `camel walk target follows the dash animation state`() {
        val (session, _) = session()
        val camel = spawn<Camel>(session, "camel")
        val target = Camel::class.java.getDeclaredMethod("walkTarget", Float::class.java).apply { isAccessible = true }
        camel.dashing = true
        assertEquals(target.invoke(camel, 0.1f) as Float, 0.6f, 1.0E-6f)
        camel.dash.start(0)
        assertEquals(target.invoke(camel, 0.1f) as Float, 0.0f)
    }

    fun `camel leash offset uses the partial tick`() {
        val (session, _) = session()
        val camel = spawn<Camel>(session, "camel")
        camel.lastPoseTick = session.world.time.age
        assertNotEquals(Leash.start(camel, 0.0f).y, Leash.start(camel, 1.0f).y)
    }

    fun `camel leash offset follows its front anchor`() {
        val (session, _) = session()
        session.world.time = WorldTime(age = 200L)
        val camel = spawn<Camel>(session, "camel")
        camel.lastPoseTick = 100L
        val settled = camel.leashOffset(0.5f)
        assertEquals(settled.x, 0.0)
        assertEquals(settled.y, (2.375f - 0.375f - 0.2f).toDouble(), 1.0E-6)
        assertEquals(settled.z, (0.56f * 1.7f).toDouble(), 1.0E-6)
        camel.lastPoseTick = 200L
        assertEquals(camel.leashOffset(0.0f).y, 0.57, 1.0E-5)
        assertEquals(camel.leashOffset(1.0f).y, 0.60075, 1.0E-5)
    }

    fun `holder end uses the holder partial tick`() {
        val (session, _) = session()
        val wolf = spawn<Entity>(session, "wolf")
        val holder = spawn<Entity>(session, "zombie")
        holder.physics.forceTeleport(Vec3d(1.0, 0.0, 0.0))
        assertEquals(Leash.ropes(wolf, holder, 0.0f, 1.0f).single().second.x, 1.0)
    }

    fun `spawn head yaw`() {
        val (session, _) = session()
        val zombie = spawn<LivingEntity>(session, "zombie")
        zombie.onSpawn(45.0f)
        assertEquals(zombie.bodyYaw, 45.0f)
        assertEquals(zombie.oldBodyYaw, 45.0f)
        assertEquals(zombie.physics.headYaw, 45.0f)
        val stand = spawn<LivingEntity>(session, "armor_stand")
        stand.onSpawn(45.0f)
        assertEquals(stand.bodyYaw, 0.0f)
    }

    fun `minecart start hook takes the last motion`() {
        val (session, _) = session()
        val cart = spawn<Entity>(session, "minecart")
        cart.setVelocityFromPacket(Vec3d(0.5, 0.0, 0.0))
        cart.physics.velocity.clear()
        cart.moveOrInterpolate(InterpolationPath.linear(Vec3d(1.0, 0.0, 0.0)), 0.0f, 0.0f)
        assertEquals(cart.physics.velocity.unsafe, Vec3d(0.5, 0.0, 0.0))
    }

    fun `throwable first tick bubble column contact`() {
        val (session, _) = session(1)
        val column = IT.REGISTRIES.block[BubbleColumnBlock]!!.states.withProperties(BlockProperties.BUBBLE_COLUMN_DRAG to false)
        session.world.fill(BlockPosition(0, 0, 0), BlockPosition(0, 0, 0), column)
        for ((id, impulse) in listOf("snowball" to 1.85, "ender_pearl" to 1.8)) {
            val projectile = spawn<ThrowableProjectile>(session, id, Vec3d(0.5, 0.5, 0.5))
            projectile.physics.velocity.put(Vec3d(2.0, 1.75, 0.0))
            projectile.preTick()
            projectile.tick()
            assertEquals(projectile.physics.velocity.y, (impulse - 0.03) * 0.99f.toDouble(), 1.0E-12, id)
        }
    }

    fun `llama spit moves by its velocity through a block hit`() {
        val (session, _) = session(1)
        session.world[BlockPosition(0, 0, 0)] = session.registries.block[minecraft("stone")]!!.states.default
        val spit = spawn<LlamaSpit>(session, "llama_spit", Vec3d(0.5, 1.5, 0.5))
        spit.ignite(20)
        spit.physics.velocity.put(Vec3d(0.0, -1.0, 0.0))
        spit.tick()
        assertFalse(spit.removed)
        assertEquals(spit.physics.position, Vec3d(0.5, 0.5, 0.5))
        assertEquals(spit.burningTime, 0)
    }

    fun `lightning draws from the entity source and seeds its sounds from the level`() {
        val (session, _) = session()
        val audio = session.world.audio as LevelEventTestUtil.Audio
        val bolt = spawn<LightningBolt>(session, "lightning_bolt")
        bolt.setRandom(Random(1))
        LevelEventTestUtil.setRandom(session, Random(2))
        bolt.tick()
        val pitches = Random(1)
        val seeds = Random(2)
        assertEquals(audio.played.map { it.sound }, listOf(minecraft("entity.lightning_bolt.thunder"), minecraft("entity.lightning_bolt.impact")))
        assertEquals(audio.played.map { it.pitch }, listOf(0.8f + 0.2f * pitches.nextFloat(), 0.5f + 0.2f * pitches.nextFloat()))
        assertEquals(audio.played.map { it.seed }, listOf(seeds.nextLong(), seeds.nextLong()))
        assertEquals(audio.played.map { it.category }.toSet(), setOf(SoundCategories.WEATHER))
    }

    fun `base tick clears the burning time`() {
        val (session, _) = session()
        for (id in listOf("area_effect_cloud", "lightning_bolt", "evoker_fangs", "ominous_item_spawner")) {
            val entity = spawn<Entity>(session, id)
            entity.burningTime = 100
            entity.tick()
            assertEquals(entity.burningTime, 0, id)
        }
    }

    fun `marker armor stand ticks every tick`() {
        val (session, _) = session()
        val stand = spawn<ArmorStand>(session, "armor_stand")
        stand.data[session.registries.getEntityDataIndex(ArmorStand.FLAGS_DATA)!!] = 0x10.toByte()
        assertTrue(stand.isMarker)
        stand.physics.forceSetRotation(EntityRotation(45.0f, 0.0f))
        stand.preTick()
        stand.tick()
        assertEquals(stand.bodyYaw, 45.0f)
    }
}
