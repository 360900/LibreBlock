/*
 * OpenBlock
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

package org.openblock.gui.rendering.gui.hud

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.collections.CollectionUtil.lockMapOf
import de.bixilon.kutil.collections.CollectionUtil.toSynchronizedMap
import de.bixilon.kutil.collections.map.LockMap
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.time.TimeUtil
import org.openblock.config.key.KeyActions
import org.openblock.config.key.KeyBinding
import org.openblock.config.key.KeyCodes
import org.openblock.data.registries.identified.Namespaces.openblock
import org.openblock.data.registries.identified.ResourceLocation
import org.openblock.gui.rendering.RenderUtil.runAsync
import org.openblock.gui.rendering.gui.GUIElementDrawer
import org.openblock.gui.rendering.gui.GUIRenderer
import org.openblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.openblock.gui.rendering.gui.hud.elements.HUDBuilder
import org.openblock.gui.rendering.gui.hud.elements.bossbar.BossbarLayout
import org.openblock.gui.rendering.gui.hud.elements.chat.ChatElement
import org.openblock.gui.rendering.gui.hud.elements.hotbar.HotbarElement
import org.openblock.gui.rendering.gui.hud.elements.other.CrosshairHUDElement
import org.openblock.gui.rendering.gui.hud.elements.other.PerformanceHUDElement
import org.openblock.gui.rendering.gui.hud.elements.other.debug.DebugHUDElement
import org.openblock.gui.rendering.gui.hud.elements.scoreboard.ScoreboardSideElement
import org.openblock.gui.rendering.gui.hud.elements.tab.TabListElement
import org.openblock.gui.rendering.gui.hud.elements.title.TitleElement
import org.openblock.gui.rendering.gui.hud.elements.wawla.WawlaHUDElement
import org.openblock.gui.rendering.renderer.drawable.AsyncDrawable
import org.openblock.gui.rendering.renderer.drawable.Drawable
import org.openblock.util.Initializable

class HUDManager(
    override val guiRenderer: GUIRenderer,
) : GUIElementDrawer, Initializable, AsyncDrawable, Drawable {
    val context = guiRenderer.context
    private val hudElements: LockMap<ResourceLocation, HUDElement> = lockMapOf()

    override var lastTickTime = TimeUtil.NULL

    var enabled: Boolean = true

    private var values: Collection<HUDElement> = emptyList()

    fun register(hudBuilder: HUDBuilder<*>) {
        val hudElement = hudBuilder.build(guiRenderer)
        hudElements[hudBuilder.identifier] = hudElement

        val toggleKeyBinding = hudBuilder.ENABLE_KEY_BINDING ?: return
        val toggleKeyBindingName = hudBuilder.ENABLE_KEY_BINDING_NAME ?: return

        context.input.bindings.register(toggleKeyBindingName, toggleKeyBinding, pressed = hudBuilder.DEFAULT_ENABLED) { hudElement.enabled = it }
    }

    private fun registerDefaults() {
        for (builder in DEFAULT_ELEMENTS) {
            builder.register(guiRenderer)
        }
    }

    private fun buildDefaults() {
        val latch = SimpleLatch(DEFAULT_ELEMENTS.size)

        for (builder in DEFAULT_ELEMENTS) {
            context.runAsync { register(builder); latch.dec() }
        }
        latch.await()
    }

    fun onScreenChange() {
        hudElements.lock.acquire()
        for (element in hudElements.values) {
            if (element is LayoutedGUIElement<*>) {
                element.element.forceApply()
            }
            element.apply()
        }
        hudElements.lock.release()
    }

    override fun init() {
        registerDefaults()

        for (element in this.hudElements.toSynchronizedMap().values) {
            element.init()
        }

        context.input.bindings.register(
            openblock("enable_hud"), KeyBinding(
                KeyActions.STICKY to setOf(KeyCodes.KEY_F1),
            ), pressed = enabled
        ) { enabled = it }
    }

    override fun postInit() {
        buildDefaults()

        for (element in this.hudElements.toSynchronizedMap().values) {
            element.postInit()
        }
    }

    override fun drawAsync() {
        hudElements.lock.acquire()
        this.values = hudElements.values
        hudElements.lock.release()
        tickElements(values)
        prepareElements(values)
    }

    override fun draw() {
        drawElements(values)
    }

    fun unload() {
        val iterator = hudElements.entries.iterator()
        while (iterator.hasNext()) {
            val (_, element) = iterator.next()
            iterator.remove()
            element.unload()
        }
    }

    operator fun <T : HUDElement> get(hudBuilder: HUDBuilder<T>): T? {
        return hudElements[hudBuilder.identifier]?.unsafeCast()
    }


    companion object {
        val DEFAULT_ELEMENTS = listOf(
            DebugHUDElement,
            CrosshairHUDElement,
            BossbarLayout,
            ChatElement,

            TabListElement,
            HotbarElement,
            PerformanceHUDElement,
            TitleElement,
            ScoreboardSideElement,
            WawlaHUDElement,
        )
    }
}
