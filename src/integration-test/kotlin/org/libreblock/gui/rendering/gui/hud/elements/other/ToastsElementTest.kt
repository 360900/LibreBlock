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

package org.libreblock.gui.rendering.gui.hud.elements.other

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.advancements.AdvancementFrames
import org.libreblock.data.SoundCategories
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.audio.AbstractAudioPlayer
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.gui.elements.items.RawItemElement
import org.libreblock.gui.rendering.gui.gui.screen.ScreenCanvas
import org.libreblock.gui.rendering.gui.gui.screen.spec.ToastSpec
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.modding.event.events.HudResetEvent
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Toast updates do not depend on drawing: the HUD hidden or skipped under the loading-level screen (spec ui/gaps C2). */
@Test(groups = ["gui"])
class ToastsElementTest {
    private fun toasts() = ToastsElement(GuiRenderTestUtil.create())
    private fun ToastsElement.toast() = add(SystemToast(null, TextComponent("ab"), null, duration = { SHOWN }))

    fun `a toast slides in, stays and slides out without being drawn`() {
        val toasts = toasts()
        toasts.toast()
        assertEquals(toasts.shown, 0)
        toasts.update(START)
        assertEquals(toasts.shown, 1)
        toasts.update(START + ToastSpec.SLIDE_MS)
        toasts.update(START + ToastSpec.SLIDE_MS + SHOWN - 1)
        assertEquals(toasts.shown, 1)
        toasts.update(START + ToastSpec.SLIDE_MS + SHOWN)
        toasts.update(START + 2 * ToastSpec.SLIDE_MS + SHOWN)
        assertEquals(toasts.shown, 1)
        toasts.update(START + 2 * ToastSpec.SLIDE_MS + SHOWN + 1)
        assertEquals(toasts.shown, 0)
    }

    fun `a reconfiguration drops shown and waiting toasts at once but not the now-playing toast`() {
        val renderer = GuiRenderTestUtil.create(createSession())
        val toasts = ToastsElement(renderer)
        toasts.postInit()
        repeat(ToastSpec.SLOTS + 2) { toasts.toast() }
        toasts.nowPlaying.show(1000L)
        toasts.update(1000L)
        assertEquals(toasts.shown, ToastSpec.SLOTS)
        assertEquals(toasts.waiting, 2)
        renderer.context.events.fire(HudResetEvent(renderer.context.session!!))
        toasts.toast()
        toasts.update(1001L)
        assertEquals(toasts.shown, 1)
        assertEquals(toasts.waiting, 0)
        assertTrue(toasts.nowPlaying.active)
    }

    fun `toast sounds play at full volume`() {
        val session = createSession()
        val volumes = mutableListOf<Pair<ResourceLocation, Float>>()
        session.world.audio = object : AbstractAudioPlayer {
            override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) {
                volumes += sound to volume
            }

            override fun stopAll() = Unit
            override fun stop(sound: ResourceLocation) = Unit
        }
        val toasts = ToastsElement(GuiRenderTestUtil.create(session))
        toasts.toast()
        toasts.update(START)
        toasts.update(START + 1)
        assertEquals(volumes, listOf(minecraft("ui.toast.in") to 1.0f))
    }

    fun `the queue fills the slots finished toasts free`() {
        val toasts = toasts()
        repeat(ToastSpec.SLOTS + 1) { toasts.toast() }
        toasts.update(START)
        assertEquals(toasts.shown, ToastSpec.SLOTS)
        assertEquals(toasts.waiting, 1)
        toasts.update(START + ToastSpec.SLIDE_MS)
        toasts.update(START + ToastSpec.SLIDE_MS + SHOWN)
        toasts.update(START + 2 * ToastSpec.SLIDE_MS + SHOWN + 1)
        assertEquals(toasts.shown, 1)
        assertEquals(toasts.waiting, 0)
    }

    fun `a tutorial toast shows until hidden`() {
        val toasts = toasts()
        val toast = toasts.TutorialToast(null, "toast/tree", TextComponent("a"), TextComponent("b"), false)
        toasts.add(toast)
        toasts.update(START)
        toasts.update(START + ToastSpec.SLIDE_MS)
        toasts.update(START + 1_000_000L)
        assertEquals(toasts.shown, 1)
        toast.hide()
        toasts.update(START + 1_000_001L)
        toasts.update(START + 1_000_002L + ToastSpec.SLIDE_MS)
        assertEquals(toasts.shown, 0)
    }

    fun `a recipe toast takes a slot of the shared toast area`() {
        val toasts = toasts()
        repeat(ToastSpec.SLOTS) { toasts.toast() }
        toasts.recipe(null, null)
        toasts.update(START)
        assertEquals(toasts.shown, ToastSpec.SLOTS)
        assertEquals(toasts.waiting, 1)
    }

    fun `pairs join the shown recipe toast and extend it from their arrival`() {
        val renderer = GuiRenderTestUtil.create()
        renderer.context.environment = RenderEnvironment.from(createSession())
        val toasts = ToastsElement(renderer)
        toasts.recipe(null, null)
        toasts.update(START)
        toasts.update(START + ToastSpec.SLIDE_MS)
        toasts.update(START + ToastSpec.SLIDE_MS + 3000)
        toasts.recipe(null, null)
        assertEquals(toasts.waiting, 0)
        toasts.update(START + ToastSpec.SLIDE_MS + 3001)
        toasts.update(START + ToastSpec.SLIDE_MS + 8000)
        assertEquals(toasts.shown, 1)
        toasts.update(START + ToastSpec.SLIDE_MS + 8001)
        toasts.update(START + 2 * ToastSpec.SLIDE_MS + 8002)
        assertEquals(toasts.shown, 0)
    }

    fun `a pair added while sliding out turns the recipe toast around and keeps its append time`() {
        val renderer = GuiRenderTestUtil.create()
        renderer.context.environment = RenderEnvironment.from(createSession())
        val toasts = ToastsElement(renderer)
        val shown = START + ToastSpec.SLIDE_MS
        toasts.recipe(null, null)
        for (time in listOf(START, shown, shown + 5000)) toasts.update(time)
        toasts.recipe(null, null)
        assertEquals(toasts.waiting, 0)
        toasts.update(shown + 5300)
        val back = shown + 5300 + 450
        toasts.update(back)
        toasts.update(back + 10299)
        toasts.update(back + 10299 + 2 * ToastSpec.SLIDE_MS)
        assertEquals(toasts.shown, 1)

        val other = ToastsElement(renderer)
        other.recipe(null, null)
        for (time in listOf(START, shown, shown + 5000)) other.update(time)
        other.recipe(null, null)
        for (time in listOf(shown + 5300, back, back + 10300)) other.update(time)
        assertEquals(other.shown, 1)
        other.update(back + 10300 + ToastSpec.SLIDE_MS + 1)
        assertEquals(other.shown, 0)
    }

    fun `a recipe toast runs on and plays its sounds with the hud hidden`() {
        val session = createSession()
        val sounds = mutableListOf<ResourceLocation>()
        session.world.audio = object : AbstractAudioPlayer {
            override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) {
                sounds += sound
            }

            override fun stopAll() = Unit
            override fun stop(sound: ResourceLocation) = Unit
        }
        val renderer = GuiRenderTestUtil.create(session)
        renderer.context.environment = RenderEnvironment.from(session)
        val toasts = ToastsElement(renderer)
        toasts.recipe(null, null)
        toasts.update(START)
        renderer.hudHidden = true
        val consumer = RecordingGuiConsumer()
        toasts.forceRender(Vec2f.EMPTY, consumer, null)
        assertEquals(consumer.quads, emptyList<RecordingGuiConsumer.Quad>())
        toasts.update(START + ToastSpec.SLIDE_MS)
        toasts.update(START + ToastSpec.SLIDE_MS + 5000)
        assertEquals(sounds, listOf(minecraft("ui.toast.in"), minecraft("ui.toast.out")))
        toasts.update(START + 2 * ToastSpec.SLIDE_MS + 5001)
        assertEquals(toasts.shown, 0)
    }

    fun `advancement toast and screen item icons draw no count and no cooldown overlay`() {
        val session = createSession()
        val renderer = GuiRenderTestUtil.create(session)
        val stack = ItemStack(object : Item(minecraft("stone")) {}, 5)
        session.player.items.cooldown[minecraft("stone")] = 20
        val consumer = RecordingGuiConsumer()
        fun overlay() = consumer.quads.filter { it.tint == COOLDOWN_OVERLAY }

        RawItemElement(renderer, stack = stack, parent = null).render(Vec2f.EMPTY, consumer, null)
        assertTrue(consumer.chars.isNotEmpty())
        assertTrue(overlay().isNotEmpty(), consumer.quads.toString())

        consumer.clear()
        val toasts = ToastsElement(renderer)
        toasts.AdvancementToast(TextComponent("a"), AdvancementFrames.TASK, stack).draw(HudCanvas(renderer, Vec2f.EMPTY, consumer, null), 0.0f, 0.0f, 0)
        assertTrue(consumer.chars.isNotEmpty() && consumer.chars.all { it.start.x >= 30.0f }, consumer.chars.toString())
        assertEquals(overlay(), emptyList<RecordingGuiConsumer.Quad>())

        consumer.clear()
        ScreenCanvas.item(renderer, stack)!!.render(Vec2f.EMPTY, consumer, null)
        assertEquals(consumer.chars, emptyList<RecordingGuiConsumer.Char>())
        assertEquals(overlay(), emptyList<RecordingGuiConsumer.Quad>())
    }

    private companion object {
        const val START = 100_000L
        const val SHOWN = 1000L
        val COOLDOWN_OVERLAY = RGBAColor(255, 255, 255, 127)
    }
}
