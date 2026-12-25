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

package org.libreblock.data.physics.spec

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.camera.target.targets.MissTarget
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.entities.EntityRenderInfo
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.animal.Strider
import org.libreblock.data.entities.entities.monster.Guardian
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.projectile.AbstractHurtingProjectile
import org.libreblock.data.entities.entities.vehicle.AbstractMinecart
import org.libreblock.data.entities.interpolation.InterpolationPath
import org.libreblock.data.physics.spec.MovementSpecUtil.packets
import org.libreblock.data.physics.spec.MovementSpecUtil.spawn
import org.libreblock.data.physics.spec.MovementSpecUtil.state
import org.libreblock.data.physics.spec.MovementSpecUtil.tick
import org.libreblock.data.registries.effects.attributes.AttributeOperations
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.effects.attributes.container.AttributeModifier
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.input.controls.MouseTurn
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.play.entity.move.ConfirmTeleportC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.PositionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.PositionRotationC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.RotationC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.vehicle.MoveVehicleC2SP
import org.libreblock.protocol.packets.s2c.play.entity.ProjectilePowerS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.EntityPositionSyncS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.MoveVehicleS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.PlayerRotationS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.PositionRotationS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.RelativeMoveS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.TeleportS2CP
import org.libreblock.protocol.protocol.buffers.play.EntityMoveStep
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Not-a-number and infinity from the server: nothing disconnects, and each value is kept, dropped or repaired. */
@Test(groups = ["physics"], dependsOnGroups = ["block"])
class NonFiniteValuesIT {
    private val nan = Vec3d(NaN, 64.0, 0.0)

    private fun world(): PlaySession {
        val session = createSession(2)
        session.registries.parent = CreativeTestUtil.vanilla
        session.world.fill(BlockPosition(-32, 63, -32), BlockPosition(47, 63, 47), session.state("stone"))
        return session
    }

    private fun PlaySession.entity(name: String, position: Vec3d = Vec3d(0.0, 64.0, 0.0), id: Int = 100, rotation: EntityRotation = EntityRotation.EMPTY): Entity {
        val entity = registries.entityType[minecraft(name)]!!.build(this, position, rotation, EntityData(this), null)!!
        entity.init()
        world.entities.add(id, null, entity)
        entity._id = id
        return entity
    }

    private fun PlaySession.buffer(write: PlayOutByteBuffer.() -> Unit) = PlayInByteBuffer(PlayOutByteBuffer(this).apply(write).toArray(), this)

    private fun PlaySession.playerPosition(position: Vec3d, velocity: Vec3d = Vec3d.EMPTY, yaw: Float = 0.0f, pitch: Float = 0.0f, flags: Int = 0) = PositionRotationS2CP(buffer {
        writeVarInt(7)
        writeVec3d(position)
        writeVec3d(velocity)
        writeFloat(yaw)
        writeFloat(pitch)
        writeInt(flags)
    }).handle(this)

    private fun PlaySession.teleport(position: Vec3d, velocity: Vec3d = Vec3d.EMPTY, yaw: Float = 0.0f, pitch: Float = 0.0f, flags: Int = 0) = TeleportS2CP(buffer {
        writeVarInt(100)
        writeVec3d(position)
        writeVec3d(velocity)
        writeFloat(yaw)
        writeFloat(pitch)
        writeInt(flags)
        writeBoolean(false)
    }).handle(this)

    private fun PlaySession.sync(vararg steps: Pair<Vec3d, Int>, yaw: Float = 0.0f, pitch: Float = 0.0f, headYaw: Float = 0.0f, stepped: Boolean = false) = EntityPositionSyncS2CP(buffer {
        writeVarInt(100)
        writeVarInt(if (stepped) 1 else 0)
        if (stepped) writeVarInt(steps.size)
        for ((position, offset) in steps) {
            writeVec3d(position)
            if (stepped) writeVarInt(offset)
        }
        if (stepped) writeBoolean(false)
        writeFloat(yaw)
        writeFloat(pitch)
        writeFloat(headYaw)
        writeBoolean(false)
    }).handle(this)

    private fun PlaySession.relative(x: Int) = RelativeMoveS2CP(buffer {
        writeVarInt(100)
        writeVarInt(0)
        writeShort(x)
        writeShort(0)
        writeShort(0)
    }).handle(this)

    private fun assertVector(actual: Vec3d, x: Double, y: Double, z: Double, margin: Double = 0.0) {
        assertEquals(actual.x, x, margin)
        assertEquals(actual.y, y, margin)
        assertEquals(actual.z, z, margin)
    }

    private val Entity.x get() = physics.position.x

    fun `a teleport keeps the yaw, clamps the pitch and drops the velocity`() {
        val session = world()
        val player = session.spawn(x = 0.0, z = 0.0, yaw = 10.0f, velocity = Vec3d(0.1, 0.0, 0.0))
        session.packets()
        session.playerPosition(Vec3d(5.0, 70.0, 5.0), Vec3d(NaN, 0.0, 0.0), Float.NaN, Float.POSITIVE_INFINITY)
        assertVector(player.physics.position, 5.0, 70.0, 5.0)
        assertEquals(player.physics.rotation, EntityRotation(10.0f, 90.0f))
        assertVector(player.physics.velocity.unsafe, 0.1, 0.0, 0.0)
        val confirm = session.packets().filterIsInstance<ConfirmTeleportC2SP>().single()
        assertEquals(confirm.teleportId, 7)
        assertVector(confirm.position, 5.0, 70.0, 5.0)
        assertEquals(confirm.rotation, EntityRotation(10.0f, 90.0f))
        assertEquals(player.physics.oldRotation, EntityRotation(Float.NaN, 90.0f))
        session.playerPosition(Vec3d(5.0, 70.0, 5.0), pitch = Float.NaN)
        assertTrue(player.physics.oldRotation.pitch.isNaN())
        assertEquals(player.physics.rotation, EntityRotation(0.0f, 90.0f))
        player.tick(1)
        assertEquals(player.physics.oldRotation, EntityRotation(0.0f, 90.0f))
    }

    fun `an infinite player position is confirmed and clamped by the next tick`() {
        val session = world()
        for (sign in intArrayOf(1, -1)) {
            val player = session.spawn()
            session.packets()
            session.playerPosition(Vec3d(sign * INFINITY, 70.0, -sign * INFINITY))
            assertVector(session.packets().filterIsInstance<ConfirmTeleportC2SP>().single().position, sign * INFINITY, 70.0, -sign * INFINITY)
            assertEquals(player.physics.oldPosition.x, sign * INFINITY)
            player.tick(1)
            assertEquals(player.x, sign * 29999999.0)
            assertEquals(player.physics.position.z, sign * -29999999.0)
        }
        val player = session.spawn()
        session.playerPosition(Vec3d(0.5, INFINITY, 0.5))
        player.tick(3)
        assertEquals(player.physics.position.y, INFINITY)
    }

    fun `a player at not-a-number sends its position by the reminder only`() {
        val session = world()
        val player = session.spawn()
        session.packets()
        session.playerPosition(nan)
        assertTrue(session.packets().filterIsInstance<ConfirmTeleportC2SP>().single().position.x.isNaN())
        val sent = ArrayList<Int>()
        for (tick in 1..40) {
            player.tick(1)
            for (packet in session.packets()) {
                val position = (packet as? PositionC2SP)?.position ?: (packet as? PositionRotationC2SP)?.position ?: continue
                assertTrue(position.x.isNaN())
                sent += tick
            }
        }
        assertEquals(sent, listOf(20, 40))
        session.playerPosition(Vec3d(1.0, 0.0, 0.0), flags = 0x07)
        assertTrue(player.x.isNaN())
        session.playerPosition(Vec3d(1.0, 64.0, 0.0))
        assertVector(player.physics.position, 1.0, 64.0, 0.0)
    }

    fun `the rotated velocity with a non-finite angle`() {
        val velocity = Vec3d(0.1, 0.2, 0.3)
        fun rotated(yaw: Float, pitch: Float, flags: Int): Pair<EntityRotation, Vec3d> {
            val session = world()
            val player = session.spawn(velocity = velocity, yaw = 15.0f, pitch = 5.0f)
            session.playerPosition(Vec3d(0.0, 64.0, 0.0), yaw = yaw, pitch = pitch, flags = flags or ROTATE_VELOCITY)
            return player.physics.rotation to player.physics.velocity.unsafe
        }

        val (kept, still) = rotated(Float.NaN, 0.0f, RELATIVE_PITCH)
        assertEquals(kept, EntityRotation(15.0f, 5.0f))
        assertVector(still, 0.0, 0.2, 0.0, 1.0E-12)

        val (infinite, small) = rotated(Float.POSITIVE_INFINITY, 0.0f, RELATIVE_PITCH)
        assertEquals(infinite, EntityRotation(15.0f, 5.0f))
        assertVector(small, 0.0000191748, 0.2, -0.0000383495, 1.0E-9)

        val (pitch, flat) = rotated(0.0f, Float.NaN, RELATIVE_YAW)
        assertEquals(pitch, EntityRotation(15.0f, 5.0f))
        assertVector(flat, 0.1, 0.0, 0.0, 1.0E-12)

        assertEquals(rotated(0.0f, Float.POSITIVE_INFINITY, RELATIVE_YAW), rotated(0.0f, 90.0f, RELATIVE_YAW))
    }

    fun `a rotation correction answers with the rotation the player has`() {
        val session = world()
        val player = session.spawn(yaw = 30.0f, pitch = 10.0f)
        session.packets()
        PlayerRotationS2CP(session.buffer { writeFloat(Float.NaN); writeBoolean(false); writeFloat(Float.NEGATIVE_INFINITY); writeBoolean(true) }).handle(session)
        assertEquals(player.physics.rotation, EntityRotation(30.0f, -90.0f))
        assertEquals(session.packets().filterIsInstance<RotationC2SP>().single().rotation, EntityRotation(30.0f, -90.0f))
    }

    fun `a passenger takes nothing and confirms its own values`() {
        val session = world()
        val player = session.spawn()
        player.attachment.vehicle = session.entity("minecart")
        val before = player.physics.position
        session.packets()
        session.playerPosition(nan, nan, Float.NaN, Float.NaN)
        assertEquals(player.physics.position, before)
        assertVector(session.packets().filterIsInstance<ConfirmTeleportC2SP>().single().position, before.x, before.y, before.z)
    }

    fun `an infinite synced pitch never applies`() {
        val session = world()
        val zombie = session.entity("zombie", rotation = EntityRotation(0.0f, 20.0f))
        assertTrue(zombie.isTicking)
        session.sync(Vec3d(1.0, 64.0, 0.0) to 0, yaw = Float.NEGATIVE_INFINITY, pitch = Float.POSITIVE_INFINITY)
        repeat(4) {
            zombie.forceTick()
            assertEquals(zombie.physics.rotation, EntityRotation(0.0f, 20.0f))
        }
        assertEquals(zombie.x, 1.0)
    }

    fun `an entity teleport clamps the pitch before it is checked`() {
        val session = world()
        val boat = session.entity("oak_boat", rotation = EntityRotation(0.0f, 20.0f))
        session.teleport(Vec3d(INFINITY, 64.0, 0.0), pitch = Float.POSITIVE_INFINITY)
        assertEquals(boat.x, INFINITY)
        assertEquals(boat.physics.rotation.pitch, 90.0f)
    }

    fun `a stepped entity at not-a-number is repaired by the first finite waypoint`() {
        val session = world()
        val zombie = session.entity("zombie")
        zombie.forceTeleport(nan)
        assertTrue(zombie.isTicking)
        session.sync(Vec3d(1.0, 64.0, 0.0) to 1, Vec3d(4.0, 64.0, 0.0) to 2, stepped = true)
        assertTrue(zombie.x.isNaN())
        for (x in doubleArrayOf(1.0, 2.5, 4.0)) {
            zombie.forceTick()
            assertEquals(zombie.x, x)
        }
    }

    fun `a stepped entity with one waypoint is repaired by its last step`() {
        val session = world()
        val zombie = session.entity("zombie")
        zombie.forceTeleport(nan)
        session.sync(Vec3d(4.0, 64.0, 0.0) to 0)
        repeat(2) {
            zombie.forceTick()
            assertTrue(zombie.x.isNaN())
        }
        zombie.forceTick()
        assertEquals(zombie.x, 4.0)
    }

    fun `a not-a-number target is reached at once and infinity snaps`() {
        val session = world()
        val zombie = session.entity("zombie")
        session.sync(nan to 0)
        assertEquals(zombie.x, 0.0)
        zombie.forceTick()
        assertTrue(zombie.x.isNaN())
        session.sync(Vec3d(INFINITY, 64.0, 0.0) to 0)
        session.sync(Vec3d(3.0, 64.0, 0.0) to 0)
        val other = session.entity("zombie")
        session.sync(Vec3d(-INFINITY, 64.0, 0.0) to 0)
        assertEquals(other.x, -INFINITY)
        session.sync(Vec3d(3.0, 64.0, 0.0) to 0)
        assertEquals(other.x, 3.0)
    }

    fun `a stepped path keeps an angle whose previous target was not finite`() {
        val session = world()
        val zombie = session.entity("zombie", rotation = EntityRotation(5.0f, 20.0f))
        session.sync(Vec3d(1.0, 64.0, 0.0) to 0, yaw = Float.NaN, pitch = 30.0f)
        session.sync(Vec3d(2.0, 64.0, 0.0) to 1, Vec3d(3.0, 64.0, 0.0) to 2, yaw = 80.0f, pitch = 30.0f, stepped = true)
        repeat(8) { zombie.forceTick() }
        assertEquals(zombie.x, 3.0)
        assertEquals(zombie.physics.rotation, EntityRotation(5.0f, 30.0f))
        session.sync(Vec3d(3.0, 64.0, 0.0) to 0, yaw = 80.0f, pitch = 30.0f)
        repeat(4) { zombie.forceTick() }
        session.sync(Vec3d(4.0, 64.0, 0.0) to 0, yaw = 70.0f, pitch = 30.0f)
        repeat(4) { zombie.forceTick() }
        assertEquals(zombie.physics.rotation.yaw, 70.0f)
    }

    fun `a linear entity stays at not-a-number until a direct write`() {
        val session = world()
        val boat = session.entity("oak_boat")
        boat.forceTeleport(nan)
        assertEquals(boat.physics.positionInfo.chunkPosition, ChunkPosition(0, 0))
        assertTrue(boat.isTicking)
        session.sync(Vec3d(3.0, 64.0, 0.0) to 0)
        repeat(5) { boat.forceTick() }
        assertTrue(boat.x.isNaN())

        val far = Vec3d(NaN, 64.0, 1600.0)
        boat.forceTeleport(far)
        assertFalse(boat.isTicking)
        session.sync(Vec3d(3.0, 64.0, 0.0) to 0)
        assertEquals(boat.x, 3.0)
    }

    fun `a linear entity at infinity snaps back`() {
        val session = world()
        val boat = session.entity("oak_boat")
        boat.forceTeleport(Vec3d(INFINITY, 64.0, 0.0))
        session.sync(Vec3d(3.0, 64.0, 0.0) to 0)
        assertVector(boat.physics.position, 3.0, 64.0, 0.0)
        assertFalse(boat.interpolator!!.interpolating)
    }

    fun `relative moves on a non-finite base`() {
        fun decode(base: Double, delta: Int) = EntityMoveStep(0, delta, 0, 0).decode(Vec3d(base, 0.0, 0.0)).x
        assertEquals(decode(NaN, 2048), 0.5)
        assertTrue(decode(NaN, 0).isNaN())
        assertEquals(decode(INFINITY, 4096), -2251799813685247.0)
        assertEquals(decode(INFINITY, -4096), 2251799813685247.0)
        assertEquals(decode(INFINITY, 0), INFINITY)
        assertEquals(decode(-INFINITY, -1), 2251799813685248.0)

        val session = world()
        val boat = session.entity("oak_boat")
        boat.positionBase = Vec3d(INFINITY, 64.0, 0.0)
        session.relative(4096)
        assertEquals(boat.positionBase.x, -2251799813685247.0)
        repeat(4) { boat.forceTick() }
        assertEquals(boat.x, -2251799813685247.0)

        boat.forceTeleport(Vec3d(INFINITY, 64.0, 0.0))
        boat.positionBase = Vec3d(0.0, 64.0, 0.0)
        session.relative(4096)
        boat.forceTick()
        assertTrue(boat.x.isNaN())
    }

    fun `a non-finite synced head yaw stays until a direct write`() {
        val session = world()
        val zombie = session.entity("zombie") as LivingEntity
        session.sync(Vec3d(0.0, 64.0, 0.0) to 0, headYaw = Float.NEGATIVE_INFINITY)
        zombie.forceTick()
        assertTrue(zombie.physics.headYaw.isNaN())
        session.sync(Vec3d(0.0, 64.0, 0.0) to 0, headYaw = 40.0f)
        repeat(20) { zombie.forceTick() }
        assertTrue(zombie.physics.headYaw.isNaN())
        assertTrue(zombie.bodyYaw.isNaN())
        zombie.setHeadRotation(40.0f)
        zombie.forceTick()
        assertEquals(zombie.physics.headYaw, 40.0f)
    }

    fun `a spawned living entity is clamped and keeps its base`() {
        val session = world()
        val zombie = session.entity("zombie", Vec3d(INFINITY, INFINITY, NaN)) as LivingEntity
        zombie.onSpawn(0.0f)
        assertEquals(zombie.x, 3.0E7)
        assertEquals(zombie.physics.position.y, INFINITY)
        assertTrue(zombie.physics.position.z.isNaN())
        assertEquals(zombie.positionBase.x, INFINITY)
        val boat = session.entity("oak_boat", Vec3d(INFINITY, 64.0, 0.0), 101)
        boat.onSpawn(0.0f)
        assertEquals(boat.x, INFINITY)
    }

    fun `a vehicle at or sent to not-a-number is only answered`() {
        val session = world()
        val player = session.spawn()
        val boat = session.entity("oak_boat")
        player.attachment.vehicle = boat
        session.packets()
        fun move(x: Double): MoveVehicleC2SP {
            MoveVehicleS2CP(session.buffer { writeVec3d(Vec3d(x, 64.0, 0.0)); writeFloat(0.0f); writeFloat(0.0f) }).handle(session)
            return session.packets().filterIsInstance<MoveVehicleC2SP>().single()
        }
        assertEquals(move(NaN).position.x, 0.0)
        assertEquals(boat.x, 0.0)
        assertEquals(move(INFINITY).position.x, 3.0E7)
        boat.forceTeleport(nan)
        assertTrue(move(5.0).position.x.isNaN())
    }

    fun `a non-finite projectile power keeps the velocity without drag`() {
        val session = world()
        val fireball = session.entity("fireball", Vec3d(0.0, 80.0, 0.0)) as AbstractHurtingProjectile
        fireball.setVelocity(Vec3d(0.5, 0.0, 0.0))
        for (power in doubleArrayOf(NaN, INFINITY)) {
            ProjectilePowerS2CP(session.buffer { writeVarInt(100); writeDouble(power) }).handle(session)
            assertEquals(fireball.power, power)
            val start = fireball.x
            repeat(3) { fireball.forceTick() }
            assertVector(fireball.physics.velocity.unsafe, 0.5, 0.0, 0.0)
            assertEquals(fireball.x, start + 1.5)
        }
    }

    fun `non-finite attributes are bounded and stored as sent`() {
        val zombie = world().entity("zombie") as LivingEntity
        val type = MinecraftAttributes.MOVEMENT_SPEED
        val container = zombie.attributes.getOrCreate(type)
        container.base = NaN
        assertEquals(zombie.attributes[type], type.min)
        assertTrue(container.base.isNaN())
        container.base = INFINITY
        assertEquals(zombie.attributes[type], type.max)
        container.base = 1.0
        container += AttributeModifier(null, minecraft("test"), -INFINITY, AttributeOperations.ADD)
        assertEquals(zombie.attributes[type], type.min)
    }

    private fun cart(session: PlaySession): AbstractMinecart {
        session.features += AbstractMinecart.MINECART_IMPROVEMENTS
        return session.entity("minecart") as AbstractMinecart
    }

    private fun step(x: Double, weight: Float) = AbstractMinecart.TrackStep(Vec3d(x, 64.0, 0.0), Vec3d(0.1, 0.0, 0.0), 0.0f, 0.0f, weight)

    fun `minecart steps with a non-finite weight`() {
        val session = world()
        val cart = cart(session)
        cart.addTrack(listOf(step(1.0, 1.0f), step(2.0, Float.NaN)))
        cart.forceTick()
        assertEquals(cart.x, 2.0)
        cart.forceTick()
        cart.forceTick()
        cart.addTrack(listOf(step(3.0, Float.POSITIVE_INFINITY)))
        cart.forceTick()
        assertTrue(cart.x.isNaN())
    }

    fun `a minecart at not-a-number is finite from the second finite step on`() {
        val session = world()
        val cart = cart(session)
        cart.forceTeleport(nan)
        cart.addTrack(listOf(step(1.0, 1.0f)))
        repeat(3) { cart.forceTick() }
        assertTrue(cart.x.isNaN())
        cart.addTrack(listOf(step(1.0, 1.5f), step(4.0, 1.5f)))
        cart.forceTick()
        assertTrue(cart.x.isNaN())
        cart.forceTick()
        assertEquals(cart.x, 2.0, 1.0E-6)
        cart.forceTick()
        assertEquals(cart.x, 4.0)
    }

    /** No tick may throw or scan without end at any position a server can send. */
    @Test(timeOut = 60_000)
    fun `every kind of entity ticks at extreme positions`() {
        val values = doubleArrayOf(NaN, INFINITY, -INFINITY, 2.0E15, -2.0E15, 3.3E7, -3.3E7)
        for (name in listOf("zombie", "oak_boat", "horse", "minecart", "item", "arrow", "fireball", "experience_orb", "tnt", "falling_block", "bat", "squid", "nautilus", "happy_ghast", "armor_stand", "shulker", "ender_dragon", "item_display", "firework_rocket", "snowball")) {
            for (value in values) for (axis in 0 until 3) {
                val session = world()
                val entity = session.entity(name)
                entity.setVelocity(Vec3d(0.1, -0.1, 0.1))
                entity.forceTeleport(Vec3d(if (axis == 0) value else 0.0, if (axis == 1) value else 64.0, if (axis == 2) value else 0.0))
                repeat(2) { entity.forceTick() }
                if (entity.interpolator == null) continue
                entity.moveOrInterpolate(InterpolationPath.linear(Vec3d(1.0, 64.0, 0.0)), 0.0f, 0.0f)
                repeat(4) { entity.forceTick() }
            }
        }
    }

    fun `a finite position repairs the body of a player at not-a-number, not its swing and cape`() {
        val session = world()
        val player = session.spawn()
        session.playerPosition(nan)
        player.tick(3)
        session.playerPosition(Vec3d(0.0, 64.0, 0.0))
        player.tick(3)
        assertTrue(player.bodyYaw.isFinite())
        assertTrue(player.walk.position(1.0f).isNaN())
        assertTrue(player.cloak.position.x.isNaN())
        assertTrue(player.cloak.position.z.isFinite())
    }

    @Test(timeOut = 60_000)
    fun `a wall stops an endless movement`() {
        for (velocity in arrayOf(Vec3d(1.0E7, 0.0, 0.0), Vec3d(1.0E9, 0.0, 0.0))) {
            val session = world()
            session.world.fill(BlockPosition(10, 64, -5), BlockPosition(10, 70, 5), session.state("stone"))
            val player = session.spawn()
            session.playerPosition(Vec3d(0.5, 64.0, 0.5), velocity)
            player.tick(2)
            assertEquals(player.physics.position.x, 9.7, 1.0E-4)
        }
    }

    @Test(timeOut = 60_000)
    fun `an endless movement on every axis ends`() {
        val session = world()
        val player = session.spawn()
        session.playerPosition(Vec3d(0.5, 70.0, 0.5), Vec3d(1.0E7, 1.0E7, -1.0E7))
        player.tick(3)
    }

    @Test(timeOut = 60_000)
    fun `the player ticks at extreme positions`() {
        for (value in doubleArrayOf(NaN, INFINITY, -INFINITY, 2.0E15, -2.0E15)) for (axis in 0 until 3) for (flying in booleanArrayOf(false, true)) {
            val session = world()
            val player = session.spawn(velocity = Vec3d(0.1, 0.1, 0.1))
            player.abilities = player.abilities.copy(flying = flying)
            session.playerPosition(Vec3d(if (axis == 0) value else 0.0, if (axis == 1) value else 64.0, if (axis == 2) value else 0.0), Vec3d(0.1, -0.1, 0.0))
            player.tick(3)
        }
    }

    @Test(timeOut = 60_000)
    fun `a guardian beam to an extreme position ends`() {
        for (value in doubleArrayOf(NaN, INFINITY, -INFINITY, 2.0E15)) for (axis in 0 until 3) {
            val session = world()
            val guardian = session.entity("guardian", id = 101) as Guardian
            session.entity("zombie").forceTeleport(Vec3d(if (axis == 0) value else 0.0, if (axis == 1) value else 64.0, if (axis == 2) value else 0.0))
            guardian.data[Guardian::class.java.getDeclaredField("TARGET_DATA").apply { isAccessible = true }.get(null) as EntityDataField] = 100
            guardian.forceTick()
        }
    }

    @Test(timeOut = 60_000)
    fun `the pick ray from an extreme position ends without a hit`() {
        for (value in doubleArrayOf(NaN, INFINITY, -INFINITY, 2.0E15)) for (axis in 0 until 3) for (pitch in floatArrayOf(-90.0f, 0.0f, 35.0f, 90.0f)) {
            val session = world()
            val player = session.spawn(yaw = 30.0f, pitch = pitch)
            player.forceTeleport(Vec3d(if (axis == 0) value else 0.0, if (axis == 1) value else 64.0, if (axis == 2) value else 0.0))
            assertTrue(session.camera.target.pick() is MissTarget)
        }
    }

    private fun PlaySession.remote(position: Vec3d = Vec3d(0.0, 64.0, 0.0)): RemotePlayerEntity {
        val player = RemotePlayerEntity(this, registries.entityType[PlayerEntity]!!, EntityData(this), position, EntityRotation.EMPTY, PlayerAdditional("Dummy"))
        player.init()
        world.entities.add(100, null, player)
        player._id = 100
        return player
    }

    fun `a snapped sync copies the kept rotation, a mouse turn keeps the broken previous one`() {
        val session = world()
        val zombie = session.entity("zombie", rotation = EntityRotation(30.0f, 0.0f))
        session.sync(Vec3d(0.0, 200.0, 0.0) to 0, yaw = Float.NaN)
        assertEquals(zombie.physics.position.y, 200.0)
        assertEquals(zombie.physics.rotation.yaw, 30.0f)
        assertEquals(zombie.physics.oldRotation.yaw, 30.0f)

        assertTrue(MouseTurn.rotateOld(EntityRotation(Float.NaN, 0.0f), 10.0, 0.0).yaw.isNaN())
    }

    fun `a broken previous yaw is drawn until the next tick, except at the end of a tick`() {
        val session = world()
        val player = session.spawn(yaw = 30.0f)
        session.playerPosition(Vec3d(0.0, 64.0, 0.0), yaw = Float.NaN)
        assertEquals(player.physics.rotation.yaw, 30.0f)
        val rotate = EntityRenderInfo::class.java.getDeclaredMethod("interpolateRotation", Float::class.java).apply { isAccessible = true }
        player.renderInfo.sync()
        rotate.invoke(player.renderInfo, 0.5f)
        assertTrue(player.renderInfo.rotation.yaw.isNaN())
        rotate.invoke(player.renderInfo, 1.0f)
        assertEquals(player.renderInfo.rotation.yaw, 30.0f)
        player.tick(1)
        assertEquals(player.physics.oldRotation.yaw, 30.0f)
    }

    fun `the body at not-a-number still follows the yaw`() {
        val session = world()
        val player = session.spawn()
        player.forceTeleport(nan)
        player.rotateBody(0.0f)
        player.forceRotate(EntityRotation(90.0f, 0.0f))
        for (tick in 1..2) {
            player.tick(1)
            assertEquals(player.bodyYaw, 40.0f, 1.0E-4f, "tick $tick")
        }
    }

    fun `the walking direction counts in the first tick after an absolute position`() {
        val session = world()
        val player = session.spawn()
        player.forceTeleport(nan)
        player.tick(2)
        assertEquals(player.bodyYaw, 0.0f)
        session.playerPosition(Vec3d(0.0, 64.0, 0.0), Vec3d(0.1, 0.0, 0.0))
        player.tick(1)
        assertEquals(player.x, 0.1, 1.0E-6)
        assertEquals(player.bodyYaw, -27.0f, 1.0E-3f)
    }

    fun `the walking direction counts from the tick after the repairing waypoint`() {
        val session = world()
        val player = session.remote()
        player.forceTeleport(nan)
        player.rotateBody(0.0f)
        session.sync(Vec3d(3.0, 64.0, 0.0) to 0)
        var ticks = 0
        while (player.x.isNaN() && ticks++ < 10) {
            player.forceTick()
            assertEquals(player.bodyYaw, 0.0f)
        }
        assertEquals(player.x, 3.0)
        session.sync(Vec3d(6.0, 64.0, 0.0) to 0)
        player.forceTick()
        assertTrue(player.bodyYaw < 0.0f, "body yaw ${player.bodyYaw}")
    }

    fun `the swing of a remote player survives one tick at infinity`() {
        val player = world().remote()
        player.forceTeleport(Vec3d(INFINITY, 64.0, 0.0))
        player.forceTick()
        assertEquals(player.x, 29999999.0)
        assertEquals(player.walk.speed, 0.4f, 1.0E-6f)
        assertEquals(player.walk.position, 0.4f, 1.0E-6f)
    }

    fun `the swing of the local player breaks at infinity and not-a-number until it rides`() {
        for (x in doubleArrayOf(INFINITY, NaN)) {
            val session = world()
            val player = session.spawn()
            session.playerPosition(Vec3d(x, 64.0, 0.0))
            player.tick(1)
            session.playerPosition(Vec3d(0.0, 64.0, 0.0))
            player.tick(3)
            assertTrue(player.walk.speed.isNaN(), "speed at $x")
            assertTrue(player.walk.position.isNaN(), "position at $x")
            assertTrue(player.physics.walkDistance.isNaN(), "walked distance at $x")

            player.attachment.vehicle = session.entity("oak_boat")
            player.tickRiding()
            assertEquals(player.walk.speed, 0.0f)
            assertEquals(player.walk.position, 0.0f)
            player.attachment.vehicle = null
            player.tick(1)
            assertTrue(player.walk.speed.isFinite())
            assertTrue(player.physics.walkDistance.isNaN())
        }
    }

    private fun Entity.riders() = attachment.passengerList.toList()

    private fun Strider.ride(ticks: Int = 1) = repeat(ticks) {
        forceTick()
        for (rider in riders()) rider.tickRiding()
    }

    private fun PlaySession.strider(): Strider {
        val strider = entity("strider") as Strider
        val player = spawn()
        world.entities.add(200, null, player)
        val other = RemotePlayerEntity(this, registries.entityType[PlayerEntity]!!, EntityData(this), Vec3d.EMPTY, EntityRotation.EMPTY, PlayerAdditional("Rider"))
        other.init()
        world.entities.add(201, null, other)
        for (rider in listOf(player, other)) rider.attachment.vehicle = strider
        return strider
    }

    /** One tick at a broken [x], the last one possibly set by a snapped sync, then finite again at x 10. */
    private fun PlaySession.broken(x: Double): Strider {
        val strider = strider()
        if (x.isNaN()) strider.forceTeleport(nan) else sync(Vec3d(x, 64.0, 0.0) to 0)
        assertFalse(strider.x.isFinite())
        strider.ride()
        strider.forceTeleport(Vec3d(10.0, 64.0, 0.0))
        return strider
    }

    fun `the rider of a strider sits at the attachment and bobs`() {
        val strider = world().strider()
        strider.walk.update(-0.25f, 1.0f, 1.0f)
        strider.walk.update(0.25f, 1.0f, 1.0f)
        assertEquals(strider.walk.position, 0.0f)
        assertEquals(strider.walk.speed, 0.25f)
        for (rider in strider.riders()) {
            strider.positionPassenger(rider)
            assertEquals(rider.physics.position.y, 65.16, 1.0E-6)
        }
    }

    fun `the rider of a strider keeps a not-a-number height`() {
        for (x in doubleArrayOf(NaN, INFINITY)) {
            val session = world()
            val strider = session.broken(x)
            repeat(20) {
                strider.ride()
                assertTrue(strider.physics.position.y.isFinite())
                for (rider in strider.riders()) {
                    assertEquals(rider.x, strider.x, 1.0E-6, "x after $x")
                    assertTrue(rider.physics.position.y.isNaN(), "y after $x: ${rider.physics.position}")
                }
            }
            val rider = strider.riders().first()
            rider.attachment.vehicle = null
            rider.attachment.vehicle = strider
            session.sync(Vec3d(12.0, 64.0, 0.0) to 0)
            strider.ride(5)
            assertTrue(rider.physics.position.y.isNaN())
        }
    }

    fun `a height that is not a number breaks no swing of a strider`() {
        val session = world()
        val strider = session.strider()
        strider.forceTeleport(Vec3d(0.0, NaN, 0.0))
        strider.ride()
        assertTrue(strider.riders().all { it.physics.position.y.isNaN() })
        strider.forceTeleport(Vec3d(0.0, 64.0, 0.0))
        strider.ride()
        for (rider in strider.riders()) assertEquals(rider.physics.position.y, 65.1, 0.061)
    }

    fun `a damage event gives the rider of a broken strider its rest height for good`() {
        for (x in doubleArrayOf(NaN, INFINITY)) {
            val strider = world().broken(x)
            strider.ride()
            strider.onDamageEvent()
            assertEquals(strider.walk.speed, 1.5f)
            for (step in 1..10) {
                strider.ride()
                for (rider in strider.riders()) assertEquals(rider.physics.position.y - strider.physics.position.y, 1.1, 1.0E-6, "step $step after $x")
                strider.forceTeleport(Vec3d(10.0 + step * 0.2, 64.0, 0.0))
            }
            assertTrue(strider.walk.position.isNaN())
        }
    }

    fun `a tick as a passenger repairs a broken strider`() {
        for (x in doubleArrayOf(NaN, INFINITY)) {
            val session = world()
            val strider = session.broken(x)
            strider.ride()
            strider.attachment.vehicle = session.entity("oak_boat", Vec3d(10.0, 64.0, 0.0), id = 101)
            strider.tickRiding()
            assertEquals(strider.walk.speed, 0.0f)
            assertEquals(strider.walk.position, 0.0f)
            strider.attachment.vehicle = null
            strider.forceTeleport(Vec3d(10.0, 64.0, 0.0))
            for (rider in strider.riders()) {
                strider.positionPassenger(rider)
                assertEquals(rider.physics.position.y, 65.1, 1.0E-6)
            }
            strider.walk.update(0.25f, 1.0f, 1.0f)
            assertTrue(strider.passengerAttachment(strider.riders().first()).y != 1.7)
        }
    }

    fun `the server hears nothing of the broken height of a rider`() {
        val session = world()
        val strider = session.broken(NaN)
        strider.ride()
        val player = strider.riders().first() as LocalPlayerEntity
        assertTrue(player.physics.position.y.isNaN())
        assertTrue(player.physics.aabb!!.min.y.isNaN())
        session.packets()
        player.forceRotate(EntityRotation(20.0f, 0.0f))
        player.physics().sendMovement()
        val sent = session.packets()
        assertTrue(sent.any { it is RotationC2SP })
        assertTrue(sent.none { it is PositionC2SP || it is PositionRotationC2SP })
        for (move in sent.filterIsInstance<MoveVehicleC2SP>()) assertTrue(move.position.x.isFinite() && move.position.y.isFinite())

        player.attachment.vehicle = null
        assertTrue(player.physics.position.y.isNaN())
        session.playerPosition(Vec3d(3.0, 64.0, 0.0))
        assertVector(player.physics.position, 3.0, 64.0, 0.0)
    }

    private companion object {
        const val NaN = Double.NaN
        const val INFINITY = Double.POSITIVE_INFINITY
        const val RELATIVE_YAW = PositionRotationS2CP.RELATIVE_YAW or 0xE0
        const val RELATIVE_PITCH = PositionRotationS2CP.RELATIVE_PITCH or 0xE0
        const val ROTATE_VELOCITY = PositionRotationS2CP.ROTATE_VELOCITY
    }
}
