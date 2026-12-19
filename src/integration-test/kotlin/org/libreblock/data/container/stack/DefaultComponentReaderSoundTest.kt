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

package org.libreblock.data.container.stack

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.testng.Assert.assertEquals
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Sound event holders read against an older version's `minecraft:sound_event`. */
@Test(groups = ["sound"])
class DefaultComponentReaderSoundTest {

    fun `a known name is a reference into the session registry`() {
        val session = createSession()
        val id = session.registries.soundEvent.getId(minecraft("ui.button.click"))
        assertTrue(id >= 0)
        assertEquals(DefaultComponentReader(session.registries).sound("minecraft:ui.button.click"), Codecs.IdOr<Any?>(id, null))
    }

    fun `a built-in name the older registry lacks is the inline event it equals`() {
        val session = createSession()
        assertEquals(session.registries.soundEvent.getId(minecraft("item.saddle.unequip")), -1)
        assertEquals(DefaultComponentReader(session.registries).sound("item.saddle.unequip"), Codecs.IdOr<Any?>(-1, mapOf("sound_name" to "minecraft:item.saddle.unequip", "fixed_range" to null)))
    }

    fun `an unknown name fails`() {
        val session = createSession()
        assertThrows(IllegalArgumentException::class.java) { DefaultComponentReader(session.registries).sound("minecraft:nonexistent") }
    }
}
