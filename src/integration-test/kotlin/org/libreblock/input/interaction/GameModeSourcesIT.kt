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

package org.libreblock.input.interaction

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.interaction.InteractionManager.Keys
import org.libreblock.input.interaction.InteractionSpecUtil.clientTick
import org.libreblock.input.interaction.InteractionSpecUtil.create
import org.libreblock.input.interaction.InteractionSpecUtil.entity
import org.libreblock.input.interaction.InteractionSpecUtil.hold
import org.libreblock.input.interaction.InteractionSpecUtil.packets
import org.libreblock.input.interaction.InteractionSpecUtil.press
import org.libreblock.input.interaction.InteractionSpecUtil.stone
import org.libreblock.input.interaction.use.UseHandler
import org.libreblock.protocol.packets.c2s.play.block.BlockInteractC2SP
import org.libreblock.protocol.packets.c2s.play.entity.SpectatorActionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.interact.EntityInteractPositionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.PlayerActionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.PunchC2SP
import org.libreblock.test.testEntryGamemode
import org.libreblock.test.testInfiniteMaterials
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Which game mode each interaction check reads. */
@Test(groups = ["interaction"])
class GameModeSourcesIT {
    private val range = mapOf("min_reach" to 0.0f, "max_reach" to 3.0f, "min_creative_reach" to 1.0f, "max_creative_reach" to 5.0f, "mob_factor" to 0.5f, "hitbox_margin" to 0.0f)
    private val floor = BlockPosition(0, 63, 0)

    /** A player whose controller mode is [controller] and whose list entry says [entry] (null: no entry). */
    private fun player(controller: Gamemodes, entry: Gamemodes?, pitch: Float = 0.0f): LocalPlayerEntity = create(pitch = pitch, floor = true).apply {
        localGamemode = controller
        abilities = controller.rewrite(abilities)
        if (entry != null) testEntryGamemode(entry)
        session.packets()
    }

    private fun LocalPlayerEntity.block(): BlockTarget {
        session.camera.target.update()
        return session.camera.target.result as BlockTarget
    }

    fun `creative controller with a survival entry`() {
        val player = player(Gamemodes.CREATIVE, Gamemodes.SURVIVAL)
        assertEquals(player.session.camera.target.reach(player, range), Pair(0.0, 3.0))
        repeat(2) {
            player.press(Keys.ATTACK)
            assertTrue(player.clientTick().single() is PunchC2SP)
        }
        assertEquals(player.session.camera.interactions.missTime, 0)
    }

    fun `survival controller with a creative entry`() {
        val player = player(Gamemodes.SURVIVAL, Gamemodes.CREATIVE)
        assertEquals(player.session.camera.target.reach(player, range), Pair(1.0, 5.0))
        player.press(Keys.ATTACK)
        assertTrue(player.clientTick().single() is PunchC2SP)
        assertTrue(player.session.camera.interactions.missTime > 0)
    }

    fun `spectator entry passes on an entity after sending`() {
        for ((controller, entry) in listOf(Gamemodes.SURVIVAL to Gamemodes.SPECTATOR, Gamemodes.SPECTATOR to Gamemodes.SURVIVAL)) {
            val player = player(controller, entry)
            player.session.entity(AABB(0.0, 65.0, 2.5, 1.0, 66.0, 3.0), Vec3d(0.5, 65.0, 2.75))
            player.press(Keys.USE)
            assertEquals(player.clientTick().filterIsInstance<EntityInteractPositionC2SP>().map { it.hand }, listOf(Hands.MAIN, Hands.OFF), "$controller $entry")
            assertFalse(player.swing.ticks > 0)
        }
    }

    fun `swap and drop read the list entry`() {
        val blocked = player(Gamemodes.SURVIVAL, Gamemodes.SPECTATOR)
        blocked.hold("stick")
        blocked.session.camera.interactions.hotbar.swap()
        blocked.session.camera.interactions.hotbar.drop(false)
        assertEquals(blocked.session.packets(), emptyList<Any>())
        assertEquals(blocked.items.inventory[EquipmentSlots.MAIN_HAND]?.count, 1)

        for (entry in listOf(Gamemodes.SURVIVAL, null)) {
            val player = player(Gamemodes.SPECTATOR, entry)
            player.session.camera.interactions.hotbar.swap()
            assertEquals((player.session.packets().single() as PlayerActionC2SP).action, PlayerActionC2SP.Actions.SWAP_ITEMS_IN_HAND)
        }
    }

    fun `attack, block use and item use read the controller`() {
        val spectator = player(Gamemodes.SPECTATOR, Gamemodes.SURVIVAL, pitch = 90.0f)
        val interactions = spectator.session.camera.interactions
        spectator.hold("stick")
        assertTrue(interactions.breaking.restricted(floor))
        assertEquals(interactions.use.useOn(spectator.block(), Hands.MAIN), UseHandler.Results.SUCCESS_NO_SWING)
        assertTrue(spectator.session.packets().last() is BlockInteractC2SP)
        assertEquals(interactions.use.useItem(Hands.MAIN), UseHandler.Results.PASS)
        assertEquals(spectator.session.packets(), emptyList<Any>())
        interactions.attack.start()
        assertTrue(spectator.session.packets().single() is SpectatorActionC2SP)

        val survival = player(Gamemodes.SURVIVAL, Gamemodes.SPECTATOR, pitch = 90.0f)
        assertFalse(survival.session.camera.interactions.breaking.restricted(floor))
        assertEquals(survival.session.camera.interactions.use.useOn(survival.block(), Hands.MAIN), UseHandler.Results.PASS)
    }

    fun `adventure restriction reads the controller and the may build flag`() {
        assertFalse(player(Gamemodes.SURVIVAL, Gamemodes.ADVENTURE).session.camera.interactions.breaking.restricted(floor))
        val adventure = player(Gamemodes.ADVENTURE, Gamemodes.SURVIVAL)
        assertTrue(adventure.session.camera.interactions.breaking.restricted(floor))
        adventure.abilities = adventure.abilities.copy(mayBuild = true)
        assertFalse(adventure.session.camera.interactions.breaking.restricted(floor))
    }

    fun `creative controller without instant build breaks at normal speed and shrinks stacks`() {
        val player = player(Gamemodes.CREATIVE, Gamemodes.CREATIVE, pitch = 90.0f)
        player.testInfiniteMaterials(false)
        val interactions = player.session.camera.interactions
        interactions.breaking.start(floor, Directions.UP)
        assertEquals(player.session.world[floor], stone(player.session))
        assertTrue(interactions.breaking.destroying)
        interactions.breaking.stop()

        player.items.inventory[EquipmentSlots.MAIN_HAND] = ItemStack(InteractionSpecUtil.item(player.session, "snowball"), 2)
        assertTrue(interactions.use.useItem(Hands.MAIN).let { it == UseHandler.Results.SUCCESS || it == UseHandler.Results.SUCCESS_NO_SWING })
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.count, 1)
    }
}
