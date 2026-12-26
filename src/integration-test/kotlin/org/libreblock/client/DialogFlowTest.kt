/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.client

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.client.ClientTestUtil.asActive
import org.libreblock.commands.arguments.CommandDispatcher
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.dialog.DialogAction
import org.libreblock.data.dialog.DialogAfterAction
import org.libreblock.data.dialog.DialogCodec
import org.libreblock.data.dialog.DialogHolder
import org.libreblock.data.dialog.DialogLogic
import org.libreblock.data.dialog.DialogNavigation
import org.libreblock.data.dialog.DialogRegistry
import org.libreblock.data.dialog.DialogType
import org.libreblock.data.world.difficulty.Difficulties
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.NarratableScreen
import org.libreblock.gui.narrator.NarrationCollector
import org.libreblock.gui.narrator.NarrationTriggers
import org.libreblock.data.world.audio.AbstractAudioPlayer
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.AtlasElement
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.gui.popper.item.ItemInfoPopper
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerTooltips
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogActions
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogCheckbox
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogCycleButton
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogEditBox
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogItemElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogWarningButton
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogScreens
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.WaitingScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.OptionsMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.gui.widgets.ScrollArea
import org.libreblock.gui.rendering.reload.LoadingOverlayState
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.ServerLink
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.play.chat.CustomClickActionC2SP
import org.libreblock.protocol.packets.s2c.common.ServerLinksS2CP
import org.libreblock.protocol.packets.s2c.common.ClearDialogS2CP
import org.libreblock.protocol.packets.s2c.common.ShowDialogS2CP as PlayShowDialogS2CP
import org.libreblock.protocol.packets.s2c.configuration.RegistriesS2CP
import org.libreblock.protocol.packets.s2c.configuration.ShowDialogS2CP
import org.libreblock.protocol.packets.s2c.play.world.DifficultyS2CP
import org.libreblock.protocol.packets.s2c.play.world.GameRuleValuesS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.util.nbt.ItemNbt
import org.libreblock.util.system.SystemAPI
import org.libreblock.util.system.SystemUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.io.File
import java.lang.reflect.Proxy
import java.net.URI
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

object DialogFlowHarness {
    fun createPlaySession(): PlaySession {
        val session = createSession()
        session::assets.forceSet(AssetsLoader.create(session.profiles.resources, session.version))
        session.assets.load()
        session::error.forceSet(DataObserver(null))
        session.state = PlaySessionStates.LOADING
        return session
    }

    fun awaitFrames(context: RenderContext, frames: Int = 2) {
        val start = context.renderStats.totalFrames
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (context.renderStats.totalFrames < start + frames) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $frames frames" }
            Thread.sleep(20)
        }
    }

    fun awaitState(client: Client, state: ClientStates) {
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (client.state != state) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $state, got ${client.state}" }
            Thread.sleep(20)
        }
    }

    fun withPlay(test: (RenderContext, GUIRenderer, PlaySession) -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles().apply { controls.pauseOnLostFocus = false })
        var session: PlaySession? = null
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val gui = context.renderer[GUIRenderer]!!
            val play = createPlaySession().also { session = it }
            client.connect({ play }, starter = {})
            play.state = PlaySessionStates.PLAYING
            awaitState(client, ClientStates.PLAYING)
            awaitFrames(context)
            test(context, gui, play)
        } finally {
            client.stop()
            session?.assets?.unload()
        }
    }

    fun dialog(play: PlaySession, vararg fields: Pair<String, Any?>) = DialogCodec.decode(mapOf("type" to "minecraft:notice", "title" to "t", "pause" to 0.toByte(), "after_action" to "none") + fields, play.registries)
}

@Test(groups = ["rendering"])
class DialogFlowTest {

    private fun createPlaySession() = DialogFlowHarness.createPlaySession()
    private fun awaitState(client: Client, state: ClientStates) = DialogFlowHarness.awaitState(client, state)
    private fun withPlay(test: (RenderContext, GUIRenderer, PlaySession) -> Unit) = DialogFlowHarness.withPlay(test)
    private fun awaitFrames(context: RenderContext, frames: Int = 2) = DialogFlowHarness.awaitFrames(context, frames)
    private fun dialog(play: PlaySession, vararg fields: Pair<String, Any?>) = DialogFlowHarness.dialog(play, *fields)

    private fun kinds(guiRenderer: GUIRenderer) = guiRenderer.gui.screens.map {
        when (it) {
            is DialogScreen -> "D:" + it.dialog.title.message
            is WaitingScreen -> "S"
            is DialogConfirmScreen -> if (it.warning) "W" else "C"
            else -> it::class.simpleName
        }
    }

    private fun notice(title: String, after: String = "close", escape: Boolean = true) = mapOf("type" to "minecraft:notice", "title" to title, "after_action" to after, "pause" to 0.toByte(), "can_close_with_escape" to (if (escape) 1 else 0).toByte())
    private inline fun <reified T> bodyOf(screen: DialogScreen) = (DialogScreen::class.java.getDeclaredField("body").apply { isAccessible = true }.get(screen) as List<*>).filterIsInstance<T>()
    private fun field(target: Any, name: String) = target.javaClass.getDeclaredField(name).apply { isAccessible = true }
    fun `dialog widgets and focus gaps`() = withPlay { context, gui, play ->
        fun run(action: () -> Unit) = context.rendering.runOnRenderThread(action)
        fun open(vararg fields: Pair<String, Any?>): DialogScreen {
            run { DialogScreens.open(gui, dialog(play, *fields)) }
            awaitFrames(context, 1)
            return gui.gui.screens.first() as DialogScreen
        }
        val multi = open("inputs" to listOf(mapOf("type" to "minecraft:text", "key" to "t", "label" to "Note", "max_length" to 100, "multiline" to mapOf("height" to 30), "initial" to "1\n2\n3\n4")))
        val box = bodyOf<DialogEditBox>(multi).single()
        val bar = field(box, "scrollbar").get(box) as ScrollArea
        assertEquals(bar.amount, 14.0)
        assertTrue(box.onScroll(Vec2f.EMPTY, Vec2f(0f, 1f)))
        assertEquals(bar.amount, 10.0)
        run { DialogScreens.clear(gui) }
        val limited = open("inputs" to listOf(mapOf("type" to "minecraft:text", "key" to "t", "label" to "L", "max_length" to 100, "multiline" to mapOf("max_lines" to 2), "initial" to "a\nb")))
        val limitedBox = bodyOf<DialogEditBox>(limited).single()
        run { limitedBox.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS) }
        assertEquals(limitedBox.value, "a\nb")
        run { DialogScreens.clear(gui) }
        val check = open("inputs" to listOf(mapOf("type" to "minecraft:boolean", "key" to "b", "label" to "a\nb\nc")))
        assertEquals(bodyOf<DialogCheckbox>(check).single().size.y, 18.0f)
        run {
            check.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
            check.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
            DialogScreens.switch(check, DialogNavigation.Target.CURRENT)
        }
        assertTrue(field(check, "focused").get(check) === bodyOf<DialogCheckbox>(check).single())
        run { DialogScreens.clear(gui) }
        val widgets = open(
            "body" to mapOf("type" to "minecraft:item", "item" to mapOf("id" to "minecraft:stone", "count" to 5), "show_decorations" to 0.toByte()),
            "inputs" to listOf(mapOf("type" to "minecraft:number_range", "key" to "n", "label" to mapOf("text" to "N", "color" to "#123456"), "start" to 0.0f, "end" to 10.0f)),
        )
        val raw = bodyOf<DialogItemElement>(widgets).single().let { field(it, "item").get(it) }
        assertTrue(!field(raw, "decorations").getBoolean(raw))
        assertEquals(bodyOf<SliderElement>(widgets).single().value, 0.5)
        assertTrue(TextLayout.pieces(bodyOf<SliderElement>(widgets).single().textElement.chatComponent).any { it.message == "N" && it.color?.rgb == 0x123456 })
        run { DialogScreens.clear(gui) }
        val action = open("inputs" to listOf(mapOf("type" to "minecraft:text", "key" to "t", "label" to "Secret", "initial" to "hi")))
        val input = bodyOf<DialogEditBox>(action).single()
        run {
            action.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
            action.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        }
        assertTrue(action.capturesTextInput)
        for (act in listOf(DialogAction.SuggestCommand("say hi"), DialogAction.CopyToClipboard(""), DialogAction.ChangePage(1))) {
            run { DialogActions.run(action, act, DialogAfterAction.NONE) }
            assertTrue(action.capturesTextInput)
        }
        run { gui.gui.push(OptionsMenu(gui)) }
        awaitFrames(context, 1)
        run { gui.gui.pop() }
        awaitFrames(context, 1)
        run { action.onCharPress('z'.code) }
        assertEquals(input.value, "hi")
    }

    fun `dialog body clips to its view and the bar drags from where it is pressed`() = withPlay { context, gui, play ->
        fun message(text: String, color: String) = mapOf("type" to "minecraft:plain_message", "contents" to mapOf("text" to text, "color" to color))
        context.rendering.runOnRenderThread { DialogScreens.open(gui, dialog(play, "body" to listOf(message("H", "#654321"), message((1..80).joinToString("\n") { "H" }, "#123456")))) }
        awaitFrames(context, 1)
        val screen = gui.gui.screens.first() as DialogScreen
        val layout = field(screen, "layout").get(screen) as DialogLogic.Layout
        assertTrue(layout.scrollable)
        val positions = field(screen, "positions").get(screen) as Map<*, *>
        assertEquals((positions[field(screen, "warning").get(screen)] as Vec2f).y, 7.0f)
        assertEquals((positions[field(screen, "title").get(screen)] as Vec2f).y, 13.0f)
        assertEquals((positions[screen.buttons.single()] as Vec2f).y, screen.size.y - 26.0f)
        field(screen, "scroll").setDouble(screen, 4.0)
        val recording = RecordingGuiConsumer()
        context.rendering.runOnRenderThread { screen.forceRender(Vec2f.EMPTY, recording, null) }
        val body = recording.chars.filter { it.tint.rgb == 0x123456 || it.tint.rgb == 0x654321 }
        assertTrue(body.any { it.tint.rgb == 0x654321 })
        assertTrue(body.all { it.start.y >= layout.contentY && it.end.y <= layout.contentY + layout.view })

        val x = field(screen, "bodyX").getInt(screen) + field(screen, "bodyWidth").getInt(screen) + DialogLogic.SCROLLBAR_GAP + 1.0f
        val bottom = layout.contentY + layout.view - 1.0f
        context.rendering.runOnRenderThread {
            screen.onMouseAction(Vec2f(x, bottom), MouseButtons.LEFT, MouseActions.PRESS, 1)
            assertEquals(field(screen, "scroll").getDouble(screen), 4.0)
            screen.onMouseMove(Vec2f(x, bottom - 10.0f), Vec2f(x, bottom - 10.0f))
            val thumb = DialogLogic.thumbHeight(layout.view, field(screen, "bodyHeight").getInt(screen))
            assertEquals(field(screen, "scroll").getDouble(screen), maxOf(0.0, 4.0 - 10.0 * layout.maxScroll / (layout.view - thumb)))
            screen.onMouseMove(Vec2f(x, layout.contentY + layout.view + 1.0f), Vec2f(x, layout.contentY + layout.view + 1.0f))
            assertEquals(field(screen, "scroll").getDouble(screen), layout.maxScroll.toDouble())
            screen.onMouseAction(Vec2f(x, bottom), MouseButtons.LEFT, MouseActions.RELEASE, 1)
        }
    }

    fun `dialog edit box draws the text field sprites`() = withPlay { context, gui, play ->
        context.rendering.runOnRenderThread { DialogScreens.open(gui, dialog(play, "inputs" to listOf(mapOf("type" to "minecraft:text", "key" to "t", "label" to "L")))) }
        awaitFrames(context, 1)
        val box = bodyOf<DialogEditBox>(gui.gui.screens.first() as DialogScreen).single()
        // The expected sprite is resolved in the same render thread task as the draw: a lookup switches to the GUI atlas sprite once its queued upload ran on the render thread.
        fun assertDrawn(path: String, hover: Boolean = false) {
            val recording = RecordingGuiConsumer()
            var sprite: AtlasElement? = null
            context.rendering.runOnRenderThread {
                if (hover) box.onMouseEnter(Vec2f(1.0f, 1.0f), Vec2f(1.0f, 1.0f))
                sprite = ScreenSprites[gui, path]
                box.forceRender(Vec2f.EMPTY, recording, null)
            }
            val expected = sprite!!
            val quads = recording.quads
            assertTrue(quads.isNotEmpty() && quads.all { it.texture === expected.texture && it.uvStart.x >= expected.uvStart.x - 1e-6f && it.uvStart.x <= expected.uvEnd.x + 1e-6f && it.uvStart.y >= expected.uvStart.y - 1e-6f && it.uvStart.y <= expected.uvEnd.y + 1e-6f }, "$path: $quads")
        }
        assertDrawn("widget/text_field")
        assertDrawn("widget/text_field_highlighted", hover = true)
    }

    /** Under a pointer that does not move, the cached frames follow an input type change no event reports: a hovered box drawn highlighted in mouse mode is redrawn plain in keyboard mode. */
    fun `dialog edit box frames follow input type changes under a still pointer`() = withPlay { context, gui, play ->
        context.rendering.runOnRenderThread { DialogScreens.open(gui, dialog(play, "inputs" to listOf(mapOf("type" to "minecraft:text", "key" to "t", "label" to "L")))) }
        awaitFrames(context, 1)
        val box = bodyOf<DialogEditBox>(gui.gui.screens.first() as DialogScreen).single()
        /** Whether the box draws the [path] sprite now. */
        fun draws(path: String): Boolean {
            var result = false
            context.rendering.runOnRenderThread {
                val sprite = ScreenSprites[gui, path]!!
                val drawn = RecordingGuiConsumer().also { box.forceRender(Vec2f.EMPTY, it, null) }.quads.filter { it.texture === sprite.texture }
                result = drawn.isNotEmpty() && drawn.all { it.uvStart.x >= sprite.uvStart.x - 1e-6f && it.uvStart.x <= sprite.uvEnd.x + 1e-6f && it.uvStart.y >= sprite.uvStart.y - 1e-6f && it.uvStart.y <= sprite.uvEnd.y + 1e-6f }
            }
            return result
        }
        /** How often the box's cached drawing was rebuilt, and whether it is current. */
        fun cache(): Pair<Long, Boolean> {
            var result = Pair(0L, false)
            context.rendering.runOnRenderThread { result = Pair(box.cache.revision, box.cacheUpToDate) }
            return result
        }
        fun settle() {
            Thread.sleep(200)
            awaitFrames(context, 2)
        }

        context.rendering.runOnRenderThread { gui.widgetInput.setType(InputType.MOUSE); box.onMouseEnter(Vec2f(1.0f, 1.0f), Vec2f(1.0f, 1.0f)) }
        settle()
        assertTrue(draws("widget/text_field_highlighted"), "hovered in mouse mode")
        val hovered = cache()
        assertTrue(hovered.second)

        context.rendering.runOnRenderThread { gui.widgetInput.setType(InputType.KEYBOARD_ARROW) }
        settle()
        assertTrue(draws("widget/text_field"), "keyboard mode, pointer unmoved")
        val keyboard = cache()
        assertTrue(keyboard.second && keyboard.first > hovered.first, "the cached frame was rebuilt: $hovered -> $keyboard")
    }

    fun `dialog change page is unhandled and closes to the previous screen`() = withPlay { context, gui, play ->
        context.rendering.runOnRenderThread { gui.gui.push(OptionsMenu(gui)) }
        awaitFrames(context, 1)
        context.rendering.runOnRenderThread { DialogScreens.open(gui, dialog(play, "title" to "page")) }
        awaitFrames(context, 1)
        assertEquals(kinds(gui), listOf("D:page", "OptionsMenu"))
        val screen = gui.gui.screens.first() as DialogScreen
        context.rendering.runOnRenderThread { DialogActions.run(screen, DialogAction.ChangePage(2), DialogAfterAction.CLOSE) }
        awaitFrames(context, 1)
        assertEquals(kinds(gui), listOf("OptionsMenu"))
    }

    fun `change page runs the after action of the dialog`() = withPlay { context, gui, play ->
        fun open(): DialogScreen {
            context.rendering.runOnRenderThread { DialogScreens.open(gui, dialog(play, "title" to "page")) }
            awaitFrames(context, 1)
            return gui.gui.screens.first() as DialogScreen
        }
        val screen = open()
        context.rendering.runOnRenderThread { DialogActions.run(screen, DialogAction.ChangePage(2), DialogAfterAction.NONE) }
        awaitFrames(context, 1)
        assertEquals(kinds(gui).first(), "D:page")
        context.rendering.runOnRenderThread { DialogActions.run(screen, DialogAction.ChangePage(2), DialogAfterAction.WAIT_FOR_RESPONSE) }
        awaitFrames(context, 1)
        assertEquals(kinds(gui).first(), "S")
    }

    fun `dialog copy leaves the clipboard for empty values and command confirmations label their dismissal`() = withPlay { context, gui, play ->
        val previous = SystemUtil.api
        val clipboard = mutableListOf<String>()
        SystemUtil.api = object : SystemAPI {
            override fun openURL(url: String) = Unit
            override fun openFile(file: File) = Unit
            override fun getClipboard(): String? = null
            override fun setClipboard(data: String) { clipboard += data }
        }
        try {
            fun run(action: () -> Unit) {
                context.rendering.runOnRenderThread(action)
                awaitFrames(context, 1)
            }
            run { DialogScreens.open(gui, dialog(play, "title" to "copy")) }
            run { DialogActions.run(gui.gui.screens.first() as DialogScreen, DialogAction.CopyToClipboard(""), DialogAfterAction.NONE) }
            run { DialogActions.run(gui.gui.screens.first() as DialogScreen, DialogAction.CopyToClipboard("x"), DialogAfterAction.NONE) }
            assertEquals(clipboard, listOf("x"))
            assertEquals(kinds(gui), listOf("D:copy"))
            run { DialogScreens.clear(gui) }

            play.commandDispatcher = CommandDispatcher()
            fun confirm(after: DialogAfterAction): DialogConfirmScreen {
                run { DialogScreens.open(gui, dialog(play, "title" to "cmd")) }
                run { DialogActions.run(gui.gui.screens.first() as DialogScreen, DialogAction.RunCommand("say hi"), after) }
                return gui.gui.screens.first() as DialogConfirmScreen
            }
            val close = confirm(DialogAfterAction.CLOSE)
            assertEquals(close.buttons.last().textElement.chatComponent.message, ScreenText.tr(context, "gui.back").message)
            run { gui.gui.pop() }
            run { DialogScreens.clear(gui) }

            val back = confirm(DialogAfterAction.NONE)
            assertEquals(back.buttons.last().textElement.chatComponent.message, ScreenText.tr(context, "gui.back").message)
        } finally {
            SystemUtil.api = previous
        }
    }

    fun `packets without a screen to change do not wait for a frame`() = withPlay { context, gui, play ->
        play.world.loaded = true
        val client = context.rendering.client!!
        val resume = CountDownLatch(1)
        val done = CountDownLatch(1)
        fun buffer(vararg bytes: Byte) = PlayInByteBuffer(bytes, play)
        context.queue += { resume.await(30L, TimeUnit.SECONDS) }
        try {
            thread(isDaemon = true) {
                client.asActive {
                    DifficultyS2CP(buffer(3, 0)).handle(play)
                    GameRuleValuesS2CP(buffer(0)).handle(play)
                    ClearDialogS2CP(buffer()).handle(play)
                }
                done.countDown()
            }
            assertTrue(done.await(5L, TimeUnit.SECONDS))
            assertEquals(play.world.difficulty!!.difficulty, Difficulties.HARD)
        } finally {
            resume.countDown()
        }
        awaitFrames(context, 1)
        assertTrue(gui.gui.screens.isEmpty())
        client.asActive {
            PlayShowDialogS2CP(PlayInByteBuffer(PlayOutByteBuffer(play).apply { writeVarInt(0); writeNBT(notice("open")) }.toArray(), play)).handle(play)
            assertTrue(gui.gui.screens.single() is DialogScreen)
            ClearDialogS2CP(buffer()).handle(play)
        }
        assertTrue(gui.gui.screens.isEmpty())
    }

    fun `configuration dialogs act for the session that showed them`() = withPlay { context, gui, play ->
        val config = createPlaySession()
        config.serverLinks = listOf(ServerLink(ServerLinksS2CP.Label.BuiltIn(0), URI("https://a.test/1")))
        fun show(dialog: Map<String, Any?>) {
            val body = PlayOutByteBuffer(config).apply { writeNBT(dialog) }.toArray()
            ShowDialogS2CP(PlayInByteBuffer(body, config)).handle(config)
            awaitFrames(context, 1)
        }
        fun top() = gui.gui.screens.first() as DialogScreen
        try {
            context.rendering.client!!.asActive {
                show(mapOf("type" to "minecraft:server_links", "title" to "links", "pause" to 0.toByte()))
                assertSame(top().session, config)
                assertEquals(top().buttons.size, 1)
                show(notice("custom") + ("action" to mapOf("label" to "go", "action" to mapOf("type" to "minecraft:custom", "id" to "a:b"))))
            }
            val network = config.connection as TestNetwork
            while (network.take() != null) Unit
            context.rendering.runOnRenderThread { top().dialog.let { DialogActions.run(top(), (it.type as DialogType.Notice).action.action, it.afterAction) } }
            awaitFrames(context, 1)
            assertEquals((network.take() as CustomClickActionC2SP).id, ResourceLocation.of("a:b"))
            assertNull((play.connection as TestNetwork).take())
        } finally {
            config.assets.unload()
        }
    }

    fun `dialog narration names hidden labels and options`() = withPlay { context, gui, play ->
        val dialog = dialog(
            play,
            "body" to listOf(mapOf("type" to "minecraft:item", "item" to "minecraft:stone", "description" to "desc"), mapOf("type" to "minecraft:item", "item" to "minecraft:dirt", "show_tooltip" to 0.toByte())),
            "inputs" to listOf(
                mapOf("type" to "minecraft:text", "key" to "t", "label" to "Secret", "label_visible" to 0.toByte(), "initial" to "hi"),
                mapOf("type" to "minecraft:single_option", "key" to "o", "label" to "Pick", "label_visible" to 0.toByte(), "options" to listOf("a", mapOf("id" to "b", "display" to "Bee"))),
            ),
        )
        context.rendering.runOnRenderThread { DialogScreens.open(gui, dialog) }
        awaitFrames(context, 1)
        val screen = gui.gui.screens.first() as DialogScreen
        val narratable = screen as? NarratableScreen
        assertNotNull(narratable)
        fun speak(entry: NarratableEntry): String {
            val collector = NarrationCollector()
            collector.update(NarrationTriggers.SYSTEM, { key, data -> ScreenText.tr(context, key, *data).plain }) { entry.narrate(it.nest()) }
            return collector.collect(true)
        }
        val entries = narratable!!.narratables()
        assertEquals(entries.first().rank, -10)
        assertTrue(speak(entries.first()).contains(ScreenText.tr(context, "menu.custom_screen_info.button_narration").plain))
        assertEquals(entries.count { it.element is DialogItemElement }, 2)
        assertTrue(entries.filter { it.element is DialogItemElement }.all { speak(it).isNotEmpty() })
        val box = entries.first { it.element is DialogEditBox }
        assertTrue(speak(box).contains(ScreenText.tr(context, "gui.narrate.editBox", "Secret", "hi").plain))
        val warning = ScreenText.tr(context, "menu.custom_screen_info.input.tooltip").plain
        assertFalse(speak(box).contains(warning))
        context.rendering.runOnRenderThread { (box.element as DialogEditBox).apply { focused = true; " a@b.cd".forEach { onCharPress(it.code) } } }
        assertTrue(speak(box).contains(warning), speak(box))
        val cycle = speak(entries.first { it.element is DialogCycleButton })
        assertTrue(cycle.contains(ScreenText.tr(context, "options.generic_value", "Pick", "a").plain), cycle)
        assertTrue(cycle.contains(ScreenText.tr(context, "narration.cycle_button.usage.hovered", "Bee").plain), cycle)
        assertFalse(cycle.contains(ScreenText.tr(context, "options.generic_value", "Pick", "Bee").plain), cycle)

        val dirt = entries.filter { it.element is DialogItemElement }[1].element
        var focused: NarratableEntry? = null
        repeat(entries.size) {
            if (focused?.element === dirt) return@repeat
            context.rendering.runOnRenderThread { screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS) }
            focused = narratable.narratables().singleOrNull { it.focused }
        }
        assertSame(focused?.element, dirt, "Tab reaches the item without a tooltip")
        val stack = DialogItemElement::class.java.getDeclaredField("stack").apply { isAccessible = true }.get(dirt) as ItemStack
        assertEquals(stack.item.identifier.toString(), "minecraft:dirt")
        assertEquals(speak(focused!!), ScreenText.tr(context, "narration.item", ContainerTooltips.hoverName(play, stack).plain).plain, "its name and no hint")
    }

    fun `an invalid dialog item is an empty stack that keeps its place`() = withPlay { context, gui, play ->
        val broken = mapOf("minecraft:max_stack_size" to 1, "minecraft:max_damage" to 100, "minecraft:damage" to 100)
        val dialog = dialog(play, "body" to listOf(
            mapOf("type" to "minecraft:item", "item" to mapOf("id" to "minecraft:stone", "count" to 17, "components" to mapOf("minecraft:max_stack_size" to 16)), "width" to 40, "height" to 30, "description" to "desc"),
            mapOf("type" to "minecraft:item", "item" to mapOf("id" to "minecraft:stone", "components" to broken)),
            mapOf("type" to "minecraft:item", "item" to mapOf("id" to "minecraft:stone", "components" to broken + ("minecraft:unbreakable" to emptyMap<String, Any>()))),
        ))
        context.rendering.runOnRenderThread { DialogScreens.open(gui, dialog) }
        awaitFrames(context, 1)
        val screen = gui.gui.screens.first() as DialogScreen
        val items = bodyOf<DialogItemElement>(screen)
        assertEquals(items.map { field(it, "stack").get(it) != null }, listOf(false, false, true))
        assertEquals(items[0].size, Vec2f(40, 30))
        val collector = NarrationCollector()
        collector.update(NarrationTriggers.SYSTEM, { key, data -> ScreenText.tr(context, key, *data).plain }) { NarratableEntry.widget(items[0], false, false, 0).narrate(it.nest()) }
        assertEquals(collector.collect(true), ScreenText.tr(context, "narration.item", "").plain)

        context.rendering.runOnRenderThread { items[0].onMouseEnter(Vec2f(1, 1), Vec2f(50, 50)) }
        val popper = field(items[0], "popper").get(items[0]) as ItemInfoPopper
        assertEquals(popper.lines!!.map { it.message }, listOf(""))
        context.rendering.runOnRenderThread { items[0].onMouseLeave() }
        assertEquals(DialogItemElement.emptyLines(true).map { it.message }, listOf("", "minecraft:air"))
    }

    fun `waiting screen ticks once and narrates its active button`() = withPlay { context, gui, _ ->
        val screen = WaitingScreen(gui)
        awaitFrames(context, 2)
        val ticks = field(screen, "ticks")
        context.rendering.runOnRenderThread { screen.tick() }
        assertEquals(ticks.getInt(screen), 1)
        context.rendering.runOnRenderThread { while (!screen.state.active) screen.tick() }
        val active = ticks.getInt(screen)
        context.rendering.runOnRenderThread { screen.tick() }
        assertEquals(ticks.getInt(screen), active)
        val narratable = screen as? NarratableScreen
        assertNotNull(narratable)
        assertEquals(narratable!!.narratables().size, 1)
    }
    fun `quick actions pressed under the loading overlay open once it ends and skip the F3 chord`() = withPlay { context, gui, play ->
        play.world.loaded = true
        val id = minecraft("qa")
        play.dialogs.entries = listOf(id to mapOf("type" to "minecraft:notice", "title" to "qa", "pause" to 0.toByte()))
        play.dialogs.tags = mapOf(DialogRegistry.QUICK_ACTIONS_TAG to intArrayOf(0))
        val overlay = field(context.reloadManager, "overlay")
        overlay.set(context.reloadManager, LoadingOverlayState(false))
        fun tick() {
            assertTrue(context.rendering.runOnRenderThread { play.camera.interactions.tick() })
        }
        fun pressG(f3: Boolean = false) {
            context.rendering.runOnRenderThread {
                if (f3) context.events.fire(KeyInputEvent(context, KeyCodes.KEY_F3, KeyChangeTypes.PRESS))
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_G, KeyChangeTypes.PRESS))
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_G, KeyChangeTypes.RELEASE))
                if (f3) context.events.fire(KeyInputEvent(context, KeyCodes.KEY_F3, KeyChangeTypes.RELEASE))
            }
            tick()
        }
        pressG()
        assertTrue(gui.gui.screens.isEmpty())
        overlay.set(context.reloadManager, null)
        tick()
        assertTrue(gui.gui.screens.single() is DialogScreen)
        context.rendering.runOnRenderThread { gui.gui.clear() }
        awaitFrames(context, 1)
        assertTrue(gui.gui.screens.isEmpty())
        pressG(f3 = true)
        assertTrue(gui.gui.screens.isEmpty())
        pressG()
        assertTrue(gui.gui.screens.single() is DialogScreen)
        context.rendering.runOnRenderThread { gui.gui.clear() }
        awaitFrames(context, 1)
        play.player.reducedDebugInfo = true
        pressG(f3 = true)
        assertTrue(gui.gui.screens.single() is DialogScreen)
    }
    fun `dialogs open, replace, clear and wait`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val profiles = createProfiles().apply { controls.pauseOnLostFocus = false }
        val client = Client(profiles)
        var session: PlaySession? = null
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!
            val play = createPlaySession().also { session = it }
            client.connect({ play }, starter = {})
            play.state = PlaySessionStates.PLAYING
            awaitState(client, ClientStates.PLAYING)
            awaitFrames(context)
            val network = play.connection as TestNetwork
            while (network.take() != null) Unit
            fun run(action: () -> Unit) {
                client.openScreen { action() }
                awaitFrames(context)
            }
            fun dialog(title: String, after: String = "close", escape: Boolean = true) = DialogCodec.decode(notice(title, after, escape), play.registries)
            fun top() = guiRenderer.gui.screens.first() as DialogScreen

            run { DialogScreens.open(guiRenderer, dialog("a")) }
            assertEquals(kinds(guiRenderer), listOf("D:a"))
            run { DialogScreens.open(guiRenderer, dialog("b")) }
            assertEquals(kinds(guiRenderer), listOf("D:b"))

            run { DialogScreens.warn(guiRenderer) }
            assertEquals(kinds(guiRenderer), listOf("W", "D:b"))
            run { DialogScreens.open(guiRenderer, dialog("c")) }
            assertEquals(kinds(guiRenderer), listOf("W", "D:c"))
            run { DialogScreens.clear(guiRenderer) }
            assertEquals(kinds(guiRenderer), listOf("W"))
            run { guiRenderer.gui.pop() }
            assertEquals(kinds(guiRenderer), emptyList<String>())

            run { DialogScreens.open(guiRenderer, dialog("wait", after = "wait_for_response")) }
            run { DialogActions.run(top(), DialogAction.Custom(ResourceLocation.of("a:b"), null), top().dialog.afterAction) }
            assertEquals(kinds(guiRenderer), listOf("S"))
            assertEquals((network.take() as CustomClickActionC2SP).id, ResourceLocation.of("a:b"))
            run { DialogScreens.clear(guiRenderer) }
            assertEquals(kinds(guiRenderer), listOf("S"))
            run { DialogScreens.open(guiRenderer, dialog("after")) }
            assertEquals(kinds(guiRenderer), listOf("D:after"))

            run { DialogActions.run(top(), null, DialogAfterAction.NONE) }
            assertEquals(kinds(guiRenderer), listOf("D:after"))
            run { top().onEscape() }
            assertEquals(kinds(guiRenderer), emptyList<String>())

            run { DialogScreens.open(guiRenderer, dialog("stay", escape = false)) }
            run { top().onEscape() }
            assertEquals(kinds(guiRenderer), listOf("D:stay"))
            run { DialogActions.run(top(), DialogAction.ShowDialog(DialogHolder.Inline(dialog("next"))), DialogAfterAction.CLOSE) }
            assertEquals(kinds(guiRenderer), listOf("D:next"))
            run { DialogScreens.clear(guiRenderer) }
            assertNull(guiRenderer.gui.screens.firstOrNull())
            assertTrue(network.take() == null)

            run { DialogScreens.open(guiRenderer, dialog("internal")) }
            run { DialogActions.run(top(), DialogAction.Custom(ResourceLocation.of("minecraft:internal/expand_chat_queue"), null), top().dialog.afterAction) }
            assertEquals(kinds(guiRenderer), emptyList<String>())
            assertEquals((network.take() as CustomClickActionC2SP).id, ResourceLocation.of("minecraft:internal/expand_chat_queue"))
            assertNull(network.take())
        } finally {
            client.stop()
            session?.assets?.unload()
        }
    }

    fun `custom text click preserves mixed lists and nested empty-key compounds`() = withPlay { context, gui, play ->
        val network = play.connection as TestNetwork
        while (network.take() != null) Unit
        val payload = mapOf(
            "mixed" to listOf(mapOf("" to 1), mapOf("" to "x")),
            "nested" to listOf(listOf(mapOf("" to mapOf("" to 1)))),
        )
        val text = PlayOutByteBuffer(play).apply {
            writeNBTTag(mapOf(
                "text" to "Send",
                "click_event" to mapOf("action" to "custom", "id" to "example:action", "payload" to payload),
            ))
        }.toArray()
        val component = PlayInByteBuffer(text, play).readNbtChatComponent() as TextComponent

        context.rendering.runOnRenderThread {
            component.clickEvent!!.onClick(gui, Vec2f.EMPTY, MouseButtons.LEFT, MouseActions.PRESS)
        }

        val packet = network.take() as CustomClickActionC2SP
        val bytes = PlayOutByteBuffer(play).apply { packet.write(this) }.toArray()
        val encoded = CustomClickActionC2SP(PlayInByteBuffer(bytes, play))
        assertEquals(encoded.id, ResourceLocation.of("example:action"))
        assertEquals(encoded.payload, payload)
        val normalized = CustomClickActionC2SP(encoded.id, ItemNbt.normalize(encoded.payload))
        assertEquals(PlayOutByteBuffer(play).apply { normalized.write(this) }.toArray(), bytes)
    }

    fun `custom dialog clicks preserve nested compound lists from inline and registry NBT`() = withPlay { context, gui, play ->
        val network = play.connection as TestNetwork
        while (network.take() != null) Unit
        val id = ResourceLocation.of("example:dialog")
        val payload = mapOf("nested" to listOf(listOf(mapOf("" to mapOf("" to 1), "other" to 2), mapOf("" to mapOf("" to 3)))))
        val expected = mapOf("nested" to listOf(listOf(mapOf("" to mapOf("" to 1), "other" to 2), mapOf("" to 3))))
        val data = notice("Send") + ("action" to mapOf(
            "label" to "Send",
            "action" to mapOf("type" to "minecraft:custom", "id" to id.toString(), "payload" to payload),
        ))
        fun read(write: PlayOutByteBuffer.() -> Unit) = PlayInByteBuffer(PlayOutByteBuffer(play).apply(write).toArray(), play)

        val configuration = ShowDialogS2CP(read { writeNBT(data) }).dialog
        val inline = PlayShowDialogS2CP(read { writeVarInt(0); writeNBT(data) }).dialog!!
        RegistriesS2CP(read {
            writeResourceLocation(DialogRegistry.REGISTRY)
            writeVarInt(1)
            writeResourceLocation(id)
            writeBoolean(true)
            writeNBT(data)
        }).handle(play)
        val registered = PlayShowDialogS2CP(read { writeVarInt(1) }).dialog!!

        for (dialog in listOf(configuration, inline, registered)) {
            context.rendering.runOnRenderThread {
                DialogScreens.open(gui, dialog, play)
                (gui.gui.screens.first() as DialogScreen).buttons.single().submit()
            }
            val packet = network.take() as CustomClickActionC2SP
            assertEquals(packet.id, id)
            assertEquals(packet.payload, expected)
            val bytes = PlayOutByteBuffer(play).apply { packet.write(this) }.toArray()
            assertEquals(CustomClickActionC2SP(PlayInByteBuffer(bytes, play)).payload, payload)
        }
    }

    fun `multi line dialog boxes edit by line and dialogs take arrows and keyboard focus`() = withPlay { context, gui, play ->
        fun run(action: () -> Unit) = context.rendering.runOnRenderThread(action)
        run { gui.gui.push(OptionsMenu(gui)); gui.widgetInput.setType(InputType.KEYBOARD_TAB) }
        run { DialogScreens.open(gui, dialog(play, "inputs" to listOf(mapOf("type" to "minecraft:text", "key" to "t", "label" to "N", "max_length" to 10, "multiline" to mapOf("height" to 30), "initial" to "1\n2\n3\n4")))) }
        awaitFrames(context, 1)
        val screen = gui.gui.screens.first() as DialogScreen
        val focused = { field(screen, "focused").get(screen) }
        val box = bodyOf<DialogEditBox>(screen).single()
        assertSame(focused(), field(screen, "warning").get(screen))
        run { screen.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS) }
        assertSame(focused(), box)
        val bar = field(box, "scrollbar").get(box) as ScrollArea
        run {
            for (key in listOf(KeyCodes.KEY_UP, KeyCodes.KEY_HOME)) screen.onKey(key, KeyChangeTypes.PRESS)
            screen.onCharPress('a'.code)
        }
        assertEquals(box.value, "1\n2\na3\n4")
        run { for (key in listOf(KeyCodes.KEY_PAGE_DOWN, KeyCodes.KEY_BACKSPACE, KeyCodes.KEY_BACKSPACE)) screen.onKey(key, KeyChangeTypes.PRESS) }
        assertEquals(bar.amount, bar.maxScroll.toDouble())
        run { box.onMouseAction(Vec2f(box.size.x + 2.0f, 2.0f), MouseButtons.LEFT, MouseActions.PRESS, 1); box.onMouseMoveOutside(Vec2f(box.size.x + 2.0f, 100.0f)) }
        assertEquals(bar.amount, bar.maxScroll.toDouble())
        assertTrue(box.isCapturingMouse)
        var clicks = 0
        play.world.audio = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(AbstractAudioPlayer::class.java)) { _, _, _ -> clicks++; null } as AbstractAudioPlayer
        run { (field(screen, "warning").get(screen) as DialogWarningButton).onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS) }
        assertEquals(clicks, 1)
        assertFalse(screen.onMouseAction(Vec2f(1.0f, 1.0f), MouseButtons.RIGHT, MouseActions.PRESS, 1))
    }

    fun `tab and shift tab leave dialog edit boxes`() = withPlay { context, gui, play ->
        val inputs = listOf(
            mapOf("type" to "minecraft:text", "key" to "s", "label" to "S", "initial" to "one"),
            mapOf("type" to "minecraft:text", "key" to "m", "label" to "M", "multiline" to mapOf("height" to 30), "initial" to "1\n2"),
        )
        context.rendering.runOnRenderThread { DialogScreens.open(gui, dialog(play, "inputs" to inputs)) }
        awaitFrames(context, 1)
        val screen = gui.gui.screens.first() as DialogScreen
        val (single, multi) = bodyOf<DialogEditBox>(screen)
        val warning = field(screen, "warning").get(screen)
        fun key(key: KeyCodes, type: KeyChangeTypes) = context.rendering.runOnRenderThread { context.events.fire(KeyInputEvent(context, key, type)) }
        fun tab(): Any? {
            key(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
            key(KeyCodes.KEY_TAB, KeyChangeTypes.RELEASE)
            return field(screen, "focused").get(screen)
        }
        assertSame(tab(), warning)
        assertSame(tab(), single)
        assertTrue(screen.capturesTextInput)
        assertSame(tab(), multi)
        assertTrue(screen.capturesTextInput)
        assertSame(tab(), screen.buttons.single())
        key(KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.PRESS)
        assertSame(tab(), multi)
        assertSame(tab(), single)
        assertSame(tab(), warning)
        key(KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.RELEASE)
        assertEquals(single.value, "one")
        assertEquals(multi.value, "1\n2")
    }
}
