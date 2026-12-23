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
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.ContainerTestUtil
import org.libreblock.data.container.types.ChestMenu
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.properties.PlayerProperties
import org.libreblock.data.entities.entities.player.properties.textures.PlayerTextures
import org.libreblock.data.entities.entities.player.local.Abilities
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.effects.attributes.integrated.IntegratedAttributeModifiers
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.scoreboard.ScoreboardObjective
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.data.world.World
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.read
import org.libreblock.protocol.packets.s2c.play.entity.player.PlayerAbilitiesS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.test.testGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

/** The local ability rewrite of other/gaps-7 Part 5, with the play phase lifetimes of statements 1 and 10. */
@Test(groups = ["protocol"])
class AbilityRewriteTest {
    private val overworld = "13 6D 69 6E 65 63 72 61 66 74 3A 6F 76 65 72 77 6F 72 6C 64"

    private fun session(): PlaySession {
        val session = PlayPacketTestUtil.session()
        session::sessionId.forceSet(UUID.randomUUID())
        session::world.forceSet(World(session))
        session::util.forceSet(SessionUtil(session))
        session.registries.gameEvent.addItem(minecraft("gamemode_change"), 3)
        session.world.loaded = true
        return session
    }

    private fun PlaySession.login(mode: Gamemodes, deathScreen: Boolean = true) = read(this, "00 00 00 01 00 01 $overworld 14 0A 0A 00 ${if (deathScreen) "01" else "00"} 00 00 $overworld ${"%02x".format(mode.ordinal)} 00 00 00 00 3F 01 00", ::InitializeS2CP).handle(this)
    private fun PlaySession.respawn(mode: Gamemodes) = read(this, "00 $overworld ${"%02x".format(mode.ordinal)} 00 00 00 00 3F 00", ::RespawnS2CP).handle(this)
    private fun PlaySession.event(id: Int, value: Float) = GameEventS2CP(PlayInByteBuffer(byteArrayOf(id.toByte()) + java.nio.ByteBuffer.allocate(4).putFloat(value).array(), this)).handle(this)

    private fun PlaySession.local(mode: Gamemodes, flying: Boolean, previous: Gamemodes? = null) {
        player.testGamemode(mode)
        player.previousGamemode = previous
        player.abilities = mode.rewrite(Abilities()).copy(flying = flying)
    }

    fun `rewrite table`() {
        val start = Abilities(flying = true, flyingSpeed = 0.2f, walkingSpeed = 0.3f)
        assertEquals(Gamemodes.SURVIVAL.rewrite(start), Abilities(flyingSpeed = 0.2f, walkingSpeed = 0.3f, mayBuild = true))
        assertEquals(Gamemodes.CREATIVE.rewrite(start), Abilities(invulnerable = true, flying = true, allowFly = true, infiniteMaterials = true, mayBuild = true, flyingSpeed = 0.2f, walkingSpeed = 0.3f))
        assertEquals(Gamemodes.CREATIVE.rewrite(start.copy(flying = false)).flying, false)
        assertEquals(Gamemodes.ADVENTURE.rewrite(start), Abilities(mayBuild = false, flyingSpeed = 0.2f, walkingSpeed = 0.3f))
        assertEquals(Gamemodes.SPECTATOR.rewrite(start), Abilities(invulnerable = true, flying = true, allowFly = true, mayBuild = false, flyingSpeed = 0.2f, walkingSpeed = 0.3f))
        assertEquals(Abilities(), Abilities(false, false, false, false, true, 0.05f, 0.1f))
    }

    fun `creative login does not fly`() = session().run {
        player.abilities = Abilities(flying = true, flyingSpeed = 0.3f)
        login(Gamemodes.CREATIVE)
        assertEquals(player.abilities, Abilities(invulnerable = true, flying = false, allowFly = true, infiniteMaterials = true, mayBuild = true, flyingSpeed = 0.05f, walkingSpeed = 0.1f))
        assertEquals(player.localGamemode, Gamemodes.CREATIVE)
        assertEquals(player.gamemode, Gamemodes.SURVIVAL)
        assertNull(player.previousGamemode)
    }

    fun `login takes the show death screen flag and a fresh portal intensity`() = session().run {
        player.distortion.tickPortal(inside = true)
        login(Gamemodes.SURVIVAL, deathScreen = false)
        assertFalse(player.showDeathScreen)
        assertEquals(player.distortion.portal(1.0f), 0.0f)
        assertFalse(player.distortion.inPortal)
        login(Gamemodes.SURVIVAL)
        assertTrue(player.showDeathScreen)
    }

    fun `adventure and spectator login`() {
        session().run {
            login(Gamemodes.ADVENTURE)
            assertEquals(player.abilities, Abilities(mayBuild = false))
        }
        session().run {
            login(Gamemodes.SPECTATOR)
            assertEquals(player.abilities, Abilities(invulnerable = true, flying = true, allowFly = true, infiniteMaterials = false, mayBuild = false))
        }
    }

    fun `respawn into creative flies only after spectator`() {
        session().run {
            local(Gamemodes.SPECTATOR, true)
            respawn(Gamemodes.CREATIVE)
            assertTrue(player.abilities.flying)
            assertEquals(player.localGamemode, Gamemodes.CREATIVE)
        }
        session().run {
            local(Gamemodes.SURVIVAL, false)
            player.abilities = player.abilities.copy(flyingSpeed = 0.3f)
            respawn(Gamemodes.CREATIVE)
            assertFalse(player.abilities.flying)
            assertEquals(player.abilities.flyingSpeed, 0.05f)
        }
    }

    fun `game mode event from spectator keeps flying`() = session().run {
        local(Gamemodes.SPECTATOR, true)
        event(3, 1.0f)
        assertEquals(player.localGamemode, Gamemodes.CREATIVE)
        assertTrue(player.abilities.flying)
        assertEquals(player.previousGamemode, Gamemodes.SPECTATOR)
    }

    fun `game mode event to survival`() = session().run {
        local(Gamemodes.CREATIVE, true)
        event(3, 0.0f)
        assertEquals(player.abilities, Abilities(mayBuild = true))
        assertEquals(player.previousGamemode, Gamemodes.CREATIVE)
    }

    fun `an unchanged game mode keeps the previous mode`() = session().run {
        local(Gamemodes.CREATIVE, false, Gamemodes.SURVIVAL)
        event(3, 1.0f)
        assertEquals(player.previousGamemode, Gamemodes.SURVIVAL)
    }

    fun `game mode event rounding`() {
        for ((value, mode) in listOf(1.4f to Gamemodes.CREATIVE, 1.5f to Gamemodes.ADVENTURE, -0.6f to Gamemodes.SURVIVAL, Float.NaN to Gamemodes.SURVIVAL, 3.6f to Gamemodes.SURVIVAL)) session().run {
            local(Gamemodes.SPECTATOR, true)
            event(3, value)
            assertEquals(player.localGamemode, mode, "v = $value")
        }
        assertEquals(GameEventS2CP.rounded(-0.6f), -1)
        assertEquals(GameEventS2CP.rounded(Float.NaN), 0)
        assertEquals(GameEventS2CP.rounded(3.6f), 4)
        assertEquals(GameEventS2CP.rounded(1.0e20f), Int.MAX_VALUE)
    }

    fun `abilities packet never changes may build`() = session().run {
        local(Gamemodes.ADVENTURE, false)
        read(this, "06 3D CC CC CD 3E 4C CC CD", ::PlayerAbilitiesS2CP).handle(this)
        assertTrue(player.abilities.allowFly)
        assertTrue(player.abilities.flying)
        assertEquals(player.abilities.flyingSpeed, 0.1f)
        assertEquals(player.abilities.walkingSpeed, 0.2f)
        assertFalse(player.abilities.mayBuild)
        assertEquals(player.localGamemode, Gamemodes.ADVENTURE)
    }

    fun `abilities packet preserves movement speed and its modifiers`() = session().run {
        local(Gamemodes.SURVIVAL, false)
        val movementSpeed = player.attributes.getOrCreate(MinecraftAttributes.MOVEMENT_SPEED)
        movementSpeed.base = 0.125
        player.attributes += IntegratedAttributeModifiers.SPRINT_SPEED_BOOST
        read(this, "00 3D 4C CC CD 3E 4C CC CD", ::PlayerAbilitiesS2CP).handle(this)
        assertEquals(player.abilities.walkingSpeed, 0.2f)
        assertEquals(movementSpeed.base, 0.125)
        assertEquals(player.attributes[MinecraftAttributes.MOVEMENT_SPEED], 0.1625, 1.0E-6)
    }

    fun `login makes a fresh local player`() = session().run {
        login(Gamemodes.SURVIVAL)
        val old = player
        old.isSprinting = true
        old.data[Entity.CUSTOM_NAME_DATA] = ChatComponent.of("old")
        old.attributes.getOrCreate(MinecraftAttributes.MAX_HEALTH).base = 40.0
        login(Gamemodes.SURVIVAL)
        assertFalse(player.isSprinting)
        assertNull(player.customName)
        assertEquals(player.attributes[MinecraftAttributes.MAX_HEALTH], 20.0)
        assertEquals(player.attributes[MinecraftAttributes.MOVEMENT_SPEED], 0.1, 1.0E-6)
        assertEquals(player.abilities, Abilities())
        assertTrue(player in world.entities)
        assertNotSame(player, old)
    }

    fun `login drops the old player from the world and closes its container`() = session().run {
        login(Gamemodes.SURVIVAL)
        val old = player
        val uuid = UUID(7, 7)
        world.entities.add(5, uuid, old)
        var closed = false
        val session = this
        val chest = object : ChestMenu(session, ContainerTestUtil.menuType("generic_9x3"), null, 3, 3) {
            override fun onClose() {
                closed = true
            }
        }
        old.items.containers[3] = chest
        old.items.opened = chest
        val next = old.login()
        assertNotSame(next, old)
        assertTrue(closed)
        assertNull(old.items.opened)
        assertFalse(old in world.entities)
        assertNull(world.entities[5])
        assertNull(world.entities[uuid])
        assertNull(world.entities.getId(old))
        assertNull(world.entities.getUUID(old))
        assertTrue(player === next)
    }

    fun `login keeps the player uuid under the new entity id`() = session().run {
        login(Gamemodes.SURVIVAL)
        val old = player
        val uuid = UUID(7, 7)
        world.entities.add(5, uuid, old)
        login(Gamemodes.SURVIVAL)
        assertNotSame(player, old)
        assertTrue(world.entities[1] === player)
        assertTrue(world.entities[uuid] === player)
        assertNull(world.entities[5])
        assertFalse(old in world.entities)
        assertEquals(world.entities.snapshot().count { it is LocalPlayerEntity }, 1)
    }

    fun `login builds the profile from the account, not a stale player list entry`() = session().run {
        login(Gamemodes.SURVIVAL)
        val stale = PlayerAdditional("Stale${account.username}", ping = 80, displayName = ChatComponent.of("stale"), properties = PlayerProperties())
        tabList.uuid[player.uuid] = stale
        assertTrue(player.additional === stale)
        login(Gamemodes.SURVIVAL)
        assertEquals(player.additional.name, account.username)
        assertEquals(player.additional.ping, 0)
        assertNull(player.additional.displayName)
        assertEquals(player.additional.properties, account.properties)
    }

    fun `login keeps the name and properties the server gave the player`() = session().run {
        val properties = PlayerProperties(PlayerTextures("ServerName"))
        player.additional.name = "ServerName"
        player.additional.displayName = ChatComponent.of("ServerName")
        player.additional.properties = properties
        login(Gamemodes.SURVIVAL)
        assertEquals(player.additional.name, "ServerName")
        assertNull(player.additional.displayName)
        assertEquals(player.additional.properties, properties)
        val team = Team("red")
        scoreboard.teams[team.name] = team
        scoreboard.join(team, "ServerName")
        assertTrue(player.team === team)
        respawn(Gamemodes.SURVIVAL)
        assertTrue(player.team === team)
    }

    fun `a play phase starts with an empty store and player list`() = session().run {
        scoreboard.objectives["kills"] = ScoreboardObjective("kills")
        val other = UUID(5, 5)
        tabList.uuid[other] = PlayerAdditional("Al")
        tabList.name["Al"] = tabList.uuid[other]!!
        tabList.seen["Al"] = other
        login(Gamemodes.SURVIVAL)
        assertTrue(scoreboard.objectives.isEmpty())
        assertTrue(tabList.uuid.isEmpty())
        assertTrue(tabList.name.isEmpty())
        assertEquals(tabList.seen["Al"], other)

        scoreboard.objectives["kills"] = ScoreboardObjective("kills")
        respawn(Gamemodes.SURVIVAL)
        assertTrue("kills" in scoreboard.objectives)
    }

    fun `the local player looks its entry up again after a login`() = session().run {
        val id = player.uuid
        tabList.uuid[id] = PlayerAdditional("me", gamemode = Gamemodes.SURVIVAL)
        assertEquals(player.gamemode, Gamemodes.SURVIVAL)
        login(Gamemodes.SPECTATOR)
        assertEquals(player.gamemode, Gamemodes.SURVIVAL)
        tabList.uuid[id] = PlayerAdditional("me", gamemode = Gamemodes.SPECTATOR)
        assertEquals(player.gamemode, Gamemodes.SPECTATOR)
    }
}
