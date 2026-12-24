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

package org.libreblock.gui.rendering.gui.gui.popper.item

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerFormulas
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerSprites
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerTooltips
import org.libreblock.gui.rendering.gui.gui.screen.container.Draw
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Item hover tooltip layout and feature-disabled line. */
@Test(groups = ["gui"])
class ItemInfoPopperTest {

    private fun text(popper: ItemInfoPopper): String = (ItemInfoPopper::class.java.getDeclaredField("rows").apply { isAccessible = true }.get(popper) as List<*>)
        .joinToString("\n") { ((it as Pair<*, *>).first as TextElement).chatComponent.message }

    fun `a feature-disabled item shows the disabled line`() {
        val session = createSession()
        val gui = GuiRenderTestUtil.create(session)
        val stack = ItemStack(session.registries.item[minecraft("stone")]!!)
        val disabled = session.language.forceTranslate(minecraft("item.disabled")).message
        session.features = emptySet()
        assertTrue(disabled in text(ItemInfoPopper(gui, Vec2f.EMPTY, stack, wrap = false)))
        session.features = setOf(minecraft("vanilla"))
        assertFalse(disabled in text(ItemInfoPopper(gui, Vec2f.EMPTY, stack, wrap = false)))
    }

    fun `item tooltip lines are ten pixels high with a two pixel gap after the title`() {
        val session = createSession()
        val gui = GuiRenderTestUtil.create(session)
        val stack = ItemStack(session.registries.item[minecraft("stone")]!!)
        val one = ItemInfoPopper(gui, Vec2f.EMPTY, stack, listOf(TextComponent("f")), wrap = false)
        assertEquals(one.size.y, 8.0f)
        val two = ItemInfoPopper(gui, Vec2f.EMPTY, stack, listOf(TextComponent("f"), TextComponent("b")), wrap = false)
        assertEquals(two.size.y, 20.0f)
        val recording = RecordingGuiConsumer()
        two.forceRender(Vec2f.EMPTY, recording, null)
        assertEquals(recording.chars.map { it.start.y }.distinct().sorted(), listOf(0.0f, 1.0f, 12.0f, 13.0f))
    }

    fun `a line feed is a glyph of an unwrapped line and ends a wrapped one`() {
        val session = createSession()
        val gui = GuiRenderTestUtil.create(session)
        gui.context.font = GuiRenderTestUtil.font()
        val lines = listOf(TextComponent("a\nb"), TextComponent("c"))
        fun drawn(wrap: Boolean, size: Vec2f): List<Vec2f> {
            val popper = ItemInfoPopper(gui, Vec2f.EMPTY, ItemStack(session.registries.item[minecraft("stone")]!!), lines, wrap = wrap)
            assertEquals(popper.size, size)
            return RecordingGuiConsumer().also { popper.forceRender(Vec2f.EMPTY, it, null) }.chars.map { it.start }
        }
        assertEquals(drawn(false, Vec2f(15.0f, 20.0f)), listOf(Vec2f(0.0f, 0.0f), Vec2f(5.0f, 0.0f), Vec2f(10.0f, 0.0f), Vec2f(0.0f, 12.0f)))
        assertEquals(drawn(true, Vec2f(5.0f, 30.0f)), listOf(Vec2f(0.0f, 0.0f), Vec2f(0.0f, 10.0f), Vec2f(0.0f, 22.0f)))
        val container = RecordingGuiConsumer()
        ContainerTooltips.drawLines(ContainerSprites.Canvas(HudCanvas(gui, Vec2f.EMPTY, container, null)), lines, 0, 20)
        assertEquals(container.chars.map { it.start.x }, listOf(12.0f, 17.0f, 22.0f, 12.0f))
    }

    private fun bundle(session: org.libreblock.protocol.network.session.play.PlaySession, contents: List<ItemStack>) =
        ItemStack(session.registries.item[minecraft("bundle")]!!, components = ItemComponents(added = mapOf(ItemRules.BUNDLE_CONTENTS to contents)))

    fun `a bundle tooltip includes its preview image`() {
        val session = createSession()
        val gui = GuiRenderTestUtil.create(session)
        val stone = ItemStack(object : Item(minecraft("bundle_preview_content")) {}, count = 2)
        val popper = ItemInfoPopper(gui, Vec2f.EMPTY, bundle(session, listOf(stone)), listOf(TextComponent("f")), wrap = false)
        assertEquals(popper.size, Vec2f(96.0f, 55.0f))
        val recording = RecordingGuiConsumer()
        popper.forceRender(Vec2f.EMPTY, recording, null)
        assertTrue(recording.quads.any { it.start == Vec2f(76.0f, 16.0f) && it.end == Vec2f(92.0f, 32.0f) }, recording.quads.toString())
    }

    /** The label of a full bundle lies 3 below the top of its bar. */
    fun `the bundle bar follows the grid and the hidden count is centred in the last cell`() {
        val session = createSession()
        val gui = GuiRenderTestUtil.create(session)
        gui.context.font = GuiRenderTestUtil.font()
        val stone = ItemStack(session.registries.item[minecraft("stone")]!!)
        for ((size, bar) in listOf(1 to 28, 5 to 52, 13 to 76)) {
            val recording = RecordingGuiConsumer()
            val hud = HudCanvas(gui, Vec2f.EMPTY, recording, null)
            val shown = ContainerFormulas.bundleShown(size)
            val preview = ContainerTooltips.BundlePreview(List(size) { stone }, ItemRules.Fraction.ONE, shown, (minOf(size, 12) + 3) / 4, size - shown)
            ContainerTooltips.drawBundlePreview(ContainerSprites.Canvas(hud), session, preview, 0, 0, -1, emptyList(), null)
            val (label, count) = recording.chars.partition { it.start.y >= bar }
            assertEquals(label.minOf { it.start.y }, bar + 3.0f)
            assertEquals(count.isEmpty(), size <= 12)
            if (count.isEmpty()) continue
            assertEquals(count.minOf { it.start.y }, 58.0f)
            assertEquals(count.minOf { it.start.x }, 84.0f - hud.width(TextComponent("+5")) / 2)
        }
    }

    fun `an empty bundle tooltip reserves the description height`() {
        val session = createSession()
        val gui = GuiRenderTestUtil.create(session)
        val popper = ItemInfoPopper(gui, Vec2f.EMPTY, bundle(session, emptyList()), listOf(TextComponent("f")), wrap = false)
        val description = ContainerTooltips.emptyDescription(session) { HudCanvas.width(gui, it) }
        assertEquals(popper.size, Vec2f(96.0f, (10 + description.size * 9 + 21).toFloat()))
    }

    fun `an empty bundle image is centred in a wider tooltip`() {
        assertEquals(ContainerFormulas.bundleLeft(0, 101), 2)
        val left = ContainerFormulas.bundleLeft(20, 150)
        assertEquals(left, 47)
        val session = createSession()
        val gui = GuiRenderTestUtil.create(session)
        gui.context.font = GuiRenderTestUtil.font()
        val preview = ContainerTooltips.bundlePreview(session, bundle(session, emptyList()))!!
        val description = listOf(TextComponent("a"), TextComponent("b"))
        assertEquals(ContainerTooltips.bundlePreviewHeight(preview, description), 39)
        val recording = RecordingGuiConsumer()
        ContainerTooltips.drawBundlePreview(ContainerSprites.Canvas(HudCanvas(gui, Vec2f.EMPTY, recording, null)), session, preview, left, 40, -1, description, null)
        val gray = recording.chars.filter { it.tint == HudCanvas.argb(0xFFAAAAAA.toInt()) }
        assertEquals(gray.map { it.start }, listOf(Vec2f(47.0f, 40.0f), Vec2f(47.0f, 49.0f)))
        assertEquals(recording.chars.filter { it.tint == HudCanvas.argb(-1) }.minOf { it.start.y }, 65.0f)
        assertEquals(ContainerTooltips.bundleBar(preview, left, 62), listOf(Draw.Sprite("container/bundle/bundle_progressbar_border", 47, 62, 96, 13)))
    }

    fun `the preview of a bundle popper is centred under a wide title`() {
        val session = createSession()
        val gui = GuiRenderTestUtil.create(session)
        gui.context.font = GuiRenderTestUtil.font()
        val popper = ItemInfoPopper(gui, Vec2f.EMPTY, bundle(session, emptyList()), listOf(TextComponent("a".repeat(30))), wrap = false)
        val recording = RecordingGuiConsumer()
        popper.forceRender(Vec2f.EMPTY, recording, null)
        assertTrue(popper.size.x > 96.0f)
        val gray = recording.chars.filter { it.tint == HudCanvas.argb(0xFFAAAAAA.toInt()) }
        assertEquals(popper.size.x, 150.0f)
        assertEquals(gray.minOf { it.start.x }, 27.0f)
    }
}
