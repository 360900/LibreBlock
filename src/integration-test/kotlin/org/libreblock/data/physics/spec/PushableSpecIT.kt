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
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.monster.Vex
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.vehicle.AbstractMinecart
import org.libreblock.data.entities.entities.vehicle.Minecart
import org.libreblock.data.entities.entities.vehicle.boat.Boat
import org.libreblock.data.physics.spec.MovementSpecUtil.FLOOR
import org.libreblock.data.physics.spec.MovementSpecUtil.set
import org.libreblock.data.physics.spec.MovementSpecUtil.spawn
import org.libreblock.data.physics.spec.MovementSpecUtil.state
import org.libreblock.data.physics.spec.MovementSpecUtil.tag
import org.libreblock.data.physics.spec.MovementSpecUtil.velocity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.physics.parts.EntityPushPhysics
import org.libreblock.physics.parts.OutOfBlockPusher.tryPushOutOfBlock
import org.libreblock.physics.parts.EntityPushPhysics.isPushable
import org.libreblock.physics.parts.EntityPushPhysics.isSpectator
import org.libreblock.physics.parts.EntityPushPhysics.pushBy
import org.libreblock.physics.parts.climbing.ClimbingPhysics
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.test.testEntryGamemode
import org.libreblock.test.testGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.Random
import java.util.UUID
import kotlin.math.sqrt

/** block/signals-pushable test vectors, Part C. */
@Test(groups = ["physics"], dependsOnGroups = ["block"])
class PushableSpecIT {
    private var ids = 100

    private fun world(): PlaySession {
        val session = createSession(2)
        session.registries.parent = CreativeTestUtil.vanilla
        session.world.fill(BlockPosition(-32, 63, -32), BlockPosition(47, 63, 47), session.state("stone"))
        return session
    }

    private fun PlaySession.entity(name: String, x: Double = 8.5, y: Double = FLOOR, z: Double = 8.5): Entity {
        val entity = registries.entityType[minecraft(name)]!!.build(this, Vec3d(x, y, z), EntityRotation.EMPTY, EntityData(this), null)!!
        entity.init()
        world.entities.add(ids++, null, entity)
        return entity
    }

    /** A remote player; [gamemode]: the game mode of its tab list entry, null for no entry. */
    private fun PlaySession.remote(gamemode: Gamemodes?, x: Double = 8.5, z: Double = 8.5): RemotePlayerEntity {
        val additional = PlayerAdditional("remote")
        val player = RemotePlayerEntity(this, registries.entityType[PlayerEntity]!!, EntityData(this), Vec3d(x, FLOOR, z), EntityRotation.EMPTY, additional)
        player.init()
        val uuid = UUID.randomUUID()
        world.entities.add(ids++, uuid, player)
        if (gamemode != null) {
            tabList.uuid[uuid] = additional
            player.testGamemode(gamemode)
        }
        return player
    }

    private fun Entity.set(name: String, value: Any?) {
        var registries: Registries? = session.registries
        while (registries != null) {
            registries.entityDataIndexMap.entries.firstOrNull { name in it.key.names }?.let { return data.set(it.value, value) }
            registries = registries.parent
        }
        throw NoSuchElementException(name)
    }

    private fun Entity.kill() = set("LIVING_ENTITY_HEALTH", 0.0f)

    private infix fun Entity.rides(vehicle: Entity) {
        attachment.vehicle = vehicle
    }

    /** A ladder in the climbable tag at the block of (x, 64, z). */
    private fun PlaySession.ladder(x: Int, z: Int) {
        tag(ClimbingPhysics.TAG, "ladder")
        this[x, 64, z] = state("ladder")
    }

    private fun PlaySession.onLadder(name: String): Entity {
        ladder(20, 20)
        return entity(name, 20.5, FLOOR, 20.5)
    }

    private fun candidate(mover: Entity?, other: Entity) = EntityPushPhysics.isCandidate(mover, other)

    fun `pushable living entities`() {
        val session = world()
        val zombie = session.entity("zombie")
        assertTrue(zombie.isPushable())
        zombie.kill()
        assertFalse(zombie.isPushable())
        assertFalse(session.onLadder("zombie").isPushable())
        val removed = session.entity("zombie")
        removed.removed = true
        assertFalse(removed.isPushable())

        assertFalse(session.remote(Gamemodes.SPECTATOR).isPushable())
        assertTrue(session.remote(Gamemodes.SURVIVAL).isPushable())
        assertTrue(session.remote(null).isPushable())
        for (name in listOf("shulker", "happy_ghast", "ender_dragon", "pig")) assertTrue(session.entity(name).isPushable(), name)
    }

    fun `player game mode comes from the entry only`() {
        val session = world()
        for (mode in listOf(Gamemodes.SPECTATOR, Gamemodes.CREATIVE)) {
            val additional = PlayerAdditional("remote", gamemode = mode)
            val player = RemotePlayerEntity(session, session.registries.entityType[PlayerEntity]!!, EntityData(session), Vec3d(8.5, FLOOR, 8.5), EntityRotation.EMPTY, additional)
            player.init()
            assertFalse(player.isSpectator)
            assertFalse(player.gamemode == Gamemodes.SPECTATOR)
            assertFalse(player.gamemode == Gamemodes.CREATIVE)
            assertTrue(player.isPushable())
        }
    }

    fun `the local player's spectator rule reads its entry, not the local game mode`() {
        val local = world().spawn()
        local.testEntryGamemode(Gamemodes.SURVIVAL)
        local.localGamemode = Gamemodes.SPECTATOR
        assertFalse(local.isSpectator)
        assertTrue(local.isPushable())

        val entry = world().spawn()
        entry.testEntryGamemode(Gamemodes.SPECTATOR)
        entry.localGamemode = Gamemodes.SURVIVAL
        assertTrue(entry.isSpectator)
        assertFalse(entry.isPushable())
    }

    fun `the local player on a ladder`() {
        val session = world()
        session.ladder(0, 0)
        val player = session.spawn()
        assertFalse(player.isPushable())
        player.abilities = player.abilities.copy(allowFly = true, flying = true)
        assertTrue(player.isPushable())
    }

    fun `climbing rules per type`() {
        val session = world()
        val spider = session.entity("spider")
        assertTrue(spider.isPushable())
        spider.set("SPIDER_FLAGS", 0x01.toByte())
        assertFalse(spider.isPushable())
        val cave = session.onLadder("cave_spider")
        assertTrue(cave.isPushable())
        cave.set("SPIDER_FLAGS", 0x01.toByte())
        assertFalse(cave.isPushable())
        for (name in listOf("phantom", "ghast", "happy_ghast")) assertTrue(session.onLadder(name).isPushable(), name)
    }

    fun `horse family, parrot, warden and creaking`() {
        val session = world()
        val horse = session.entity("horse")
        assertTrue(horse.isPushable())
        val rider = session.entity("zombie")
        rider rides horse
        assertFalse(horse.isPushable())
        rider.attachment.vehicle = null
        horse.kill()
        assertTrue(horse.isPushable())
        for (name in listOf("donkey", "mule", "llama", "trader_llama", "skeleton_horse", "zombie_horse", "camel", "camel_husk")) {
            val mount = session.onLadder(name)
            assertTrue(mount.isPushable(), name)
            session.entity("zombie") rides mount
            assertFalse(mount.isPushable(), name)
        }

        val pig = session.entity("pig")
        session.entity("zombie") rides pig
        assertTrue(pig.isPushable())

        val parrot = session.onLadder("parrot")
        parrot.kill()
        assertTrue(parrot.isPushable())

        val warden = session.entity("warden")
        assertTrue(warden.isPushable())
        warden.data[Entity.POSE_DATA] = Poses.EMERGING
        assertFalse(warden.isPushable())
        warden.data[Entity.POSE_DATA] = Poses.DIGGING
        assertFalse(warden.isPushable())
        warden.data[Entity.POSE_DATA] = Poses.ROARING
        assertTrue(warden.isPushable())

        val creaking = session.entity("creaking")
        assertTrue(creaking.isPushable())
        creaking.set("CREAKING_CAN_MOVE", false)
        assertFalse(creaking.isPushable())
    }

    fun `other types`() {
        val session = world()
        for (name in listOf("armor_stand", "bat", "marker", "block_display", "item_display", "text_display", "interaction", "item", "arrow", "falling_block", "item_frame", "end_crystal")) {
            assertFalse(session.entity(name).isPushable(), name)
        }
        for (name in listOf("oak_boat", "oak_chest_boat", "bamboo_raft", "bamboo_chest_raft", "minecart", "chest_minecart", "furnace_minecart", "tnt_minecart", "hopper_minecart", "spawner_minecart", "command_block_minecart")) {
            assertTrue(session.entity(name).isPushable(), name)
        }
    }

    fun collidable() {
        val session = world()
        val player = session.spawn()
        assertTrue(session.entity("oak_boat").isCollidableWith(player))
        assertTrue(session.entity("bamboo_chest_raft").isCollidableWith(null))
        for (name in listOf("minecart", "zombie", "armor_stand", "marker", "interaction")) assertFalse(session.entity(name).isCollidableWith(player), name)
        assertFalse(session.remote(Gamemodes.SURVIVAL).isCollidableWith(player))

        val shulker = session.entity("shulker")
        assertTrue(shulker.isCollidableWith(player))
        assertTrue(shulker.isCollidableWith(null))
        shulker.kill()
        assertFalse(shulker.isCollidableWith(player))
        assertFalse(shulker.isPushable())
        val climbing = session.onLadder("shulker")
        assertFalse(climbing.isPushable())
        assertTrue(climbing.isCollidableWith(player))
    }

    fun `happy ghast collidability`() {
        val session = world()
        val player = session.spawn()
        val zombie = session.entity("zombie")
        val ghast = session.entity("happy_ghast", 0.0, 100.0, 0.0)
        val top = ghast.physics.aabb!!.max.y
        player.forceTeleport(Vec3d(0.0, top, 0.0))
        assertTrue(ghast.isCollidableWith(player))
        player.forceTeleport(Vec3d(0.0, top - 0.1, 0.0))
        assertFalse(ghast.isCollidableWith(player))
        assertFalse(ghast.isCollidableWith(zombie))
        assertFalse(ghast.isCollidableWith(null))

        ghast.set("HAPPY_GHAST_STAYS_STILL", true)
        assertTrue(ghast.isCollidableWith(zombie))
        assertTrue(ghast.isCollidableWith(null))
        ghast.kill()
        assertFalse(ghast.isCollidableWith(zombie))
        val baby = session.entity("happy_ghast", 0.0, 120.0, 0.0)
        baby.set("AGEABLE_IS_BABY", true)
        baby.set("HAPPY_GHAST_STAYS_STILL", true)
        assertFalse(baby.isCollidableWith(zombie))
        player.forceTeleport(Vec3d(0.0, 130.0, 0.0))
        assertFalse(baby.isCollidableWith(player))

        val carrier = session.entity("happy_ghast", 0.0, 140.0, 0.0)
        val other = session.entity("happy_ghast", 20.0, 140.0, 0.0)
        assertFalse(carrier.isCollidableWith(other))
        zombie rides carrier
        assertTrue(carrier.isCollidableWith(other))
        assertFalse(carrier.isCollidableWith(null))
        assertFalse(carrier.isCollidableWith(session.entity("pig")))
    }

    fun `candidates of the local player`() {
        val session = world()
        val player = session.spawn()
        assertFalse(candidate(player, session.entity("zombie")))
        val boat = session.entity("oak_boat")
        assertTrue(candidate(player, boat))
        val shulker = session.entity("shulker")
        assertTrue(candidate(player, shulker))
        shulker.kill()
        assertFalse(candidate(player, shulker))
        assertFalse(candidate(player, session.entity("minecart")))
        assertFalse(candidate(player, player))

        player rides boat
        assertFalse(candidate(player, boat))
        assertTrue(candidate(player, session.entity("oak_boat")))
    }

    fun `candidates of boats, minecarts and wind charges`() {
        val session = world()
        val boat = session.entity("oak_boat")
        val zombie = session.entity("zombie")
        assertTrue(candidate(boat, zombie))
        zombie.kill()
        assertFalse(candidate(boat, zombie))
        assertFalse(candidate(boat, session.entity("armor_stand")))
        assertTrue(candidate(boat, session.entity("minecart")))
        assertFalse(candidate(boat, session.entity("item")))
        assertFalse(candidate(boat, session.remote(Gamemodes.SPECTATOR)))
        assertTrue(candidate(boat, session.remote(null)))
        val horse = session.entity("horse")
        session.entity("zombie") rides horse
        assertFalse(candidate(boat, horse))
        val pig = session.entity("pig")
        session.entity("zombie") rides pig
        assertTrue(candidate(boat, pig))
        val passenger = session.entity("zombie")
        passenger rides boat
        assertFalse(candidate(boat, passenger))
        val stacked = session.entity("chicken")
        stacked rides passenger
        assertFalse(candidate(boat, stacked))
        assertFalse(candidate(boat, boat))

        val cart = session.entity("minecart")
        assertTrue(candidate(cart, session.entity("oak_boat")))
        assertFalse(candidate(cart, session.onLadder("zombie")))
        assertTrue(candidate(cart, session.entity("zombie")))

        val charge = session.entity("wind_charge")
        assertFalse(candidate(charge, session.entity("breeze_wind_charge")))
        assertFalse(candidate(session.entity("breeze_wind_charge"), charge))
        assertTrue(candidate(charge, session.entity("oak_boat")))
        assertFalse(candidate(charge, session.entity("zombie")))
    }

    /** Statement 26.4 and the entity collisions of the level (physics/movement 104). */
    fun `box tests`() {
        val session = world()
        val player = session.spawn(x = 30.5)
        val zombie = session.entity("zombie")
        assertFalse(candidate(null, zombie))
        assertTrue(candidate(null, session.entity("shulker", z = 20.5)))
        assertFalse(candidate(null, session.entity("minecart", z = 22.5)))

        val box = zombie.physics.aabb!!
        assertTrue(session.world.isSpaceEmpty(player, box, entities = true))
        assertFalse(session.world.isSpaceEmpty(session.entity("oak_boat", z = 24.5), box, entities = true))
        assertTrue(session.world.hasBoatCollision(box))
        zombie.kill()
        assertFalse(session.world.hasBoatCollision(box))

        val boat = session.entity("oak_boat")
        assertFalse(session.world.isSpaceEmpty(player, box, entities = true))
        assertTrue(session.world.isSpaceEmpty(boat, box, entities = true))
        fun cube(edge: Double) = AABB(8.5, FLOOR + 0.1, 8.5, 8.5 + edge, FLOOR + 0.1 + edge, 8.5 + edge)
        assertTrue(session.world.isSpaceEmpty(player, cube(5.0E-8), entities = true))
        assertFalse(session.world.hasBoatCollision(cube(5.0E-8)))
        assertFalse(session.world.isSpaceEmpty(player, cube(1.0E-6), entities = true))
        assertTrue(session.world.hasBoatCollision(cube(1.0E-6)))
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

    private fun impulse(separation: Double) = separation * 0.05f / sqrt(separation)

    private fun Entity.assertVelocity(x: Double) {
        assertEquals(physics.velocity.x, x, 1.0E-12, "vx of $this")
        assertEquals(physics.velocity.z, 0.0, 1.0E-12, "vz of $this")
    }

    fun `a push moves both when each is free and pushable`() {
        val session = world()
        val player = session.spawn(x = 1.0)
        val zombie = session.entity("zombie", 0.5, FLOOR, 0.5) as LivingEntity
        player.physics().pushBy(zombie)
        player.velocity(impulse(0.5), 0.0, 0.0, 1.0E-12)
        zombie.assertVelocity(-impulse(0.5))
    }

    fun `a pusher with a passenger is not moved`() {
        val session = world()
        val player = session.spawn(x = 1.0)
        val zombie = session.entity("zombie", 0.5, FLOOR, 0.5) as LivingEntity
        session.entity("chicken", 0.5, FLOOR + 2.0, 0.5) rides zombie
        player.physics().pushBy(zombie)
        player.velocity(impulse(0.5), 0.0, 0.0, 1.0E-12)
        zombie.assertVelocity(0.0)
    }

    fun `a player with a passenger is not moved`() {
        val session = world()
        val player = session.spawn(x = 1.0)
        val zombie = session.entity("zombie", 0.5, FLOOR, 0.5) as LivingEntity
        session.entity("parrot", 1.0, FLOOR + 2.0, 0.5) rides player
        player.physics().pushBy(zombie)
        player.velocity(0.0, 0.0, 0.0, 0.0)
        zombie.assertVelocity(-impulse(0.5))
    }

    fun `a dying pusher pushes without being moved`() {
        val session = world()
        val player = session.spawn(x = 1.0)
        val zombie = session.entity("zombie", 0.5, FLOOR, 0.5) as LivingEntity
        zombie.kill()
        player.physics().pushBy(zombie)
        player.velocity(impulse(0.5), 0.0, 0.0, 1.0E-12)
        zombie.assertVelocity(0.0)
    }

    fun `no push to a sleeping, climbing or spectating player`() {
        val sleeping = world()
        val sleeper = sleeping.spawn(x = 1.0)
        val zombie = sleeping.entity("zombie", 0.5, FLOOR, 0.5) as LivingEntity
        sleeper.set("LIVING_ENTITY_BED_POSITION", BlockPosition(1, 64, 0))
        assertTrue(sleeper.isSleeping)
        sleeper.physics().pushBy(zombie)
        sleeper.velocity(0.0, 0.0, 0.0, 0.0)
        zombie.assertVelocity(0.0)
        val boat = sleeping.entity("oak_boat", 0.5, FLOOR, 0.5) as Boat
        boat.forceTick()
        sleeper.velocity(impulse(0.5), 0.0, 0.0, 1.0E-12)
        boat.assertVelocity(-impulse(0.5))
        val cartSession = world()
        cartSession.features = setOf(minecraft("vanilla"), AbstractMinecart.MINECART_IMPROVEMENTS)
        val cartSleeper = cartSession.spawn(x = 1.0)
        cartSleeper.set("LIVING_ENTITY_BED_POSITION", BlockPosition(1, 64, 0))
        val cart = cartSession.entity("minecart", 0.5, FLOOR, 0.5) as Minecart
        cartSleeper.physics().pushBy(cart)
        cartSleeper.velocity(0.0, 0.0, 0.0, 0.0)
        cart.assertVelocity(0.0)

        val climbing = world()
        climbing.ladder(1, 0)
        val climber = climbing.spawn(x = 1.0)
        val other = climbing.entity("zombie", 0.5, FLOOR, 0.5) as LivingEntity
        climber.physics().pushBy(other)
        climber.velocity(0.0, 0.0, 0.0, 0.0)
        other.assertVelocity(0.0)
    }

    fun `pushers that never reach the player`() {
        for (name in listOf("bat", "armor_stand", "parrot")) {
            val session = world()
            val player = session.spawn(x = 1.0)
            val pusher = session.entity(name, 0.5, FLOOR, 0.5) as LivingEntity
            player.physics().pushBy(pusher)
            player.velocity(0.0, 0.0, 0.0, 0.0)
            pusher.assertVelocity(0.0)
        }
        val session = world()
        val player = session.spawn(x = 1.0)
        val spectator = session.remote(Gamemodes.SPECTATOR, 0.5, 0.5)
        player.physics().pushBy(spectator)
        player.velocity(0.0, 0.0, 0.0, 0.0)
        val boat = session.entity("oak_boat", 0.5, FLOOR, 0.5) as Boat
        player rides boat
        boat.forceTick()
        player.physics().pushBy(session.entity("zombie", 0.5, FLOOR, 0.5).also { it rides boat } as LivingEntity)
        player.velocity(0.0, 0.0, 0.0, 0.0)
        boat.assertVelocity(0.0)
    }

    fun `flat boxes of displays, markers and marker armor stands stay out of pushing`() {
        val session = world()
        val player = session.spawn(x = 1.0)
        val boat = session.entity("oak_boat", 4.5, FLOOR, 4.5)
        val cart = session.entity("minecart", 6.5, FLOOR, 6.5)
        val stand = session.entity("armor_stand", 0.8, FLOOR + 0.5, 0.5) as LivingEntity
        stand.set("ARMOR_STAND_FLAGS", 0x10.toByte())
        val flat = listOf(stand, session.entity("marker", 0.9, FLOOR + 0.5, 0.5), session.entity("block_display", 1.1, FLOOR + 0.5, 0.5), session.entity("item_display", 1.2, FLOOR + 0.5, 0.5), session.entity("text_display", 0.95, FLOOR + 0.5, 0.6))
        val playerBox = player.physics.aabb!!
        for (entity in flat) {
            val name = entity.type.identifier.toString()
            val position = entity.physics.position
            assertEquals(entity.physics.aabb, AABB(position, position), name)
            assertTrue(playerBox.intersects(AABB(position - Vec3d(0.01), position + Vec3d(0.01))), name)
            assertFalse(entity.isPushable(), name)
            for (mover in listOf(null, player, boat, cart)) assertFalse(candidate(mover, entity), "$name for $mover")
            assertFalse(EntityPushPhysics.isCandidate(null, entity, vehicle = true), name)
        }
        assertTrue(session.world.isSpaceEmpty(player, playerBox, entities = true))

        player.physics().pushBy(stand)
        player.velocity(0.0, 0.0, 0.0, 0.0)
        for (entity in flat) entity.assertVelocity(0.0)
    }

    fun `no push when either side has no physics`() {
        for (pusherSide in listOf(true, false)) {
            val session = world()
            val player = session.spawn(x = 1.0)
            val zombie = session.entity("zombie", 0.5, FLOOR, 0.5) as LivingEntity
            if (pusherSide) zombie.noPhysics = true else player.noPhysics = true
            player.physics().pushBy(zombie)
            player.velocity(0.0, 0.0, 0.0, 0.0)
            zombie.assertVelocity(0.0)
        }
    }

    fun `a vex does not push during its own tick`() {
        val session = world()
        val vex = session.entity("vex", 0.5, FLOOR, 0.5) as Vex
        val player = session.spawn(x = 1.0)
        var duringTick: Boolean? = null
        vex.force("random", object : Random() {
            override fun nextInt(bound: Int): Int {
                if (duringTick == null) {
                    duringTick = vex.noPhysics
                    player.physics().pushBy(vex)
                }
                return 0
            }
        })
        vex.tick()
        assertEquals(duringTick, true)
        player.velocity(0.0, 0.0, 0.0, 0.0)
        assertFalse(vex.noPhysics)
        vex.physics.velocity.x = 0.0
        vex.physics.velocity.z = 0.0
        val separation = player.physics.position.x - vex.physics.position.x
        player.physics().pushBy(vex)
        player.velocity(impulse(separation), 0.0, 0.0, 1.0E-12)
        vex.assertVelocity(-impulse(separation))
    }

    fun `an ender dragon never has physics`() {
        val session = world()
        val dragon = session.entity("ender_dragon", 0.8, FLOOR, 0.5) as LivingEntity
        assertTrue(dragon.noPhysics)
        val player = session.spawn(x = 1.0)
        player.physics().pushBy(dragon)
        player.velocity(0.0, 0.0, 0.0, 0.0)
        dragon.assertVelocity(0.0)
    }

    fun `riding pushers push`() {
        val session = world()
        val player = session.spawn(x = 1.0)
        val zombie = session.entity("zombie", 0.5, FLOOR, 0.5) as LivingEntity
        zombie rides session.entity("chicken", 0.5, FLOOR, 0.5)
        zombie.forceTick()
        assertTrue(player.physics.velocity.x > 0.0)
    }

    fun `boats push only the local player`() {
        val session = world()
        val player = session.spawn(x = 1.0)
        val zombie = session.entity("zombie", 1.0, FLOOR, 0.5) as LivingEntity
        val boat = session.entity("oak_boat", 0.5, FLOOR, 0.5) as Boat
        boat.forceTick()
        player.velocity(impulse(0.5), 0.0, 0.0, 1.0E-12)
        zombie.assertVelocity(0.0)
        boat.assertVelocity(-impulse(0.5))
    }

    fun `living pushers do not push other entities`() {
        val session = world()
        val player: LocalPlayerEntity = session.spawn(x = 30.5)
        val zombie = session.entity("zombie", 0.5, FLOOR, 0.5)
        val remote = session.remote(Gamemodes.SURVIVAL, 1.0, 0.5)
        val pig = session.entity("pig", 0.2, FLOOR, 0.5)
        for (entity in listOf(zombie, remote, pig)) entity.forceTick()
        for (entity in listOf(zombie, remote, pig)) entity.assertVelocity(0.0)
        player.velocity(0.0, 0.0, 0.0, 0.0)
    }

    fun `suffocation follows the runtime tag`() {
        val session = world()
        session[0, 64, 0] = session.state("stone")
        val player = session.spawn()
        val tag = minecraft("causes_suffocation")
        session.tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(mapOf(tag to Tag(setOf(session.state("granite").block))))))
        player.physics().tryPushOutOfBlock()
        player.velocity(0.0, 0.0, 0.0, 0.0)
        session.tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(mapOf(tag to Tag(setOf(session.state("stone").block))))))
        player.physics().tryPushOutOfBlock()
        player.velocity(0.1, 0.0, 0.0, 0.0)
    }
}
