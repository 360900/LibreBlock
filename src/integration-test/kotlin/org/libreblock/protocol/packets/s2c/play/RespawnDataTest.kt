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

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.player.local.HealthCondition
import org.libreblock.data.registries.effects.attributes.AttributeOperations
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.effects.attributes.container.AttributeModifier
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.World
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.read
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

/** The data a respawn keeps, other/gaps-7 Part 3. */
@Test(groups = ["protocol"])
class RespawnDataTest {
    private val overworld = "13 6D 69 6E 65 63 72 61 66 74 3A 6F 76 65 72 77 6F 72 6C 64"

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
        player.forceRotate(EntityRotation(30.0f, 10.0f))
        player.physics.velocity.x = 0.1
        player.attributes.getOrCreate(MinecraftAttributes.MAX_HEALTH).base = maxHealth
        if (modifier) player.attributes.add(MinecraftAttributes.MAX_HEALTH, AttributeModifier(id = minecraft("test"), amount = 4.0, operation = AttributeOperations.ADD))
    }

    private fun PlaySession.respawn(keep: Int) = read(this, "00 $overworld 00 00 00 00 00 3F ${"%02x".format(keep)}", ::RespawnS2CP).handle(this)

    private val PlaySession.maxHealth get() = player.attributes[MinecraftAttributes.MAX_HEALTH]

    private fun PlaySession.assertKept(maxHealth: Double) {
        assertEquals(player.health, 7.0)
        assertTrue(player.isSprinting)
        assertEquals(player.physics.rotation, EntityRotation(30.0f, 10.0f))
        assertEquals(player.physics.velocity.x, 0.1)
        assertEquals(this.maxHealth, maxHealth)
    }

    private fun PlaySession.assertReset(maxHealth: Double) {
        assertEquals(player.health, 20.0)
        assertEquals(player.physics.rotation, EntityRotation(-180.0f, 0.0f))
        assertEquals(player.physics.velocity.x, 0.0)
        assertFalse(player.isSprinting)
        assertEquals(this.maxHealth, maxHealth)
    }

    fun `byte 3 keeps everything`() = session().run { old(); respawn(3); assertKept(24.0) }
    fun `byte 2 keeps entity data without modifiers`() = session().run { old(); respawn(2); assertKept(20.0) }
    fun `byte 1 keeps modifiers only`() = session().run { old(); respawn(1); assertReset(24.0) }
    fun `byte 0 keeps nothing`() = session().run { old(); respawn(0); assertReset(20.0) }
    fun `byte 4 is byte 0`() = session().run { old(); respawn(4); assertReset(20.0) }
    fun `byte 0xFF is byte 3`() = session().run { old(); respawn(0xFF); assertKept(24.0) }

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

    fun `limited crafting, last death location and portal cooldown`() = session().run {
        player.limitedCrafting = true
        read(this, "00 $overworld 00 00 00 01 $overworld 00 00 00 00 00 00 00 00 05 3F 03", ::RespawnS2CP).handle(this)
        assertFalse(player.limitedCrafting)
        assertEquals(player.lastDeathPosition?.dimension?.identifier, minecraft("overworld"))
        assertEquals(player.portalCooldown, 5)
    }
}
