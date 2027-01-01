/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.credits

import org.libreblock.assets.IntegratedAssets
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerGUIManager
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.assets.AssetsManager
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.misc.event.world.handler.win.WinGameEvent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.NarratableScreen
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.EscapeHandler
import org.libreblock.gui.rendering.gui.gui.screen.Screen
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.renderer.drawable.AsyncDrawable
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.title.TitleBackgroundRenderer
import org.libreblock.gui.rendering.title.TitleSpec
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.protocol.packets.c2s.play.entity.player.ClientActionC2SP
import org.libreblock.util.json.Jackson
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** The scrolling End poem and credits (spec ui/title-loading, statements 26 to 29), listing LibreBlock's own credits below its logo. */
class CreditsRollScreen(
    guiRenderer: GUIRenderer,
    val poem: Boolean,
) : Screen(guiRenderer), AsyncDrawable, TitleBackgroundRenderer.BackgroundScreen, EscapeHandler, NarratableScreen {
    private val base = if (poem) 0.5f else 0.75f
    var lines: List<CreditsContent.Line> = emptyList()
        private set
    private var loaded = false

    /** The narrated lines as one title. */
    override var narrationTitle = ""
        private set

    override fun narratables() = emptyList<NarratableEntry>()

    var scroll = 0.0f
        private set
    private var direction = 1
    private var speedup = false
    private val controls: MutableSet<KeyCodes> = HashSet()
    private var previous = -1L
    private var finished = false

    private val wordmark = TitleScreen.Wordmark(guiRenderer)

    override val menuBlur get() = false
    override val endPortal get() = poem
    override val vignette get() = true
    override val tileScroll get() = if (poem) null else scroll * 0.5f
    override val backgroundBlur get() = !poem

    init {
        background.tint = RGBAColor(0, 0, 0, 0)
        music(true)
    }

    override fun onOpen() {
        super.onOpen()
        if (!loaded) load()
        context.session?.world?.environment?.suppressEndFlashAudio = true
    }

    /** Requests the credits music, with an extra music and sound tick per client tick while open (statement 26). */
    private fun music(credits: Boolean) {
        (context.session?.world?.music ?: context.rendering.audioPlayer?.music)?.credits = credits
    }

    val speed get() = CreditsContent.speed(base, direction, speedup, controls.size)

    private fun load() {
        val environment = context.environmentOrNull
        val username = context.session?.account?.username ?: environment?.profiles?.account?.selected?.username ?: ""
        val locale = environment?.profiles?.eros?.general?.language // like the headings
        val lines = ArrayList<CreditsContent.Line>()
        val wrap = { text: String -> CreditsContent.wrap(text, CreditsContent.WRAP_WIDTH) { HudCanvas.width(guiRenderer, ChatComponent.of(it, ignoreJson = true)) } }
        val narration = ArrayList<String>()
        fun add(file: ResourceLocation, locale: String? = null, parse: (String, MutableList<String>) -> List<CreditsContent.Line>) = read(file, locale) {
            val narrated = ArrayList<String>()
            lines += parse(it, narrated)
            narration += narrated
        }
        if (poem) add(END, locale) { text, narrated -> CreditsContent.poem(text, username, wrap, narrated) }
        add(CREDITS) { text, narrated -> CreditsContent.credits(Jackson.MAPPER.readValue(text, List::class.java).unsafeCast(), narrated, ::creditText) }
        if (poem) add(POST_CREDITS, locale) { text, narrated -> CreditsContent.poem(text, username, wrap, narrated) }
        this.lines = lines
        narrationTitle = WidgetNarration.join(*narration.toTypedArray())
        loaded = true
        cacheUpToDate = false
    }

    private fun read(file: ResourceLocation, locale: String?, consumer: (String) -> Unit) {
        try {
            val assets = context.environmentOrNull?.assets ?: return
            val text = readText(assets, file, locale) ?: return
            consumer(text)
        } catch (error: Throwable) {
            Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not load $file: $error" }
        }
    }

    /** The roll neither scrolls nor draws before [onOpen] has loaded its lines. */
    override fun drawAsync() {
        if (!loaded) return
        val now = TitleSpec.millis()
        if (previous >= 0) scroll = CreditsContent.scroll(scroll, (now - previous).toFloat() / TickTimer.GAME.target, speed)
        previous = now
        cacheUpToDate = false
    }

    override fun tick() {
        super.tick()
        if (finished || !loaded || !CreditsContent.finished(scroll, lines.size, size.y.toInt())) return
        finished = true
        finish()
    }

    override fun onEscape() = finish()

    private fun finish() {
        if (!poem) return guiRenderer.gui.pop()
        guiRenderer.gui.clearFromServer()
        context.input.bindings.releaseToggles()
        context.session?.connection?.send(ClientActionC2SP(ClientActionC2SP.ClientActions.PERFORM_RESPAWN))
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        val press = type != KeyChangeTypes.RELEASE
        when (key) {
            KeyCodes.KEY_UP -> direction = if (press) -1 else 1
            KeyCodes.KEY_SPACE -> speedup = press
            KeyCodes.KEY_LEFT_CONTROL, KeyCodes.KEY_RIGHT_CONTROL -> if (press) controls += key else controls -= key
            else -> return false
        }
        return true
    }

    override fun onClose() {
        super.onClose()
        context.session?.world?.environment?.suppressEndFlashAudio = false
        music(false)
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        if (!loaded) return
        val width = size.x.toInt()
        val height = size.y.toInt()
        val canvas = HudCanvas(guiRenderer, offset, consumer, options)
        wordmark.draw(HudCanvas(guiRenderer, offset + Vec2f(0.0f, -scroll), consumer, options), width, height, height + 50)
        val left = width / 2 - 128
        for ((index, line) in lines.withIndex()) {
            if (line.text.isEmpty()) continue
            val y = CreditsContent.lineY(index, lines.size, scroll, height) ?: continue
            val text = ChatComponent.of(line.text, ignoreJson = true)
            val x = if (line.centered) left + 128 - HudCanvas.width(guiRenderer, text) / 2 else left
            canvas.text(text, x.toFloat(), y, line.color)
        }
    }

    companion object {
        private val END = libreblock("texts/end.txt")
        private val CREDITS = libreblock("texts/credits.json")
        private val POST_CREDITS = libreblock("texts/postcredits.txt")

        /** LibreBlock's own [file] in the language [locale]; a resource pack that replaces the file wins. */
        internal fun readText(assets: AssetsManager, file: ResourceLocation, locale: String?): String? {
            val shown = assets.getOrNull(file)?.use { it.readBytes() }
            val replaced = shown != null && IntegratedAssets.DEFAULT.getOrNull(file)?.use { it.readBytes() }?.contentEquals(shown) == false
            val localized = locale?.takeUnless { replaced }?.let { assets.getOrNull(libreblock("${file.path.removeSuffix(".txt")}/${it.lowercase()}.txt"))?.use { stream -> stream.readBytes() } }
            return (localized ?: shown)?.decodeToString()
        }

        internal fun creditText(label: String): String {
            if (!label.startsWith("libreblock:credits.roll.")) return label
            val key = ResourceLocation.of(label)
            return IntegratedLanguage.OWN.template(key) ?: IntegratedLanguage.englishOwn.template(key) ?: label
        }

        fun open(guiRenderer: GUIRenderer, poem: Boolean) {
            val screen = CreditsRollScreen(guiRenderer, poem)
            if (poem) ContainerGUIManager.replace(guiRenderer, screen) else guiRenderer.gui.push(screen)
        }

        fun register(guiRenderer: GUIRenderer) {
            guiRenderer.context.events.listen<WinGameEvent> { guiRenderer.context.queue += { open(guiRenderer, poem = true) } }
        }
    }
}
