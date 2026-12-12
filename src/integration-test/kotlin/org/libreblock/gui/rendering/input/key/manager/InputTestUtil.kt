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

package org.libreblock.gui.rendering.input.key.manager

import de.bixilon.kutil.collections.map.SynchronizedMap
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.reflection.ReflectionUtil.getFieldOrNull
import de.bixilon.kutil.unsafe.UnsafeUtil.setUnsafeAccessible
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.profiles.controls.ControlsProfile
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.input.InputHandler
import org.libreblock.gui.rendering.input.key.manager.binding.BindingsManager
import org.libreblock.gui.rendering.input.key.manager.binding.actions.bindingsPressed
import org.libreblock.gui.rendering.input.key.manager.binding.actions.keysPressed
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.test.ITUtil.allocate
import java.util.*
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

object InputTestUtil {
    private val profile = BindingsManager::class.java.getFieldOrNull("profile")!!
    private val bindings = BindingsManager::class.java.getFieldOrNull("bindings")!!
    private val onKey = InputManager::class.java.getDeclaredMethod("onKey", KeyCodes::class.java, KeyChangeTypes::class.java).apply { setUnsafeAccessible() }
    private val onChar = InputManager::class.java.getDeclaredMethod("onChar", Int::class.java).apply { setUnsafeAccessible() }
    private val times = InputManager::class.java.getFieldOrNull("times")!!


    fun create(): InputManager {
        val manager = InputManager::class.java.allocate()
        val context = RenderContext::class.java.allocate()
        context::window.forceSet(DummyWindow())
        manager::context.forceSet(context)

        val bindings = BindingsManager::class.java.allocate()
        bindings::input.forceSet(manager)
        bindingsPressed[bindings] = mutableSetOf<ResourceLocation>()
        profile[bindings] = ControlsProfile()
        this.bindings[bindings] = SynchronizedMap<Any, Any>()

        val handler = InputHandlerManager(manager)


        manager::bindings.forceSet(bindings)
        manager::handler.forceSet(handler)
        manager::activity.forceSet(InputActivity())
        this.times.forceSet(manager, EnumMap<KeyCodes, ValueTimeMark>(KeyCodes::class.java))
        keysPressed[manager] = KeyCodes.set()

        return manager
    }


    fun InputManager.simulate(code: KeyCodes, change: KeyChangeTypes) {
        onKey.invoke(this, code, change)
    }

    fun InputManager.simulate(char: Int) {
        onChar.invoke(this, char)
    }

    object Handler : InputHandler

    val dummy = Namespaces.libreblock("dummy")
}
