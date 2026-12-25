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
import org.libreblock.data.container.Container
import org.libreblock.data.container.ContainerClicks
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.HorseMenu
import org.libreblock.data.container.types.MountMenu
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.TamableAnimal
import org.libreblock.data.entities.entities.animal.horse.AbstractHorse
import org.libreblock.data.entities.entities.animal.horse.Horse
import org.libreblock.data.entities.entities.animal.water.Nautilus
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.physics.spec.MovementSpecUtil.FLOOR
import org.libreblock.data.physics.spec.MovementSpecUtil.packets
import org.libreblock.data.physics.spec.MovementSpecUtil.spawn
import org.libreblock.data.physics.spec.MovementSpecUtil.state
import org.libreblock.data.physics.spec.MovementSpecUtil.tick
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.play.container.ContainerClickC2SP
import org.libreblock.protocol.packets.c2s.play.entity.EntityActionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.RotationC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.vehicle.MoveVehicleC2SP
import org.libreblock.protocol.packets.s2c.play.container.ContainerItemS2CP
import org.libreblock.protocol.packets.s2c.play.container.ContainerItemsS2CP
import org.libreblock.protocol.packets.s2c.play.container.OpenEntityContainerS2CP
import org.libreblock.protocol.packets.s2c.play.entity.EntityEquipmentS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** The saddle and body slots of a mount screen are the equipment of the mount: taking the saddle out ends the control at once. */
@Test(groups = ["physics"], dependsOnGroups = ["block"])
class MountInventoryIT {
    private fun world(): PlaySession {
        val session = createSession(2)
        session.registries.parent = CreativeTestUtil.vanilla
        session.world.fill(BlockPosition(-32, 63, -32), BlockPosition(47, 63, 47), session.state("stone"))
        fun type(name: String) = session.registries.entityType[minecraft(name)]!!
        session.tags = TagManager(mapOf(MinecraftTagTypes.ENTITY_TYPE to TagList(mapOf(
            HorseMenu.CAN_EQUIP_SADDLE to Tag<RegistryItem>(setOf(type("horse"), type("donkey"), type("nautilus"))),
            HorseMenu.CAN_WEAR_HORSE_ARMOR to Tag<RegistryItem>(setOf(type("horse"))),
        ))))
        return session
    }

    private fun PlaySession.stack(name: String, count: Int = 1) = ItemStack(registries.item[minecraft(name)]!!, count)
    private fun PlaySession.buffer(write: PlayOutByteBuffer.() -> Unit) = PlayInByteBuffer(PlayOutByteBuffer(this).apply(write).toArray(), this)

    private fun PlaySession.mount(name: String, y: Double = FLOOR): LivingEntity {
        val entity = registries.entityType[minecraft(name)]!!.build(this, Vec3d(0.0, y, 0.0), EntityRotation.EMPTY, EntityData(this), null) as LivingEntity
        entity.init()
        world.entities.add(ID, null, entity)
        entity._id = ID
        return entity
    }

    private fun PlaySession.open(columns: Int = 0): MountMenu {
        OpenEntityContainerS2CP(buffer { writeVarInt(5); writeVarInt(columns); writeInt(ID) }).handle(this)
        return player.items.opened as MountMenu
    }

    private fun PlaySession.slot(slot: Int, stack: ItemStack?) = ContainerItemS2CP(buffer { writeVarInt(5); writeVarInt(1); writeShort(slot); writeItemStack(stack) }).handle(this)

    private fun PlaySession.equip(slot: EquipmentSlots, stack: ItemStack?) = EntityEquipmentS2CP(buffer { writeVarInt(ID); writeByte(slot.ordinal); writeItemStack(stack) }).handle(this)

    private fun PlaySession.rider(mount: LivingEntity): LocalPlayerEntity {
        val player = spawn()
        player.id = 1
        world.entities.add(1, null, player)
        mount.equipment[EquipmentSlots.SADDLE] = stack("saddle")
        player.attachment.vehicle = mount
        return player
    }

    fun `every write reaches the equipment of the mount`() {
        val session = world()
        session.spawn()
        val horse = session.mount("horse")
        val saddle = session.stack("saddle")
        val armor = session.stack("iron_horse_armor")
        horse.equipment[EquipmentSlots.SADDLE] = saddle
        val menu = session.open()
        assertEquals(menu[0], saddle)
        session.slot(0, null)
        assertNull(horse.equipment[EquipmentSlots.SADDLE])
        session.slot(1, armor)
        assertEquals(horse.equipment[EquipmentSlots.BODY], armor)
        ContainerItemsS2CP(session.buffer {
            writeVarInt(5); writeVarInt(2); writeVarInt(2)
            writeItemStack(saddle); writeItemStack(null)
            writeItemStack(null)
        }).handle(session)
        assertEquals(horse.equipment[EquipmentSlots.SADDLE], saddle)
        assertNull(horse.equipment[EquipmentSlots.BODY])
        session.equip(EquipmentSlots.BODY, armor)
        assertEquals(menu[1], armor)

        ContainerClicks.click(menu, 1, 0, Container.QUICK_MOVE)
        assertNull(horse.equipment[EquipmentSlots.BODY])
        ContainerClicks.click(menu, 0, 3, Container.SWAP)
        assertNull(horse.equipment[EquipmentSlots.SADDLE])
        assertEquals(session.player.items.inventory.getHotbarSlot(3), saddle)
        ContainerClicks.click(menu, 0, 3, Container.SWAP)
        assertEquals(horse.equipment[EquipmentSlots.SADDLE], saddle)
    }

    fun `an unsent click puts the equipment back`() {
        val session = world()
        session.spawn()
        val horse = session.mount("horse")
        val saddle = session.stack("saddle")
        horse.equipment[EquipmentSlots.SADDLE] = saddle
        val menu = session.open()
        val snapshot = menu.snapshot()
        menu.click(0, 0, Container.PICKUP)
        assertNull(horse.equipment[EquipmentSlots.SADDLE])
        menu.restore(snapshot)
        assertEquals(horse.equipment[EquipmentSlots.SADDLE], saddle)
        assertNull(menu.floating)
    }

    fun `the chest is new at every opening and the menu stays with its entity`() {
        val session = world()
        session.spawn()
        val horse = session.mount("donkey")
        horse.equipment[EquipmentSlots.SADDLE] = session.stack("saddle")
        val first = session.open(5)
        session.slot(2, session.stack("stone", 4))
        val second = session.open(5)
        assertNotSame(first, second)
        assertNull(second[2])
        assertEquals(first[2]?.count, 4)

        session.world.entities.remove(horse)
        val other = session.mount("donkey")
        assertNull(other.equipment[EquipmentSlots.SADDLE])
        assertSame(second.mount, horse)
        session.slot(0, null)
        assertNull(horse.equipment[EquipmentSlots.SADDLE])
    }

    fun `taking the saddle ends the ride control, putting it back returns it`() {
        val session = world()
        val horse = session.mount("horse") as Horse
        val player = session.rider(horse)
        val menu = session.open()
        player.input = PlayerMovementInput(jump = true, forward = true)
        repeat(6) { player.tick(1) }
        assertEquals(player.physics().jumpRidingScale, 0.5f, 1.0E-6f)
        assertTrue(session.packets().any { it is MoveVehicleC2SP })

        ContainerClicks.click(menu, 0, 0, Container.PICKUP)
        assertEquals(menu.floating, session.stack("saddle"))
        assertTrue(session.packets().single() is ContainerClickC2SP)
        assertNull(horse.primaryPassenger)
        assertFalse(horse.clientControlled)
        assertFalse(horse.isLocallyAuthoritative)
        assertSame(player.attachment.vehicle, horse)
        assertNull(player.physics().jumpableVehicle)

        horse.physics().velocity.put(Vec3d.EMPTY)
        val position = horse.physics.position
        horse.forceTick()
        player.tick(1)
        var packets = session.packets()
        assertEquals(player.physics().jumpRidingScale, 0.0f)
        assertEquals(horse.physics.position, position)
        assertTrue(packets.any { it is RotationC2SP }, packets.toString())
        assertTrue(packets.none { it is MoveVehicleC2SP || it is EntityActionC2SP }, packets.toString())

        player.input = PlayerMovementInput(sprint = true)
        player.tick(1)
        packets = session.packets()
        assertTrue(packets.any { it is RotationC2SP }, packets.toString())
        assertTrue(packets.none { it is MoveVehicleC2SP || it is EntityActionC2SP }, packets.toString())

        session.slot(0, session.stack("saddle"))
        assertSame(horse.primaryPassenger, player)
        assertTrue(horse.clientControlled)
        player.tick(1)
        assertTrue(session.packets().any { it is MoveVehicleC2SP })
    }

    fun `a released jump waits for the saddle`() {
        val session = world()
        val horse = session.mount("horse", 64.0) as Horse
        val player = session.rider(horse)
        horse.attributes.getOrCreate(MinecraftAttributes.HORSE_JUMP_STRENGTH).base = 0.7
        repeat(2) { horse.forceTick() }
        assertTrue(horse.physics().onGround)
        val menu = session.open()
        horse.onPlayerJump(90)
        menu.click(0, 0, Container.PICKUP)
        repeat(5) { horse.forceTick() }
        assertEquals(horse.physics().jumpPending, 1.0f)
        assertEquals(horse.physics.position.y, 64.0)
        menu.click(0, 0, Container.PICKUP)
        assertSame(horse.primaryPassenger, player)
        horse.forceTick()
        assertEquals(horse.physics().jumpPending, 0.0f)
        assertEquals(horse.physics.position.y, 64.7, 1.0E-6)
    }

    fun `a released dash waits for the saddle`() {
        val session = world()
        val nautilus = session.mount("nautilus") as Nautilus
        nautilus.data[TamableAnimal::class.java.getDeclaredField("FLAGS_DATA").apply { isAccessible = true }.get(null) as EntityDataField] = 0x04.toByte()
        session.rider(nautilus)
        nautilus.onPlayerJump(90)
        val pending = nautilus.physics().dashPending
        assertTrue(pending > 0.0f)
        nautilus.equipment[EquipmentSlots.SADDLE] = null
        repeat(3) { nautilus.forceTick() }
        assertEquals(nautilus.physics().dashPending, pending)
        nautilus.equipment[EquipmentSlots.SADDLE] = session.stack("saddle")
        nautilus.forceTick()
        assertEquals(nautilus.physics().dashPending, 0.0f)
    }

    fun `an uncontrolled mount slows down in place`() {
        for (name in listOf("horse", "donkey", "camel", "llama", "pig", "strider", "nautilus", "happy_ghast")) {
            val session = world()
            val mount = session.mount(name)
            val player = session.spawn()
            player.attachment.vehicle = mount
            assertNull(mount.primaryPassenger, name)
            mount.physics.velocity.put(Vec3d(0.1, 0.0030, -0.1))
            mount.forceTick()
            assertEquals(mount.physics.velocity.x, 0.098, 1.0E-9, name)
            assertEquals(mount.physics.velocity.y, 0.0, name)
            assertEquals(mount.physics.velocity.z, -0.098, 1.0E-9, name)
            assertEquals(mount.physics.position, Vec3d(0.0, FLOOR, 0.0), name)
        }
    }

    private fun quickMove(mount: String, columns: Int, tame: Boolean = true, setup: PlaySession.(MountMenu) -> Unit): MountMenu {
        val session = world()
        session.spawn()
        val entity = session.mount(mount) as AbstractHorse
        if (tame) entity.data[AbstractHorse.FLAGS_DATA] = 0x02.toByte()
        return session.open(columns).also { session.setup(it) }
    }

    private fun MountMenu.put(slot: Int, stack: ItemStack?) = setItem(slot, stack)
    private fun MountMenu.shift(slot: Int) = click(slot, 0, Container.QUICK_MOVE)

    /** Every filled slot of the menu outside of [ignored]. */
    private fun MountMenu.filled(ignored: IntRange = IntRange.EMPTY) = slots.indices.filter { it !in ignored && this[it] != null }.associateWith { "${this[it]!!.item.identifier.path} ${this[it]!!.count}" }

    fun `a full chest sends the stack across the player block`() {
        val chest = 2..16
        val main = quickMove("donkey", 5) { menu -> for (slot in chest) menu.put(slot, stack("dirt", 64)); menu.put(20, stack("stone", 64)) }
        main.shift(20)
        assertEquals(main.filled(chest), mapOf(44 to "stone 64"))

        val hotbar = quickMove("donkey", 5) { menu -> for (slot in chest) menu.put(slot, stack("dirt", 64)); menu.put(45, stack("stone", 64)) }
        hotbar.shift(45)
        assertEquals(hotbar.filled(chest), mapOf(17 to "stone 64"))

        val full = quickMove("donkey", 5) { menu -> for (slot in chest) menu.put(slot, stack("dirt", 64)); for (slot in 44..52) menu.put(slot, stack("dirt", 64)); menu.put(20, stack("stone", 5)) }
        full.shift(20)
        assertEquals(full.filled(chest), (44..52).associateWith { "dirt 64" } + (20 to "stone 5"))
    }

    fun `what the chest does not take goes across`() {
        val menu = quickMove("donkey", 5) { menu -> for (slot in 2..15) menu.put(slot, stack("dirt", 64)); menu.put(16, stack("stone", 60)); menu.put(17, stack("stone", 10)) }
        menu.shift(17)
        assertEquals(menu.filled(2..15), mapOf(16 to "stone 64", 44 to "stone 6"))
    }

    fun `the move ends after it crossed the player block`() {
        val menu = quickMove("horse", 0) { menu -> menu.put(2, stack("stone", 10)) }
        assertNull(menu.quickMove(2))
        assertEquals(menu.filled(), mapOf(29 to "stone 10"))
    }

    fun `a saddle goes to its slot, then the chest, then across`() {
        val donkey = quickMove("donkey", 5) { it.put(44, stack("saddle")) }
        donkey.shift(44)
        assertEquals(donkey.filled(), mapOf(0 to "saddle 1"))

        val taken = quickMove("donkey", 5) { it.put(0, stack("saddle")); it.put(44, stack("saddle")) }
        taken.shift(44)
        assertEquals(taken.filled(), mapOf(0 to "saddle 1", 2 to "saddle 1"))

        val horse = quickMove("horse", 0) { it.put(0, stack("saddle")); it.put(2, stack("saddle")) }
        horse.shift(2)
        assertEquals(horse.filled(), mapOf(0 to "saddle 1", 29 to "saddle 1"))

        val off = quickMove("horse", 0) { it.put(0, stack("saddle")) }
        off.shift(0)
        assertEquals(off.filled(), mapOf(37 to "saddle 1"))
    }

    fun `an untamed horse takes a saddle, an untamed donkey does not`() {
        val horse = quickMove("horse", 0, tame = false) { it.put(2, stack("saddle")) }
        horse.shift(2)
        assertEquals(horse.filled(), mapOf(0 to "saddle 1"))

        val donkey = quickMove("donkey", 0, tame = false) { it.put(2, stack("saddle")) }
        donkey.shift(2)
        assertEquals(donkey.filled(), mapOf(29 to "saddle 1"))
    }

    fun `armor of another mount goes to the chest`() {
        val menu = quickMove("donkey", 5) { it.put(44, stack("iron_horse_armor")) }
        menu.shift(44)
        assertEquals(menu.filled(), mapOf(2 to "iron_horse_armor 1"))
        val llama = quickMove("llama", 0) { it.put(2, stack("saddle")) }
        llama.shift(2)
        assertEquals(llama.filled(), mapOf(29 to "saddle 1"))
    }

    fun `one carpet of a stack goes on the llama`() {
        val menu = quickMove("llama", 3) { it.put(11, stack("white_carpet", 16)) }
        menu.shift(11)
        assertEquals(menu.filled(), mapOf(1 to "white_carpet 1", 2 to "white_carpet 15"))

        val chest = 2..10
        val full = quickMove("llama", 3) { menu -> for (slot in chest) menu.put(slot, stack("dirt", 64)); menu.put(11, stack("white_carpet", 16)) }
        full.shift(11)
        assertEquals(full.filled(chest), mapOf(1 to "white_carpet 1", 38 to "white_carpet 15"))
    }

    private companion object {
        const val ID = 100
    }
}
