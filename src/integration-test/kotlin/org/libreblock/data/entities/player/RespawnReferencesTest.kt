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

package org.libreblock.data.entities.player

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.simple.EquippableOverlay
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** A respawn (death, dimension change) replaces the player; nothing may go on with the old one. */
@Test(groups = ["rendering"])
class RespawnReferencesTest {

    fun `events do not hold the replaced players`() {
        val session = createSession(1)
        session::util.forceSet(SessionUtil(session))
        session.player.respawn(false, false)
        val listeners = session.events.toList().size
        repeat(5) { session.player.respawn(false, false) }
        assertEquals(session.events.toList().size, listeners)
    }

    /** The first player on a fresh server of before 1.13 has the id 0, which the translation replaces with a negative one. */
    fun `a dead player keeps a negative id`() {
        val session = createSession(1)
        session::util.forceSet(SessionUtil(session))
        val id = -1662033751
        session.world.entities.remove(session.player)
        session.player.id = id
        session.world.entities.add(id, session.player.uuid, session.player)
        session.world.entities.remove(session.player) // the death animation ended
        session.player.respawn(false, false)
        assertEquals(session.player.id, id)
        assertSame(session.world.entities[id], session.player)
    }

    fun `the equipment overlay follows the new player`() {
        val session = createSession(1)
        session::util.forceSet(SessionUtil(session))
        val player = session.player
        val context = EntityRendererTestUtil.createContext(session)
        session.player = player // the context's own one has no physics
        context.environment = RenderEnvironment(createProfiles(), SessionAssetsManager::class.java.allocate(), null)
        val overlay = EquippableOverlay(context)
        session.player.equipment[EquipmentSlots.HEAD] = ItemStack(session.registries.item[minecraft("carved_pumpkin")]!!)
        overlay.update()
        assertTrue(overlay.render)
        session.player.respawn(false, false)
        overlay.update()
        assertFalse(overlay.render)
    }
}
