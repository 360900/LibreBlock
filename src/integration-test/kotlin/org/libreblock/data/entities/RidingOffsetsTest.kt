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
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.AgeableMob
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.animal.PolarBear
import org.libreblock.data.entities.entities.animal.Strider
import org.libreblock.data.entities.entities.animal.horse.AbstractHorse
import org.libreblock.data.entities.entities.animal.horse.Camel
import org.libreblock.data.entities.entities.monster.Phantom
import org.libreblock.data.entities.entities.monster.Slime
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.properties.EntityAttachments
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.time.WorldTime
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

/** Passenger and riding offsets of entity/interpolation-tracking 35 to 40 and physics/vehicles 41 and 42, with the baby and scale rules of entity/types. */
@Test(groups = ["entities"])
class RidingOffsetsTest {

    private fun <T : Entity> PlaySession.spawn(name: String, yaw: Float = 0.0f): T {
        val entity = registries.entityType[minecraft(name)]!!.build(this, Vec3d(0.0, 64.0, 0.0), EntityRotation(yaw, 0.0f), null, UUID.randomUUID())!!
        entity.init()
        world.entities.add(null, UUID.randomUUID(), entity)
        @Suppress("UNCHECKED_CAST")
        return entity as T
    }

    private fun PlaySession.rider(): RemotePlayerEntity {
        val player = RemotePlayerEntity(this, registries.entityType[PlayerEntity]!!, EntityData(this), Vec3d.EMPTY, EntityRotation.EMPTY, PlayerAdditional("Rider"))
        player.init()
        world.entities.add(null, UUID.randomUUID(), player)
        return player
    }

    private fun Entity.set(field: EntityDataField, value: Any) {
        val registries = session.registries
        data[registries.getEntityDataIndex(field) ?: (1000 + registries.entityDataIndexMap.size).also { registries.entityDataIndexMap[field] = it }] = value
    }

    private fun Entity.baby() = set(AgeableMob.BABY, true)

    private fun session() = createSession().apply { registries.parent = CreativeTestUtil.vanilla }

    private fun field(owner: Class<*>, name: String) = owner.getDeclaredField(name).apply { isAccessible = true }.get(null) as EntityDataField

    private fun Entity.seat(vararg riders: Entity) = riders.forEach { assertTrue(it.attachment.mount(this)) }

    private fun Entity.assertRider(rider: Entity, y: Double, z: Double = 0.0, margin: Double = 0.0) {
        positionPassenger(rider)
        val position = rider.physics.position
        assertEquals(position.x, 0.0, margin, "x of $position")
        assertEquals(position.y, 64.0 + y - 0.6, margin, "y of $position")
        assertEquals(position.z, z, margin, "z of $position")
    }

    private fun assertPoint(actual: Vec3d, x: Double, y: Double, z: Double, margin: Double = 0.0) {
        assertEquals(actual.x, x, margin, "x of $actual")
        assertEquals(actual.y, y, margin, "y of $actual")
        assertEquals(actual.z, z, margin, "z of $actual")
    }

    private fun PlaySession.camel(lastPoseTick: Long, sitting: Boolean, baby: Boolean = false): Camel {
        world.time = WorldTime(age = 200L)
        val camel = spawn<Camel>("camel")
        if (baby) camel.baby()
        camel.lastPoseTick = lastPoseTick
        camel.data[Entity.POSE_DATA] = if (sitting) Poses.SITTING else Poses.STANDING
        return camel
    }

    fun `camel seat heights while standing, sitting down and standing up`() {
        val session = session()
        session.camel(100L, false).let { camel -> camel.seat(session.rider()); camel.assertRider(camel.attachment.firstPassenger!!, 2.0, 0.5) }
        session.camel(-186L, true).let { camel -> camel.seat(session.rider()); camel.assertRider(camel.attachment.firstPassenger!!, 1.6924999952316284, 0.5) }
        session.camel(190L, false).let { camel -> camel.seat(session.rider()); camel.assertRider(camel.attachment.firstPassenger!!, 1.0775001049041748, 0.5) }
        session.camel(-166L, true).let { camel ->
            val front = session.rider()
            val rear = session.rider()
            camel.seat(front, rear)
            camel.assertRider(rear, 1.3235000371932983, -0.699999988079071)
        }
        session.camel(160L, false).let { camel ->
            val front = session.rider()
            val rear = session.rider()
            camel.seat(front, rear)
            camel.assertRider(rear, 1.520300030708313, -0.699999988079071)
        }
    }

    fun `baby camel seat uses the age scale 0_6`() {
        val session = session()
        val camel = session.camel(100L, false, baby = true)
        val rider = session.rider()
        camel.seat(rider)
        assertEquals(camel.attachmentScale, 0.6f)
        camel.assertRider(rider, 1.306249976158142, 0.30000001192092896)
    }

    fun `strider seat with the client rider bob`() {
        val session = session()
        for (baby in listOf(false, true)) {
            val strider = session.spawn<Strider>("strider")
            if (baby) strider.baby()
            val rider = session.rider()
            strider.seat(rider)
            strider.assertRider(rider, if (baby) 0.65625 else 1.7000000476837158)
            strider.walk.update(0.1f, 1.0f, 1.0f)
            strider.walk.update(0.1f, 1.0f, 1.0f)
            strider.assertRider(rider, if (baby) 0.65625 + 0.011464077048003674 else 1.7000000476837158 + 0.022928154096007347)
        }
    }

    fun `slime seat drops by a 64th of a block per size`() {
        val session = session()
        val size = field(Slime::class.java, "SIZE_DATA")
        for ((value, y) in listOf(1 to 0.5043749809265137, 4 to 2.0174999237060547)) {
            val slime = session.spawn<Slime>("slime")
            slime.set(size, value)
            val rider = session.rider()
            slime.seat(rider)
            slime.assertRider(rider, y)
        }
    }

    fun `phantom attachment points follow its size`() {
        val session = session()
        val phantom = session.spawn<Phantom>("phantom")
        phantom.set(field(Phantom::class.java, "SIZE_DATA"), 2)
        val factor = (1.0f + 0.15f * 2).toDouble()
        assertPoint(phantom.passengerPoint(0), 0.0, 0.3375f.toDouble() * factor, 0.0)
        assertPoint(phantom.vehicleAttachment(phantom), 0.0, 0.125f.toDouble() * factor, 0.0)
    }

    fun `goat seat in the long jumping pose`() {
        val session = session()
        for ((baby, normal, jumping) in listOf(Triple(false, 1.1124999523162842, 0.778749953359366), Triple(true, 0.53125, 0.3718749936670065))) {
            val goat = session.spawn<LivingEntity>("goat")
            if (baby) goat.baby()
            val rider = session.rider()
            goat.seat(rider)
            goat.assertRider(rider, normal)
            goat.data[Entity.POSE_DATA] = Poses.LONG_JUMPING
            goat.assertRider(rider, jumping)
        }
    }

    fun `polar bear seat follows the standing size`() {
        val session = session()
        val standing = field(PolarBear::class.java, "IS_STANDING_DATA")
        for ((baby, y) in listOf(false to 2.0999999046325684, true to 0.9375)) {
            val bear = session.spawn<PolarBear>("polar_bear")
            if (baby) bear.baby()
            bear.set(standing, true)
            repeat(4) { bear.forceTick() }
            val rider = session.rider()
            bear.seat(rider)
            bear.assertRider(rider, y)
        }
    }

    fun `equine mounts snap a new passenger to their previous head yaw and pitch`() {
        val session = session()
        for (name in listOf("horse", "donkey", "llama", "camel")) {
            val mount = session.spawn<AbstractHorse>(name)
            mount.oldHeadYaw = 400.0f
            mount.physics.setOld(mount.physics.position, EntityRotation(0.0f, -120.0f))
            val rider = session.rider()
            rider.forceRotate(EntityRotation(10.0f, 5.0f))
            mount.seat(rider)
            assertEquals(rider.physics.rotation, EntityRotation(40.0f, -90.0f), name)
            assertEquals(rider.physics.oldRotation, EntityRotation(40.0f, -90.0f), name)
        }
        val pig = session.spawn<Entity>("pig")
        val rider = session.rider()
        rider.forceRotate(EntityRotation(10.0f, 5.0f))
        pig.seat(rider)
        assertEquals(rider.physics.rotation, EntityRotation(10.0f, 5.0f))
    }

    fun `age scales`() {
        val session = session()
        for ((name, scale) in listOf("armadillo" to 0.6f, "camel" to 0.6f, "camel_husk" to 0.6f, "dolphin" to 0.65f, "goat" to 0.55f, "happy_ghast" to 0.2375f, "turtle" to 0.3f, "horse" to 0.5f, "pig" to 0.5f, "strider" to 0.5f)) {
            assertEquals(EntityAttachments.ageScale(session.registries.entityType[minecraft(name)]!!), scale, name)
        }
    }

    fun `baby passenger points`() {
        val session = session()
        val table = mapOf(
            "cow" to Vec3d(0.0, 0.75, 0.0),
            "donkey" to Vec3d(0.0, 0.765625, -0.15625),
            "goat" to Vec3d(0.0, 0.53125, 0.0),
            "horse" to Vec3d(0.0, 1.0325, 0.0),
            "llama" to Vec3d(0.0, 0.81, -0.15),
            "trader_llama" to Vec3d(0.0, 0.81, -0.15),
            "mule" to Vec3d(0.0, 0.815625, -0.15625),
            "nautilus" to Vec3d(0.0, 0.5, 0.0),
            "pig" to Vec3d(0.0, 0.5, 0.0),
            "polar_bear" to Vec3d(0.0, 0.625, 0.0),
            "sheep" to Vec3d(0.0, 0.5625, 0.0),
            "skeleton_horse" to Vec3d(0.0, 0.945, 0.0),
            "zombie_horse" to Vec3d(0.0, 0.945, 0.0),
            "strider" to Vec3d(0.0, 0.65625, 0.0),
            "wolf" to Vec3d(0.0, 0.4375, 0.0),
        )
        for ((name, point) in table) {
            val entity = session.spawn<LivingEntity>(name)
            entity.baby()
            assertPoint(entity.passengerPoint(0), point.x, point.y, point.z, 1.0E-6)
        }
        val ghast = session.spawn<LivingEntity>("happy_ghast")
        ghast.baby()
        val seats = listOf(Vec3d(0.0, 0.95, 0.40375), Vec3d(-0.40375, 0.95, 0.0), Vec3d(0.0, 0.95, -0.40375), Vec3d(0.40375, 0.95, 0.0))
        for ((index, seat) in seats.withIndex()) assertPoint(ghast.passengerPoint(index), seat.x, seat.y, seat.z, 1.0E-6)
        assertPoint(ghast.vehicleAttachment(ghast), 0.0, -0.11875, 0.0, 1.0E-6)
    }

    fun `babies that are scaled adults scale the adult seat`() {
        val session = session()
        val sniffer = session.spawn<LivingEntity>("sniffer")
        sniffer.baby()
        assertPoint(sniffer.passengerPoint(0), 0.0, 1.046875, 0.0)
        val cube = session.spawn<LivingEntity>("sulfur_cube")
        assertPoint(cube.passengerPoint(0), 0.0, 0.474375, 0.0, 1.0E-6)
        cube.baby()
        assertPoint(cube.passengerPoint(0), 0.0, 0.4821875, 0.0, 1.0E-6)
    }

    fun `dimensions follow scale and age changes`() {
        val pig = session().spawn<LivingEntity>("pig")
        val width = pig.type.width
        val height = pig.type.height
        assertEquals(pig.dimensions.x, width)
        assertEquals(pig.dimensions.y, height)
        pig.attributes.getOrCreate(MinecraftAttributes.SCALE).base = 2.0
        assertEquals(pig.dimensions.x, width * 2.0f)
        assertEquals(pig.dimensions.y, height * 2.0f)
        pig.baby()
        val baby = pig.type.babySize
        assertEquals(pig.dimensions.x, (baby?.width ?: (width * 0.5f)) * 2.0f)
        pig.attributes.getOrCreate(MinecraftAttributes.SCALE).base = 1.0
        assertEquals(pig.dimensions.y, baby?.height ?: (height * 0.5f))
    }

    fun `scale multiplies the attachment points and the rearing offset`() {
        val session = session()
        val horse = session.spawn<AbstractHorse>("horse")
        horse.attributes.getOrCreate(MinecraftAttributes.SCALE).base = 2.0
        horse.oldStand = 1.0f
        val rider = session.rider()
        horse.seat(rider)
        assertPoint(horse.passengerAttachment(rider), 0.0, 2.8875000476837158 + 0.15 * 2.0, -0.7 * 2.0)

        val baby = session.spawn<AbstractHorse>("horse")
        baby.baby()
        baby.oldStand = 1.0f
        val small = session.rider()
        baby.seat(small)
        assertPoint(baby.passengerAttachment(small), 0.0, 1.0325 + 0.15 * 0.5, -0.7 * 0.5, 1.0E-6)

        small.attributes.getOrCreate(MinecraftAttributes.SCALE).base = 2.0
        assertPoint(small.vehicleAttachment(baby), 0.0, 1.2, 0.0)

        val ghast = session.spawn<LivingEntity>("happy_ghast")
        ghast.attributes.getOrCreate(MinecraftAttributes.SCALE).base = 2.0
        assertPoint(ghast.passengerPoint(0), 0.0, 4.0, 1.7000000476837158)
    }
}
