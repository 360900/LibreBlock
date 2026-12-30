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
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderUtil.runAsync
import org.libreblock.gui.rendering.gui.GUIElementDrawer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.GUIMeshElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.Screen
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.DebugOptionsScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.EnvironmentAttributeOptionsScreen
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
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GuiAnimation
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.renderer.drawable.AsyncDrawable
import org.libreblock.gui.rendering.renderer.drawable.Drawable
import org.libreblock.protocol.network.session.play.tick.FrameTicks
import org.libreblock.util.Cleanup
import org.libreblock.util.Initializable
import java.util.concurrent.atomic.AtomicInteger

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
    private var saving: Collection<HUDElement> = emptyList()
    private var debug: Collection<HUDElement> = emptyList()
    private var deferredCaptions: HUDElement? = null
    private var preview: Collection<HUDElement> = emptyList()
    private var previewText: Collection<HUDElement> = emptyList()
    private var previewCharts: Collection<HUDElement> = emptyList()
    private var toasts: Collection<HUDElement> = emptyList()
    private var shown: List<HUDElement> = emptyList()
    private val pendingToggles = AtomicInteger(0)
    private var backgroundCaptions = false

    /** The elements [build] made, not part of the HUD yet */
    internal val built: LockMap<HUDBuilder<*>, HUDElement> = lockMapOf()

    fun register(hudBuilder: HUDBuilder<*>) {
        val hudElement = built.remove(hudBuilder) ?: hudBuilder.build(guiRenderer)
        hudElements[hudBuilder.identifier] = hudElement

        val toggleKeyBinding = hudBuilder.ENABLE_KEY_BINDING ?: return
        val toggleKeyBindingName = hudBuilder.ENABLE_KEY_BINDING_NAME ?: return

        context.input.bindings.register(toggleKeyBindingName, toggleKeyBinding, pressed = hudBuilder.DEFAULT_ENABLED) { hudElement.enabled = it }
    }

    /** Makes the default elements on any thread, ahead of [postInit]: until then they are not drawn, but some already follow their options, which ends with [unload] */
    fun build() {
        val latch = SimpleLatch(DEFAULT_ELEMENTS.size)
        for (builder in DEFAULT_ELEMENTS) {
            context.runAsync(latch) { built[builder] = builder.build(guiRenderer) }
        }
        await(latch)
    }

    /** Waits for [latch] even if the thread is interrupted: the workers go on, and the session they read is taken away next */
    internal fun await(latch: AbstractLatch) {
        try {
            latch.await()
            if (Thread.interrupted()) throw InterruptedException() // a latch that is done already does not look
        } catch (error: InterruptedException) {
            while (runCatching { latch.await() }.isFailure) Unit
            throw error
        }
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
        ) { _ -> pendingToggles.incrementAndGet() }
    }

    override fun postInit() {
        buildDefaults()

        for (element in this.hudElements.toSynchronizedMap().values) {
            element.postInit()
        }
    }

    override fun drawAsync() = drawAsync(false)

    fun drawAsync(levelLoading: Boolean) {
        val order = DEFAULT_ELEMENTS.map { it.identifier }
        hudElements.lock.acquire()
        val topEntry = guiRenderer.gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>
        val top = topEntry?.layout
        val sorted = hudElements.entries.filter { it.key != ToastsElement.identifier }.sortedBy { order.indexOf(it.key).let { index -> if (index < 0) order.size else index } }
        val elements = sorted.associate { it.key to it.value }
        hudElements.lock.release()

        val tick = sorted.filter { ticks(it.key, context.paused) }
        tickElements(tick.map { it.value }) {
            guiRenderer.hudHidden = toggled(pendingToggles.getAndSet(0), top != null, context.overlayActive, guiRenderer.hudHidden)
        }

        val hidden = guiRenderer.hudHidden
        val inGame = (top as? Screen)?.isInGameInterface == true
        val debugOptions = top is DebugOptionsScreen
        val previewScreen = debugOptions || top is EnvironmentAttributeOptionsScreen
        val stages = stages(sorted.map { it.key }, hidden, top != null, debugOptions, levelLoading, inGame, context.gameLoaded)
        hudElements.lock.acquire()
        this.values = stages[0].mapNotNull { elements[it] }
        this.saving = stages[1].mapNotNull { elements[it] }
        val last = stages[2]
        this.debug = last.filter { it in DEBUG }.mapNotNull { elements[it] }
        this.deferredCaptions = elements[CAPTIONS]?.takeIf { CAPTIONS in last }
        this.backgroundCaptions = stages[3].isNotEmpty()
        val (text, charts) = previewStages(sorted.map { it.key }, previewScreen)
        this.preview = (text + charts).mapNotNull { elements[it] }
        this.previewText = text.mapNotNull { elements[it] }
        this.previewCharts = charts.mapNotNull { elements[it] }
        elements[DebugChartsElement.identifier]?.let { element -> element.unsafeCast<LayoutedGUIElement<DebugChartsElement>>().layout.updateProfiler(element in debug || element in preview) }
        hudElements.lock.release()
        // A screen can draw the same debug mesh behind the blur and again in the HUD pass.
        show(values + saving + debug + listOfNotNull(deferredCaptions) + preview.filterNot { it in debug })
        prepareElements(shown)
    }

    /** An element that is on but not in a stage any more, such as after F1, keeps no drawing: it would hold the skins in it for good. */
    private fun show(elements: List<HUDElement>) {
        for (element in shown) if (element !in elements && element is GUIMeshElement<*>) element.forget()
        shown = elements
    }

    /** Draws deferred sound captions in an in-game screen's background stage. */
    fun drawBackgroundCaptions(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        if (!backgroundCaptions) return
        val captions = (hudElements[SoundCaptionsElement.identifier] as? LayoutedGUIElement<*>)?.layout as? SoundCaptionsElement ?: return
        captions.forceRender(offset, consumer, options)
        if (captions.shown) GuiAnimation.mark()
    }

    /** Whether the background stage of the open screen holds captions, which fade in every frame. */
    internal val backgroundCaptionsShown get() = backgroundCaptions && (hudElements[SoundCaptionsElement.identifier] as? LayoutedGUIElement<*>)?.layout.let { it is SoundCaptionsElement && it.shown }

    override fun draw() {
        drawElements(values)
    }

    fun drawSaving() {
        drawElements(saving)
    }

    fun drawDebug() {
        drawElements(debug)
    }

    fun drawDeferredCaptions() {
        deferredCaptions?.let { drawElements(listOf(it)) }
    }

    /** Draws the debug text columns of the preview; the Debug Options screen calls it behind its menu blur. */
    fun drawDebugPreview() {
        drawElements(previewText)
    }

    /** Draws the debug charts of the preview after the menu blur, so they stay unblurred. */
    fun drawDebugCharts() {
        drawElements(previewCharts)
    }

    /** The toast stage: it follows the HUD block and the open screen and runs every frame, also when the loading-level screen skips the HUD block or the HUD is hidden. */
    fun drawToastsAsync() {
        toasts = listOfNotNull(hudElements[ToastsElement.identifier])
        prepareElements(toasts)
    }

    fun drawToasts() {
        drawElements(toasts)
    }

    fun unload() {
        shown = emptyList()
        val cleanup = Cleanup()
        val iterator = hudElements.entries.iterator()
        while (iterator.hasNext()) {
            val (_, element) = iterator.next()
            iterator.remove()
            cleanup.step { element.unload() }
        }
        for (element in built.toSynchronizedMap().values) cleanup.step { element.unload() }
        built.clear()
        cleanup.finish()
    }

    operator fun <T : HUDElement> get(hudBuilder: HUDBuilder<T>): T? {
        return hudElements[hudBuilder.identifier]?.unsafeCast()
    }


    companion object {
        private val DEBUG = setOf(DebugHUDElement.identifier, DebugChartsElement.identifier)
        private val CAPTIONS = SoundCaptionsElement.identifier
        private val PAUSED_TICK = setOf(SavingIndicatorElement.identifier, DebugHUDElement.identifier, ChatElement.identifier)

        /** Chart pings and debug subscriptions go out on connection ticks, which pausing stops. */
        fun ticks(id: ResourceLocation, paused: Boolean) = !paused || id in PAUSED_TICK

        /**
         * Splits the HUD into three stages: the HUD block before the screen, the saving indicator after the screen, and the debug stage after the toasts.
         * Without a screen, captions wait for the debug stage; with a screen they draw in the HUD block.
         * The Debug Options screen draws its own preview.
         */
        fun stages(ids: List<ResourceLocation>, hidden: Boolean, screen: Boolean, debugOptions: Boolean, levelLoading: Boolean, inGame: Boolean = false, gameLoaded: Boolean = true): List<List<ResourceLocation>> {
            val block = if (levelLoading) emptyList() else ids.filter {
                when (it) {
                    SavingIndicatorElement.identifier -> false
                    in DEBUG -> false
                    CAPTIONS -> screen && !inGame && !hidden
                    SleepOverlayElement.identifier -> true
                    else -> !hidden
                }
            }
            val overlay = gameLoaded && !debugOptions && (!hidden || screen)
            val debug = ids.filter { (it in DEBUG && overlay) || (it == CAPTIONS && !screen && !hidden) }
            val background = if (screen && inGame) ids.filter { it == CAPTIONS } else emptyList()
            return listOf(block, ids.filter { it == SavingIndicatorElement.identifier }, debug.sortedBy { it == CAPTIONS }, background)
        }

        /** Pending hide-HUD presses are applied on a client tick only with no screen and no overlay open, each press flipping the flag. */
        fun toggled(presses: Int, screen: Boolean, overlay: Boolean, current: Boolean) = if (presses % 2 == 0 || screen || overlay) current else !current

        /** The debug overlay the Debug Options and Environment Attribute Options screens preview behind their menu blur. */
        fun preview(ids: List<ResourceLocation>, debugOptions: Boolean): List<ResourceLocation> = if (debugOptions) ids.filter { it in DEBUG } else emptyList()

        /** The two preview strata: the text columns blurred with the menu background, then the charts left unblurred. */
        fun previewStages(ids: List<ResourceLocation>, debugOptions: Boolean): Pair<List<ResourceLocation>, List<ResourceLocation>> {
            val preview = preview(ids, debugOptions)
            return preview.filter { it == DebugHUDElement.identifier } to preview.filter { it == DebugChartsElement.identifier }
        }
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
