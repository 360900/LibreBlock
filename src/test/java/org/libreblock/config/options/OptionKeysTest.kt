/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.config.options

import org.libreblock.config.StaticConfiguration
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.junit.jupiter.api.Test
import kotlin.test.*

class OptionKeysTest {

    @Test
    fun `every mapped line exists in the options file`() {
        val ids = GameOptions.KEYS.map { it.first }.toSet()
        for (id in OptionKeys.BINDINGS.keys) assertTrue(id in ids, id)
        for ((id, _) in GameOptions.KEYS) assertTrue(id in OptionKeys.BINDINGS, id)
        assertEquals("key.forward", OptionKeys.id(libreblock("move_forward")))
        assertEquals("key.hotbar.9", OptionKeys.id(libreblock("hotbar_slot_9")))
        assertEquals("key.debug.modifier", OptionKeys.id(libreblock("debug_modifier")))
        if (StaticConfiguration.DEBUG_MODE) assertEquals("key.debug.environmentAttributeOptions", OptionKeys.id(libreblock("debug_environment_attributes"))) else assertNull(OptionKeys.id(libreblock("debug_environment_attributes")))
    }

    @Test
    fun `saved names of bindings`() {
        assertEquals("key.mouse.left", OptionKeys.name(KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.MOUSE_BUTTON_LEFT))))
        assertEquals("key.keyboard.left.shift", OptionKeys.name(KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_LEFT_SHIFT))))
        assertEquals("key.keyboard.b", OptionKeys.name(KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(KeyCodes.KEY_B))))
        assertEquals("key.keyboard.unknown", OptionKeys.name(KeyBinding()))
    }

    @Test
    fun `a saved line rebinds the trigger key and keeps the modifier`() {
        val forward = KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_W))
        assertTrue(OptionKeys.rebind(forward, "key.keyboard.q"))
        assertEquals<Set<KeyCodes>?>(setOf(KeyCodes.KEY_Q), forward.action[KeyActions.CHANGE])
        assertFalse(OptionKeys.rebind(forward, "key.keyboard.q"))

        val hitboxes = KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(KeyCodes.KEY_B))
        OptionKeys.rebind(hitboxes, "key.mouse.4")
        assertEquals<Set<KeyCodes>?>(setOf(KeyCodes.KEY_F3), hitboxes.action[KeyActions.MODIFIER])
        assertEquals("key.mouse.4", OptionKeys.name(hitboxes))

        val smooth = KeyBinding()
        OptionKeys.rebind(smooth, "key.keyboard.f8")
        assertEquals<Set<KeyCodes>?>(setOf(KeyCodes.KEY_F8), smooth.action[KeyActions.PRESS])
        OptionKeys.rebind(smooth, KeyNames.UNKNOWN)
        assertEquals("key.keyboard.unknown", OptionKeys.name(smooth))
    }

    @Test
    fun `binding lines are read and written in the saved form`() {
        val options = GameOptions()
        assertTrue(options.load(listOf("key_key.forward:key.keyboard.q", "key_key.use:key.mouse.9", "key_key.jump:key.keyboard.abc", "key_key.drop:key.keyboard.300")))
        assertEquals("key.keyboard.q", options.keys["key.forward"]!!.value)
        assertEquals("key.mouse.9", options.keys["key.use"]!!.value)
        assertEquals("key.keyboard.unknown", options.keys["key.jump"]!!.value)
        assertEquals("key.keyboard.300", options.keys["key.drop"]!!.value)
        assertTrue("key_key.forward:key.keyboard.q" in options.lines())
        assertTrue("key_key.attack:key.mouse.left" in options.lines())
    }
}
