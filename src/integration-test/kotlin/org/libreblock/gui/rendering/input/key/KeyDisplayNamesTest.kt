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

package org.libreblock.gui.rendering.input.key

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.options.OptionKeys
import org.libreblock.data.chat.ChatTextPositions
import org.libreblock.data.chat.type.DefaultMessageTypes
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.registries.chat.ChatMessageType
import org.libreblock.data.registries.chat.ChatParameter
import org.libreblock.data.registries.chat.TypeProperties
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.KeybindContents
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.input.key.manager.binding.BindingsManager
import org.libreblock.gui.rendering.system.window.Window
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.modding.event.events.chat.ChatMessageEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.play.entity.passenger.EntityPassengerS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.annotations.Test

/** ui/controls 11: keys are shown by their layout name or translated name, never by their internal name. */
@Test(groups = ["input"])
class KeyDisplayNamesTest {
    private val layout: Window = object : Window by DummyWindow() {
        override fun keyName(code: KeyCodes) = if (code == KeyCodes.KEY_C) "c" else null
    }

    private fun session() = CreativeTestUtil.session().apply {
        profiles.controls.bindings[BindingsManager.SNEAK] = KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_LEFT_SHIFT))
        if (registries.messageType[DefaultMessageTypes.GAME] == null) registries.messageType.add(2, ChatMessageType(DefaultMessageTypes.GAME, TypeProperties("%s", listOf(ChatParameter.CONTENT), emptyMap()), null, ChatTextPositions.HOTBAR))
    }

    fun `keys show their translated or layout name`() {
        val language = CreativeTestUtil.language
        assertEquals(KeyDisplayNames.of(KeyCodes.KEY_LEFT_SHIFT, layout, language), "Left Shift")
        assertEquals(KeyDisplayNames.of(KeyCodes.KEY_F3, layout, language), "F3")
        assertEquals(KeyDisplayNames.of(KeyCodes.KEY_C, layout, language), "C")
        assertEquals(KeyDisplayNames.of(KeyCodes.MOUSE_BUTTON_RIGHT, layout, language), "Right Button")
        assertEquals(KeyDisplayNames.of(KeyCodes.MOUSE_BUTTON_5, layout, language), "Button 5")
    }

    fun `bindings show their first key, unbound ones the name of the unbound key`() {
        val session = session()
        assertEquals(KeyDisplayNames.of(session, BindingsManager.SNEAK), "Left Shift")
        assertEquals(KeyDisplayNames.of(session.profiles.controls.bindings[BindingsManager.SNEAK], layout, session.language), "Left Shift")
        assertEquals(KeyDisplayNames.of(KeyBinding(emptyMap<KeyActions, Set<KeyCodes>>()), layout, session.language), "Unbound")
        assertEquals(KeyDisplayNames.of(null, layout, session.language), "Unbound")
    }

    fun `keybind components of debug mappings name the bound key, not the modifier`() {
        val session = session()
        val binding = KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(KeyCodes.KEY_F6))
        session.profiles.controls.bindings[OptionKeys.BINDINGS["key.debug.showChunkBorders"]!!] = binding
        val resolver = KeybindContents.resolver
        try {
            KeybindContents.resolver = { name -> OptionKeys.BINDINGS[name]?.let { KeyDisplayNames.of(session, it) } }
            val component = ChatComponent.of(mapOf("keybind" to "key.debug.showChunkBorders"), session.language)
            assertEquals(component.message, "F6")
            binding.action[KeyActions.PRESS] = linkedSetOf(KeyCodes.KEY_F7)
            assertEquals(component.message, "F7")
            binding.action[KeyActions.PRESS] = linkedSetOf()
            assertEquals(component.message, "Unbound")
        } finally {
            KeybindContents.resolver = resolver
        }
    }

    fun `keybind components name the key a session is going to register`() {
        val session = session()
        val controls = session.profiles.controls
        val context = EntityRendererTestUtil.createContext(session)
        context.environment = RenderEnvironment(session.profiles, session.assets, null)
        context::window.forceSet(layout)
        val jump = OptionKeys.BINDINGS["key.jump"]!!
        val default = KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_SPACE))
        val options = GameOptionsManager.options
        val enabled = GameOptionsManager.enabled
        val saved = options.keys["key.jump"]!!.value
        val owner = options.controlsProfile.value
        fun name() = KeyDisplayNames.keybind(context, "key.jump")

        /** The names before and after a session registered the key: saved as [line], and as [binding] in the profile */
        fun names(line: String, binding: KeyCodes?): List<String?> {
            GameOptionsManager.enabled = false // nothing is written
            controls.bindings.remove(jump)
            binding?.let { controls.bindings[jump] = KeyBinding(KeyActions.CHANGE to setOf(it)) }
            options.setBinding("key.jump", line)
            GameOptionsManager.enabled = true
            val before = name()
            context.input.bindings.register(jump, default) {}
            val after = name()
            context.input.bindings.unregister(jump)
            return listOf(before, after)
        }
        try {
            options.controlsProfile.value = ""
            assertEquals(names("key.keyboard.space", null), listOf("Space", "Space"))
            assertEquals(names("key.keyboard.c", null), listOf("C", "C"))
            assertEquals(names("key.keyboard.space", KeyCodes.KEY_LEFT_SHIFT), listOf("Left Shift", "Left Shift"))
            assertEquals(names("key.keyboard.c", KeyCodes.KEY_LEFT_SHIFT), listOf("C", "C"))
            // saved keys that the client can not tell apart leave the binding without one
            assertEquals(names("key.keyboard.mute", null), listOf("Unbound", "Unbound"))
            assertEquals(names("key.keyboard.mute", KeyCodes.KEY_LEFT_SHIFT), listOf("Unbound", "Unbound"))
            assertEquals(names("key.mouse.12", null), listOf("Unbound", "Unbound"))
            // the lines belong to another profile
            options.controlsProfile.value = "another"
            assertEquals(names("key.keyboard.c", null), listOf("Space", "Space"))
            assertNull(KeyDisplayNames.keybind(context, "key.nothing"))
        } finally {
            GameOptionsManager.enabled = false
            options.controlsProfile.value = owner
            options.setBinding("key.jump", saved)
            GameOptionsManager.enabled = enabled
        }
    }

    fun `mount overlay names the sneak key`() {
        val session = session()
        val player = session.player
        session.world.entities.add(1, player.uuid, player)
        session.world.entities.add(7, null, Pig(session, session.registries.entityType[Pig]!!, EntityData(session), Vec3d(0.5, 1.0, 0.5), EntityRotation.EMPTY).apply { init() })
        val shown = mutableListOf<ChatComponent>()
        session.events.listen<ChatMessageEvent> { shown += it.message.text }

        session.passengers(7, 1)

        assertEquals(shown.single().message, "Use Left Shift to get off")
    }

    fun `the mount hint keeps the key it was made with`() {
        val session = session()
        session.world.entities.add(1, session.player.uuid, session.player)
        session.pig(7)
        val shown = mutableListOf<ChatComponent>()
        session.events.listen<ChatMessageEvent> { shown += it.message.text }

        session.passengers(7, 1)
        session.profiles.controls.bindings[BindingsManager.SNEAK] = KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_C))
        assertEquals(shown.single().message, "Use Left Shift to get off")
    }

    fun `joining while riding mounts with the passengers packet behind the vehicle's spawn`() {
        val session = session()
        val player = session.player
        val entities = session.world.entities
        entities.add(1, player.uuid, player)
        val shown = mutableListOf<ChatComponent>()
        session.events.listen<ChatMessageEvent> { shown += it.message.text }

        session.passengers(7, 1)
        assertNull(player.attachment.vehicle)
        assertEquals(shown.size, 0)

        entities.bundle { session.pig(7) }
        assertNull(player.attachment.vehicle)
        assertEquals(shown.size, 0)
        entities.remove(7)

        entities.bundle {
            session.pig(7)
            session.passengers(7, 1)
        }
        assertSame(player.attachment.vehicle, entities[7])
        assertEquals(shown.single().message, "Use Left Shift to get off")
    }

    private fun PlaySession.pig(id: Int) = world.entities.add(id, null, Pig(this, registries.entityType[Pig]!!, EntityData(this), Vec3d(0.5, 1.0, 0.5), EntityRotation.EMPTY).apply { init() })

    private fun PlaySession.passengers(vehicle: Int, vararg passengers: Int) = EntityPassengerS2CP(PlayInByteBuffer(PlayOutByteBuffer(this).apply {
        writeVarInt(vehicle)
        writeVarInt(passengers.size)
        passengers.forEach { writeVarInt(it) }
    }.toArray(), this)).handle(this)
}
