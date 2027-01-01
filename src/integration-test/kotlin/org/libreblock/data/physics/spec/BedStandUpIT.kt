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

import de.bixilon.kmath.vec.vec2.d.Vec2d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.BedStandUp
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.physics.spec.MovementSpecUtil.set
import org.libreblock.data.physics.spec.MovementSpecUtil.spawn
import org.libreblock.data.physics.spec.MovementSpecUtil.tick
import org.libreblock.data.physics.spec.MovementSpecUtil.world
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.survival.BlockSurvival.with
import org.libreblock.data.registries.blocks.updates.ShapeUpdates
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil
import org.libreblock.protocol.packets.s2c.play.entity.EntityAnimationS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.PositionRotationS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.testng.Assert.*
import org.testng.annotations.Test

/** Standing up from a bed whose head is at (0, 64, 0) and points north, on a floor with its top at y = 64. */
@Test(groups = ["physics"], dependsOnGroups = ["block"])
class BedStandUpIT {
    private val bed = BlockPosition(0, 64, 0)
    private val around = listOf(1 to 0, 1 to 1, 1 to 2, 0 to 2, -1 to 2, -1 to 1, -1 to 0, -1 to -1, 0 to -1, 1 to -1)

    private fun state(name: String, vararg properties: Pair<String, String>): BlockState = properties.fold(CreativeTestUtil.vanilla.block[minecraft(name)]!!.states.default) { state, (key, value) -> state.with(key, value)!! }

    private fun PlaySession.bed(name: String = "red_bed", y: Int = 64) {
        this[0, y, 0] = state(name, "part" to "head", "facing" to "north", "occupied" to "true")
        this[0, y, 1] = state(name, "part" to "foot", "facing" to "north", "occupied" to "true")
    }

    private fun PlaySession.tags(vararg tags: Pair<String, List<String>>) {
        this.tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(tags.associate { (tag, blocks) -> minecraft(tag) to Tag(blocks.map { state(it).block }.toSet()) })))
    }

    private fun Entity.sleep(position: BlockPosition? = bed) {
        data[session.registries.getEntityDataIndex(Entity.POSE_DATA)!!] = Poses.SLEEPING
        data[index("LIVING_ENTITY_BED_POSITION")] = position
    }

    private fun Entity.index(name: String) = generateSequence(session.registries) { it.parent }.firstNotNullOf { registries -> registries.entityDataIndexMap.entries.firstOrNull { name in it.key.names }?.value }

    private fun PlaySession.sleeper(yaw: Float = 0.0f): LocalPlayerEntity = spawn(yaw = yaw).also { it.sleep() }

    private fun LivingEntity.assertStands(x: Double, y: Double, z: Double, yaw: Float? = null) {
        val position = physics.position
        for ((actual, expected) in listOf(position.x to x, position.y to y, position.z to z)) assertEquals(actual, expected, 1.0E-9, "$position")
        if (yaw != null) assertEquals(physics.rotation.yaw, yaw, 0.00001f)
        assertEquals(physics.rotation.pitch, 0.0f)
        assertNull(bedPosition)
        assertEquals(pose, Poses.STANDING)
    }

    private fun wake(yaw: Float = 0.0f, setup: PlaySession.() -> Unit = {}): LocalPlayerEntity {
        val session = world(state("stone"))
        session.bed()
        session.setup()
        val player = session.sleeper(yaw)
        player.stopSleeping()
        return player
    }

    private fun PlaySession.pillars(name: String = "stone", heights: IntRange = 64..66) {
        for ((x, z) in around) for (y in heights) this[x, y, z] = state(name)
    }

    fun `the side the player looks away from comes first`() {
        wake().assertStands(1.5, 64.0, 0.5, 90.0f)
        wake(-90.0f).assertStands(-0.5, 64.0, 0.5, -90.0f)
        wake(90.0f).assertStands(1.5, 64.0, 0.5, 90.0f)
    }

    private fun PlaySession.place(position: Vec3d, flags: Int = 0) = PositionRotationS2CP(PlayInByteBuffer(PlayOutByteBuffer(this).apply {
        writeVarInt(1)
        for (value in doubleArrayOf(position.x, position.y, position.z, 0.0, 0.0, 0.0)) writeDouble(value)
        writeFloat(0.0f); writeFloat(0.0f); writeInt(flags)
    }.toArray(), this)).handle(this)

    /** A sleeper who came from far away and is then told [position]. */
    private fun placed(protocol: Int?, position: Vec3d, flags: Int = 0, setup: PlaySession.() -> Unit = {}): LocalPlayerEntity {
        val session = world(state("stone"))
        session.bed()
        if (protocol != null) (session.connection as TestNetwork).serverProtocol = protocol
        val player = session.spawn(x = 3000.5, z = -2000.5)
        session.place(Vec3d(0.5, 64.0, 2.5))
        player.sleep()
        session.setup()
        session.place(position, flags)
        return player
    }

    private val beside = Vec3d(-0.5, 64.1f.toDouble(), 0.5)

    fun `an older server wakes a sleeper by its own place beside the bed after a far teleport`() {
        for (protocol in intArrayOf(110, 316, 404)) placed(protocol, beside).assertStands(beside.x, beside.y, beside.z)
        for (protocol in listOf(477, null)) assertEquals(placed(protocol, beside).bedPosition, bed, "$protocol")
    }

    fun `a command that moves a sleeper beside the bed leaves them asleep`() {
        val view = PositionRotationS2CP.RELATIVE_YAW or PositionRotationS2CP.RELATIVE_PITCH
        val command = Vec3d(-0.5, 64.1, 0.5)
        for ((place, flags) in listOf(command to view, command to 0, beside to view, beside + Vec3d(0.2, 0.0, 0.0) to 0)) {
            assertEquals(placed(316, place, flags).bedPosition, bed, "$place $flags")
        }
        for (moved in listOf(Vec3d(30.5, 64.1f.toDouble(), 30.5), Vec3d(-0.5, 64.0, 0.5), Vec3d(0.5, 64.6875, 0.9))) assertEquals(placed(110, moved).bedPosition, bed, "$moved")
    }

    /** Recorded on 1.9.4 and 1.11.2: the two halves of the bed go, then the server names this place. */
    fun `an older server wakes a sleeper whose bed is gone by any place of its own`() {
        val above = Vec3d(0.3, 64.6875, 0.7)
        val gone: PlaySession.() -> Unit = { this[0, 64, 0] = null; this[0, 64, 1] = null }
        placed(110, above, setup = gone).assertStands(above.x, above.y, above.z)
        assertEquals(placed(110, above, PositionRotationS2CP.RELATIVE_YAW or PositionRotationS2CP.RELATIVE_PITCH, gone).bedPosition, bed)
    }

    fun `the yaw is rounded once`() {
        assertEquals(wake().physics.rotation.yaw, 89.99999f)
    }

    fun `a blocked or dangerous side is skipped`() {
        wake { this[1, 64, 0] = state("stone"); this[1, 65, 0] = state("stone") }.assertStands(1.5, 64.0, 1.5, 135.0f)
        wake { this[1, 63, 0] = state("magma_block") }.assertStands(1.5, 64.0, 1.5)
        wake { this[1, 64, 0] = state("sweet_berry_bush") }.assertStands(1.5, 64.0, 1.5)
        wake { this[1, 63, 0] = null }.assertStands(1.5, 64.0, 1.5)
    }

    fun `a slab hides the magma below it`() {
        wake { this[1, 63, 0] = state("magma_block"); this[1, 64, 0] = state("oak_slab", "type" to "bottom") }.assertStands(1.5, 64.5, 0.5)
    }

    fun `the bed itself comes before dangerous cells`() {
        wake { pillars("magma_block", 63..63) }.assertStands(0.5, 64.5625, 0.5, -90.0f)
        wake { pillars("magma_block", 63..63); this[0, 66, 0] = state("stone"); this[0, 66, 1] = state("stone") }.assertStands(1.5, 64.0, 0.5, 90.0f)
    }

    fun `without a free cell the player stands above the bed`() {
        wake { pillars(); this[0, 65, 0] = state("stone"); this[0, 65, 1] = state("stone") }.assertStands(0.5, 65.1, 0.5, -90.0f)
    }

    fun `a bunk bed also searches one block lower`() {
        val session = world(null)
        for (x in -4..4) for (z in -4..4) session[x, 62, z] = state("stone")
        session.bed(y = 63)
        session.bed()
        val player = session.sleeper()
        player.stopSleeping()
        player.assertStands(1.5, 63.0, 0.5, 90.0f)

        val single = world(null)
        for (x in -4..4) for (z in -4..4) single[x, 62, z] = state("stone")
        single.bed()
        val other = single.sleeper()
        other.stopSleeping()
        other.assertStands(0.5, 64.5625, 0.5, -90.0f)
    }

    fun `a straw bed is gone before the search`() {
        val session = world(state("stone"))
        session.bed("straw_bed")
        session.pillars()
        session.world.neighborShapeUpdater = ShapeUpdates.UPDATER
        val player = session.sleeper()
        player.stopSleeping()
        player.assertStands(0.5, 64.0, 0.5, -90.0f)
        assertNull(session.world[bed])
        assertEquals(session.world[BlockPosition(0, 64, 1)], state("straw_bed", "part" to "foot", "facing" to "north", "occupied" to "false"))
    }

    fun `fences, climbable blocks and open trapdoors`() {
        wake { this[1, 63, 0] = state("oak_fence") }.assertStands(1.5, 64.5, 0.5)
        wake { tags("climbable" to listOf("ladder")); this[1, 63, 0] = state("ladder") }.assertStands(1.5, 64.0, 1.5)
        wake { this[1, 63, 0] = state("oak_trapdoor", "open" to "true") }.assertStands(1.5, 64.0, 1.5)
        wake { this[1, 64, 0] = state("oak_trapdoor", "open" to "false", "half" to "bottom") }.assertStands(1.5, 64.1875, 0.5)
    }

    fun `tags decide about danger and invalid cells`() {
        wake { tags("fire" to listOf("fire")); this[1, 64, 0] = state("fire") }.assertStands(1.5, 64.0, 1.5)
        wake { tags("campfires" to listOf("campfire")); this[1, 64, 0] = state("campfire", "lit" to "true") }.assertStands(1.5, 64.0, 1.5)
        wake { tags("campfires" to listOf("campfire")); this[1, 64, 0] = state("campfire", "lit" to "false") }.assertStands(1.5, 64.4375, 0.5)
        wake { tags("default_immune_to" to listOf("magma_block")); this[1, 63, 0] = state("magma_block") }.assertStands(1.5, 64.0, 0.5)
        wake { tags("invalid_spawn_inside" to listOf("end_gateway")); this[1, 65, 0] = state("end_gateway") }.assertStands(1.5, 64.0, 1.5)
    }

    fun `the box has to be inside the world border`() {
        wake { world.border.center = Vec2d(-4.0, 0.0); world.border.setSize(10.0) }.assertStands(0.5, 64.0, 2.5, -180.0f)
        wake { world.border.center = Vec2d(-4.0, -3.0); world.border.setSize(10.0) }.assertStands(-0.5, 64.0, 1.5, -134.99998f)
    }

    fun `waking keeps velocity, previous position and head yaw, and frees a coloured bed`() {
        val session = world(state("stone"))
        session.bed()
        session.world.neighborShapeUpdater = ShapeUpdates.UPDATER
        val player = session.sleeper()
        val physics = player.physics()
        physics.resetOld()
        val old = physics.oldPosition
        physics.velocity.put(Vec3d(0.1, 0.2, 0.3))
        physics.forceSetHeadYaw(33.0f)
        player.stopSleeping()
        assertEquals(physics.oldPosition, old)
        assertEquals(physics.velocity.unsafe, Vec3d(0.1, 0.2, 0.3))
        assertEquals(physics.headYaw, 33.0f)
        for ((z, part) in listOf("head", "foot").withIndex()) assertEquals(session.world[BlockPosition(0, 64, z)], state("red_bed", "part" to part, "facing" to "north", "occupied" to "false"))
    }

    fun `only the animation moves the player, not cleared metadata or a missing bed`() {
        val session = world(state("stone"))
        session.bed()
        val player = session.sleeper()
        assertEquals(player.physics.position, Vec3d(0.5, 64.6875, 0.5))
        player.sleep(null)
        assertEquals(player.physics.position, Vec3d(0.5, 64.6875, 0.5))

        player.sleep()
        session.world.entities.add(5, null, player)
        PlayPacketTestUtil.read(session, "05 00", ::EntityAnimationS2CP).handle(session)
        player.assertStands(1.5, 64.0, 0.5, 90.0f)

        player.physics.forceTeleport(Vec3d(3.0, 70.0, 3.0))
        session[0, 64, 0] = null
        player.sleep()
        player.stopSleeping()
        assertEquals(player.physics.position, Vec3d(3.0, 70.0, 3.0))
        assertNull(player.bedPosition)
    }

    fun `health 0 wakes nobody`() {
        val session = world(state("stone"))
        session.bed()
        val player = session.sleeper()
        val alive = world(state("stone")).also { it.bed() }.sleeper()
        fun asleep() {
            assertEquals(player.pose, Poses.SLEEPING)
            assertEquals(player.bedPosition, bed)
            assertEquals(player.physics.position, alive.physics.position)
            assertEquals(session.world[bed], state("red_bed", "part" to "head", "facing" to "north", "occupied" to "true"))
        }
        player.applySetHealth(0.0f, 20, 5.0f)
        asleep()
        player.data[session.registries.getEntityDataIndex(Entity.POSE_DATA)!!] = Poses.DYING
        fun tick(count: Int) = listOf(player, alive).forEach { it.tick(count) }
        tick(1)
        asleep()
        assertEquals(player.deathTime, 1)
        tick(18)
        assertFalse(player.removed)
        tick(1)
        asleep()
        assertTrue(player.removed)

        val next = player.respawn(modifiers = false, entityData = false)
        assertNull(next.bedPosition)
        assertEquals(next.pose, Poses.STANDING)
        assertFalse(next.isDeadOrDying)
    }

    fun `damage wakes the player before it dies`() {
        val session = world(state("stone"))
        session.bed()
        session.world.neighborShapeUpdater = ShapeUpdates.UPDATER
        val player = session.sleeper()
        session.world.entities.add(5, null, player)
        PlayPacketTestUtil.read(session, "05 00", ::EntityAnimationS2CP).handle(session)
        player.applySetHealth(0.0f, 20, 5.0f)
        player.assertStands(1.5, 64.0, 0.5, 90.0f)
        assertEquals(session.world[bed], state("red_bed", "part" to "head", "facing" to "north", "occupied" to "false"))
        player.tick(1)
        assertEquals(player.pose, Poses.STANDING)
    }

    private fun PlaySession.villager(): LivingEntity {
        val villager = registries.entityType[minecraft("villager")]!!.build(this, Vec3d(5.0, 64.0, 5.0), EntityRotation(0.0f, 0.0f), EntityData(this), null) as LivingEntity
        villager.init()
        world.entities.add(20, null, villager)
        villager.data[villager.index("LIVING_ENTITY_HEALTH")] = 20.0f
        return villager
    }

    fun `a dying villager leaves the bed`() {
        val session = world(state("stone"))
        session.bed()
        val villager = session.villager()
        villager.sleep()
        assertEquals(villager.physics.position, Vec3d(0.5, 64.6875, 0.5))
        villager.handleEvent(3)
        assertEquals(villager.physics.position, Vec3d(1.5, 64.0, 0.5))
        assertEquals(villager.pose, Poses.DYING)
        assertNull(villager.bedPosition)
    }

    fun `the first tick ends a sleep where no bed counts`() {
        val session = world(state("stone"))
        val villager = session.villager()
        villager.sleep()
        villager.forceTick()
        assertEquals(villager.pose, Poses.STANDING)
        assertNull(villager.bedPosition)
        assertEquals(villager.physics.position, Vec3d(5.0, 64.0, 5.0))

        session.bed("straw_bed")
        session[0, 64, 1] = null
        val straw = session.villager()
        straw.sleep()
        assertEquals(straw.physics.position, Vec3d(5.0, 64.0, 5.0))
        straw.forceTick()
        assertEquals(straw.physics.position, Vec3d(1.5, 64.0, 0.5))
        assertNull(session.world[bed])
    }

    fun `sleeping position by bed`() {
        val session = world(state("stone"))
        session.bed("straw_bed")
        assertEquals(BedStandUp.sleepPosition(session.world, bed), Vec3d(0.5, 64.375, 0.5))
        session[0, 64, 1] = null
        assertNull(BedStandUp.sleepPosition(session.world, bed))
        assertNull(BedStandUp.sleepPosition(session.world, bed + Directions.UP))
    }
}
