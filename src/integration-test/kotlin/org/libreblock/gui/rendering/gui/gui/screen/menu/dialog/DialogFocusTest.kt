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

package org.libreblock.gui.rendering.gui.gui.screen.menu.dialog

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.dialog.DialogCodec
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.click.OpenURLClickEvent
import org.libreblock.data.text.formatting.color.RGBArray
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.GUIManager
import org.libreblock.gui.rendering.gui.gui.PreeditLayer
import org.libreblock.gui.rendering.gui.gui.dragged.DraggedManager
import org.libreblock.gui.rendering.gui.gui.popper.PopperManager
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.gui.test.ScreenSpriteTestUtil
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.gui.widgets.Rect
import org.libreblock.gui.rendering.models.item.ItemRender
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Keyboard focus highlight of dialog widgets. */
@Test(groups = ["gui"])
class DialogFocusTest {

    private fun dialog(session: PlaySession) = DialogCodec.decode(mapOf(
        "type" to "minecraft:notice", "title" to "t", "pause" to 0.toByte(), "after_action" to "none",
    ), session.registries, session.languageView)

    private fun renderer(session: PlaySession): GUIRenderer = GuiRenderTestUtil.create(session, Vec2f(427.0f, 240.0f)).apply {
        this::gui.forceSet(GUIManager(this))
        this::preedit.forceSet(PreeditLayer(this))
        this::popper.forceSet(PopperManager(this))
        this::dragged.forceSet(DraggedManager(this))
        this::currentMousePosition.forceSet(DataObserver(Vec2f.EMPTY))
    }

    /** Tab focuses the footer button and draws its highlighted sprite; moving focus on draws the normal one again. */
    fun `tab focused dialog button draws the highlighted sprite`() {
        val session = SessionTestUtil.createSession()
        val renderer = renderer(session)
        ScreenSpriteTestUtil.loadButton(session, renderer)
        val screen = DialogScreen(renderer, dialog(session), session)
        screen.forceSilentApply()
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        val recording = RecordingGuiConsumer()
        screen.forceRender(Vec2f.EMPTY, recording, null)
        assertEquals(ScreenSpriteTestUtil.button(renderer, recording), "hovered")

        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        recording.clear()
        screen.forceRender(Vec2f.EMPTY, recording, null)
        assertEquals(ScreenSpriteTestUtil.button(renderer, recording), "normal")
    }

    fun `widgets scrolled out of view stay narration candidates`() {
        val session = SessionTestUtil.createSession()
        val renderer = renderer(session)
        val dialog = DialogCodec.decode(mapOf(
            "type" to "minecraft:multi_action", "title" to "t", "pause" to 0.toByte(), "after_action" to "none", "columns" to 1,
            "actions" to List(20) { mapOf("label" to "b$it") },
        ), session.registries, session.languageView)
        val screen = DialogScreen(renderer, dialog, session)
        screen.forceSilentApply()
        val candidates = screen.narratables().map { it.element }
        assertEquals(candidates.size, 21)
        val center = Vec2f(213.0f, 120.0f)
        assertTrue(screen.onScroll(center, Vec2f(0.0f, -10.0f)))
        assertEquals(screen.narratables().map { it.element }, candidates)
    }

    private fun loadDialogSprites(renderer: GUIRenderer) {
        val names = listOf("dialog/warning_button", "dialog/warning_button_highlighted", "widget/checkbox", "widget/checkbox_highlighted", "widget/checkbox_selected", "widget/checkbox_selected_highlighted")
        val assets = MemoryAssetsManager()
        names.forEachIndexed { index, name -> assets.push(minecraft("textures/gui/sprites/$name.png"), png(1, 1, 0xFF000000.toInt() or (index + 1) * 0x404040)) }
        renderer.context.requireSession().assets += assets
        DialogSprites.register(renderer.atlas)
        renderer.atlas.load()
    }

    private fun drew(renderer: GUIRenderer, recording: RecordingGuiConsumer, path: String): Boolean {
        val element = DialogSprites[renderer, path] ?: return false
        return recording.quads.any { quad ->
            quad.texture === element.texture && quad.uvStart.x >= element.uvStart.x - 1e-6f && quad.uvStart.x <= element.uvEnd.x + 1e-6f &&
                quad.uvStart.y >= element.uvStart.y - 1e-6f && quad.uvStart.y <= element.uvEnd.y + 1e-6f
        }
    }

    fun `keyboard focus highlights only the focused dialog checkbox and warning button`() {
        val session = SessionTestUtil.createSession()
        val renderer = renderer(session)
        loadDialogSprites(renderer)
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        val a = DialogCheckbox(renderer, TextComponent("a"), false)
        val b = DialogCheckbox(renderer, TextComponent("b"), false)
        a.onMouseEnter(Vec2f.EMPTY, Vec2f.EMPTY)
        b.onFocusChange(true)
        val ra = RecordingGuiConsumer().also { a.forceRender(Vec2f.EMPTY, it, null) }
        val rb = RecordingGuiConsumer().also { b.forceRender(Vec2f.EMPTY, it, null) }
        assertTrue(drew(renderer, ra, "widget/checkbox"))
        assertFalse(drew(renderer, ra, "widget/checkbox_highlighted"))
        assertTrue(drew(renderer, rb, "widget/checkbox_highlighted"))

        val warning = DialogWarningButton(renderer, TextComponent("tip")) {}
        warning.onFocusChange(true)
        val rw = RecordingGuiConsumer().also { warning.forceRender(Vec2f.EMPTY, it, null) }
        assertTrue(drew(renderer, rw, "dialog/warning_button_highlighted"))
    }

    /** A held key sends one press and then only repeats. */
    fun `held Return and Space press dialog widgets again`() {
        val renderer = renderer(SessionTestUtil.createSession())
        var submits = 0
        var clicks = 0
        val checkbox = DialogCheckbox(renderer, TextComponent("a"), false)
        val warning = DialogWarningButton(renderer, TextComponent("tip")) { submits++ }
        val message = DialogMessageElement(renderer, TextComponent("link").apply { clickEvent = OpenURLClickEvent("https://example.org") }, 100) { clicks++ }
        for (key in listOf(KeyCodes.KEY_ENTER, KeyCodes.KEY_SPACE)) {
            for (type in listOf(KeyChangeTypes.PRESS, KeyChangeTypes.REPEAT, KeyChangeTypes.REPEAT, KeyChangeTypes.RELEASE)) {
                for (element in listOf(checkbox, warning, message)) element.onKey(key, type)
                if (type == KeyChangeTypes.PRESS) assertEquals(checkbox.checked, key == KeyCodes.KEY_ENTER)
            }
            assertEquals(checkbox.checked, key == KeyCodes.KEY_ENTER)
        }
        assertEquals(submits, 6)
        assertEquals(clicks, 6)
    }

    fun `a bundle in a server dialog shows its contents in the item tooltip`() {
        val session = SessionTestUtil.createSession()
        val renderer = renderer(session)
        val dialog = DialogCodec.decode(mapOf(
            "type" to "minecraft:notice", "title" to "t", "pause" to 0.toByte(), "after_action" to "none",
            "body" to listOf(mapOf(
                "type" to "minecraft:item",
                "item" to mapOf(
                    "id" to "minecraft:bundle",
                    "components" to mapOf("minecraft:bundle_contents" to listOf(mapOf("id" to "minecraft:diamond", "count" to 1))),
                ),
            )),
        ), session.registries, session.languageView)
        val screen = DialogScreen(renderer, dialog, session)
        screen.forceSilentApply()
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        repeat(2) { screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS) }
        val popper = renderer.popper.shown.single { !it.dead }
        assertEquals(popper.size.y, 55.0f)
        val recording = RecordingGuiConsumer()
        val diamond = session.registries.item[minecraft("diamond")]!!
        val previous = diamond.model
        val drawn = ArrayList<Pair<Vec2f, Vec2f>>()
        diamond.model = object : ItemRender {
            override fun render(gui: GUIRenderer, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, size: Vec2f, stack: ItemStack, tints: RGBArray?) {
                drawn += Pair(offset, size)
            }

            override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) = Unit
        }
        try {
            popper.forceRender(Vec2f.EMPTY, recording, null)
        } finally {
            diamond.model = previous
        }
        assertEquals(drawn, listOf(Pair(Vec2f(78.0f, 16.0f), Vec2f(16.0f, 16.0f))))
    }

    fun `waiting screen button is focused and pressed by keyboard once active`() {
        val session = SessionTestUtil.createSession()
        val renderer = renderer(session)
        for (key in listOf(KeyCodes.KEY_ENTER, KeyCodes.KEY_SPACE)) {
            val screen = WaitingScreen(renderer)
            renderer.gui.push(screen)
            renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
            repeat(100) { screen.tick() }
            screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
            screen.onKey(key, KeyChangeTypes.PRESS)
            assertEquals(renderer.gui.screens, listOf(screen))
            screen.tick()
            screen.onKey(key, KeyChangeTypes.PRESS)
            assertEquals(renderer.gui.screens, listOf(screen), "not focused yet")
            screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
            assertTrue(screen.narratables().single().focused)
            screen.onKey(key, KeyChangeTypes.PRESS)
            assertTrue(renderer.gui.screens.isEmpty())
        }
    }

    fun `an item focused by keyboard shows its tooltip below the scrolled widget`() {
        val session = SessionTestUtil.createSession()
        val renderer = renderer(session)
        val dialog = DialogCodec.decode(mapOf(
            "type" to "minecraft:notice", "title" to "t", "pause" to 0.toByte(), "after_action" to "none",
            "body" to listOf(
                mapOf("type" to "minecraft:plain_message", "contents" to (1..20).joinToString("\n") { "line $it" }),
                mapOf("type" to "minecraft:item", "item" to "minecraft:stone"),
            ),
        ), session.registries, session.languageView)
        val screen = DialogScreen(renderer, dialog, session)
        screen.forceSilentApply()
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        repeat(3) { screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS) }
        val popper = renderer.popper.shown.single { !it.dead }
        assertEquals(popper.widget, Rect(205, 191, 16, 16))
        assertEquals(popper.layoutOffset, Vec2f(208.0f, 211.0f))
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        assertTrue(renderer.popper.shown.none { !it.dead })
    }

    fun `an item hovered by mouse shows its tooltip beside the cursor`() {
        val session = SessionTestUtil.createSession()
        val renderer = renderer(session)
        val dialog = DialogCodec.decode(mapOf(
            "type" to "minecraft:notice", "title" to "t", "pause" to 0.toByte(), "after_action" to "none",
            "body" to listOf(mapOf("type" to "minecraft:item", "item" to "minecraft:stone")),
        ), session.registries, session.languageView)
        val screen = DialogScreen(renderer, dialog, session)
        screen.forceSilentApply()
        renderer.widgetInput.setType(InputType.MOUSE)
        val mouse = Vec2f(213.0f, 71.0f)
        screen.onMouseMove(mouse, mouse)
        val popper = renderer.popper.shown.single { !it.dead }
        assertNull(popper.widget)
        assertEquals(popper.layoutOffset, Vec2f(mouse.x + 12.0f, mouse.y - 12.0f))
    }

    fun `hovering a keyboard focused item hides its old tooltip`() {
        val session = SessionTestUtil.createSession()
        val renderer = renderer(session)
        val dialog = DialogCodec.decode(mapOf(
            "type" to "minecraft:notice", "title" to "t", "pause" to 0.toByte(), "after_action" to "none",
            "body" to listOf(
                mapOf("type" to "minecraft:plain_message", "contents" to (1..20).joinToString("\n") { "line $it" }),
                mapOf("type" to "minecraft:item", "item" to "minecraft:stone"),
            ),
        ), session.registries, session.languageView)
        val screen = DialogScreen(renderer, dialog, session)
        screen.forceSilentApply()
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        repeat(3) { screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS) }
        val focused = renderer.popper.shown.single { !it.dead }
        assertEquals(focused.widget, Rect(205, 191, 16, 16))

        renderer.widgetInput.setType(InputType.MOUSE)
        val mouse = Vec2f(213.0f, 199.0f)
        screen.onMouseMove(mouse, mouse)
        assertTrue(focused.dead)
        val hovered = renderer.popper.shown.single { !it.dead }
        assertNull(hovered.widget)
        assertEquals(hovered.layoutOffset, Vec2f(mouse.x + 12.0f, mouse.y - 12.0f))
        screen.onMouseMove(Vec2f.EMPTY, Vec2f.EMPTY)
        assertTrue(renderer.popper.shown.none { !it.dead })
    }

    fun `email warning tooltip shows below the box focused by keyboard`() {
        val session = SessionTestUtil.createSession()
        val renderer = renderer(session)
        val dialog = DialogCodec.decode(mapOf(
            "type" to "minecraft:notice", "title" to "t", "inputs" to listOf(mapOf("type" to "minecraft:text", "key" to "k", "label" to "l")),
        ), session.registries, session.languageView)
        val screen = DialogScreen(renderer, dialog, session)
        fun shown() = renderer.popper.shown.filter { !it.dead }
        fun frame() {
            screen.forceRender(Vec2f.EMPTY, RecordingGuiConsumer(), null)
            screen.tick()
        }
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        repeat(2) { screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS) }
        frame()
        "a@b.c".forEach { screen.onCharPress(it.code) }
        // the box is 200 x 20 in a 427 wide window, below its label at the top of the content
        assertEquals(shown().single().widget, Rect(113, 63 + 13, 200, 20))

        renderer.widgetInput.setType(InputType.MOUSE)
        frame()
        assertTrue(shown().isEmpty())
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        frame()
        assertEquals(shown().size, 1)
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        assertTrue(shown().isEmpty())
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        repeat(2) { screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS) }
        frame()
        screen.onHide()
        assertTrue(shown().isEmpty())
    }

    fun `warning tooltip hides below the screen opened by keyboard and returns with it`() {
        val session = SessionTestUtil.createSession()
        val renderer = renderer(session)
        val screen = DialogScreen(renderer, dialog(session), session)
        fun shown() = renderer.popper.shown.filter { !it.dead }
        renderer.gui.push(screen)
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        assertEquals(shown().size, 1)

        screen.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
        val confirm = renderer.gui.screens.first() as DialogConfirmScreen
        assertTrue(confirm.warning)
        assertTrue(shown().isEmpty())

        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        confirm.onEscape()
        assertEquals(renderer.gui.screens, listOf(screen))
        assertEquals(shown().size, 1)
    }
}
