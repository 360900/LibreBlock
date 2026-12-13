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

import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.gui.gui.screen.spec.ToastSpec
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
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

    private companion object {
        const val START = 100_000L
        const val SHOWN = 1000L
    }
}
