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

package org.libreblock.gui.rendering.input.key.manager

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.reflection.ReflectionUtil.getFieldOrNull
import de.bixilon.kutil.reflection.ReflectionUtil.field
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.events.input.CharInputEvent
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.input.InputHandler
import org.libreblock.gui.rendering.reload.ResourceReloadManager
import org.libreblock.gui.rendering.renderer.renderer.RendererManager
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.modding.event.master.EventMaster
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import java.util.concurrent.CompletableFuture

@Test(groups = ["gui"])
class InputPasteTest {

    fun `keys and characters behind a paste reach the screen after its text, with the modifiers held at their time`() {
        val context = GuiRenderTestUtil.create().context
        context::events.forceSet(EventMaster())
        context::window.forceSet(DummyWindow(context))
        context::renderer.forceSet(RendererManager::class.java.allocate().also { RendererManager::class.java.getFieldOrNull("renderers")!!.field[it] = linkedMapOf<Any, Any>() })
        context::reloadManager.forceSet(ResourceReloadManager())
        context.environment = RenderEnvironment(createProfiles(), SessionAssetsManager::class.java.allocate(), null)
        val input = InputManager(context).apply { init() }
        val seen = ArrayList<String>()
        input.handler.handler = object : InputHandler {
            override fun onMouseMove(position: Vec2f) = false
            override fun onKey(code: KeyCodes, change: KeyChangeTypes): Boolean {
                if (change == KeyChangeTypes.PRESS) seen += "$code ${input.isKeyDown(ModifierKeys.CONTROL)}"
                return true
            }

            override fun onCharPress(char: Int) = seen.add(Character.toString(char))
        }
        fun key(code: KeyCodes, change: KeyChangeTypes) = context.events.fire(KeyInputEvent(context, code, change))
        val request = CompletableFuture<String?>()
        input.pendingPaste.start(request) { seen += it }

        key(KeyCodes.KEY_LEFT_CONTROL, KeyChangeTypes.PRESS)
        key(KeyCodes.KEY_A, KeyChangeTypes.PRESS)
        key(KeyCodes.KEY_A, KeyChangeTypes.RELEASE)
        key(KeyCodes.KEY_LEFT_CONTROL, KeyChangeTypes.RELEASE)
        context.events.fire(CharInputEvent(context, 'b'.code))
        key(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
        input.pendingPaste.update()
        assertEquals(seen, emptyList<String>())

        request.complete("PASTE")
        input.pendingPaste.update()
        assertEquals(seen, listOf("PASTE", "KEY_LEFT_CONTROL false", "KEY_A true", "b", "KEY_ENTER false"))
    }
}
