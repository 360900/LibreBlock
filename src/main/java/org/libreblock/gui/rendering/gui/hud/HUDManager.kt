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

package org.libreblock.gui.rendering.gui.hud

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.collections.CollectionUtil.lockMapOf
import de.bixilon.kutil.collections.CollectionUtil.toSynchronizedMap
import de.bixilon.kutil.collections.map.LockMap
import de.bixilon.kutil.latch.SimpleLatch
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderUtil.runAsync
import org.libreblock.gui.rendering.gui.GUIElementDrawer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.DebugOptionsScreen
import org.libreblock.gui.rendering.gui.hud.elements.HUDBuilder
import org.libreblock.gui.rendering.gui.hud.elements.bossbar.BossbarLayout
import org.libreblock.gui.rendering.gui.hud.elements.captions.SoundCaptionsElement
import org.libreblock.gui.rendering.gui.hud.elements.chat.ChatElement
import org.libreblock.gui.rendering.gui.hud.elements.effects.EffectsElement
import org.libreblock.gui.rendering.gui.hud.elements.hotbar.HotbarElement
import org.libreblock.gui.rendering.gui.hud.elements.hotbar.NowPlayingElement
import org.libreblock.gui.rendering.gui.hud.elements.other.CrosshairHUDElement
import org.libreblock.gui.rendering.gui.hud.elements.other.SavingIndicatorElement
import org.libreblock.gui.rendering.gui.hud.elements.other.SleepOverlayElement
import org.libreblock.gui.rendering.gui.hud.elements.other.ToastsElement
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugChartsElement
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugHUDElement
import org.libreblock.gui.rendering.gui.hud.elements.scoreboard.ScoreboardSideElement
import org.libreblock.gui.rendering.gui.hud.elements.tab.TabListElement
import org.libreblock.gui.rendering.gui.hud.elements.title.TitleElement
import org.libreblock.gui.rendering.gui.hud.elements.wawla.WawlaHUDElement
import org.libreblock.gui.rendering.renderer.drawable.AsyncDrawable
import org.libreblock.gui.rendering.renderer.drawable.Drawable
import org.libreblock.protocol.network.session.play.tick.FrameTicks
import org.libreblock.util.Initializable

class HUDManager(
    override val guiRenderer: GUIRenderer,
) : GUIElementDrawer, Initializable, AsyncDrawable, Drawable {
    val context = guiRenderer.context
    private val hudElements: LockMap<ResourceLocation, HUDElement> = lockMapOf()

    override val ticks = FrameTicks()

    var enabled: Boolean
        get() = !guiRenderer.hudHidden
        set(value) {
            guiRenderer.hudHidden = !value
        }

    private var values: Collection<HUDElement> = emptyList()
    private var toasts: Collection<HUDElement> = emptyList()
    private var overlay: Collection<HUDElement> = emptyList()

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
            context.runAsync(latch) { register(builder) }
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
            libreblock("enable_hud"), KeyBinding(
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
        val order = DEFAULT_ELEMENTS.map { it.identifier }
        val screen = guiRenderer.gui.elementOrder.isNotEmpty()
        val sorted = hudElements.entries.filter { it.key != ToastsElement.identifier }.sortedBy { order.indexOf(it.key).let { index -> if (index < 0) order.size else index } }
        val shown = sorted.filter { enabled || it.key in UNHIDDEN || (screen && it.key in HIDDEN_WITH_SCREEN) }
        val behindScreen = (guiRenderer.gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout is DebugOptionsScreen
        val (hud, overlay) = shown.partition { inHudBlock(it.key, behindScreen) }
        this.values = hud.map { it.value }
        this.overlay = overlay.map { it.value }
        hudElements.lock.release()
        val tick = if (context.paused) sorted.filter { it.key in PAUSED_TICK } else sorted
        tickElements(tick.map { it.value })
        prepareElements(values)
    }

    override fun draw() {
        drawElements(values)
    }

    /** The toast stage: it follows the HUD block and the open screen and runs every frame, also when the loading-level screen skips the HUD block or the HUD is hidden; the debug overlay follows the toasts. */
    fun drawToastsAsync() {
        toasts = listOfNotNull(hudElements[ToastsElement.identifier]) + overlay
        overlay = emptyList()
        prepareElements(toasts)
    }

    fun drawToasts() {
        drawElements(toasts)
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
        private val UNHIDDEN = setOf(SleepOverlayElement.identifier, SavingIndicatorElement.identifier)
        private val HIDDEN_WITH_SCREEN = setOf(SoundCaptionsElement.identifier, DebugHUDElement.identifier, DebugChartsElement.identifier)
        private val DEBUG_OVERLAY = setOf(DebugHUDElement.identifier, DebugChartsElement.identifier)

        /** The debug overlay follows the toasts, unless the Debug Options screen draws it behind its blur. */
        fun inHudBlock(key: ResourceLocation, debugOptions: Boolean) = debugOptions || key !in DEBUG_OVERLAY
        private val PAUSED_TICK = setOf(SavingIndicatorElement.identifier, DebugHUDElement.identifier, DebugChartsElement.identifier, ChatElement.identifier)
        val ATLASES = listOf(
            minecraft("hud/hud"),
            minecraft("hud/bossbar"),
            minecraft("hud/hotbar/air"),
            minecraft("hud/hotbar/hotbar"),
            minecraft("hud/hotbar/hearts"),
            minecraft("hud/hotbar/protection"),
            libreblock("hud/hotbar/hunger"),
            minecraft("hud/hotbar/experience"),
            minecraft("hud/tab"),
        )

        val DEFAULT_ELEMENTS = listOf(
            CrosshairHUDElement,
            HotbarElement,
            EffectsElement,
            BossbarLayout,
            SleepOverlayElement,
            WawlaHUDElement,
            ScoreboardSideElement,
            NowPlayingElement,
            TitleElement,
            ChatElement,
            TabListElement,
            SoundCaptionsElement,
            SavingIndicatorElement,
            DebugHUDElement,
            DebugChartsElement,
            ToastsElement,
        )
    }
}
