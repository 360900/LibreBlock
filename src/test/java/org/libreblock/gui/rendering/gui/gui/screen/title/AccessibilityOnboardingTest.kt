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

package org.libreblock.gui.rendering.gui.gui.screen.title

import org.junit.jupiter.api.Test
import org.libreblock.config.profile.profiles.gui.chat.NarratorModes
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.gui.narrator.NarratorWarning
import org.libreblock.gui.rendering.gui.gui.screen.title.AccessibilityOnboardingScreen.Point
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** other/gaps-6 test vectors, Part 4. */
class AccessibilityOnboardingTest {

    @Test
    fun layout() {
        val two = AccessibilityOnboardingScreen.layout(427, 240, 2)
        assertEquals(101, two.top)
        assertEquals(Point(26, 109), two.panel)
        assertEquals(26, AccessibilityOnboardingScreen.panelHeight(2))
        assertEquals(listOf(Point(59, 151), Point(217, 151), Point(59, 179), Point(217, 179)), two.buttons)
        assertEquals(Point(138, 214), two.proceed)
        assertEquals(124, AccessibilityOnboardingScreen.contentHeight(4))
        assertEquals(83, AccessibilityOnboardingScreen.layout(427, 240, 4).top)
        assertEquals(120, AccessibilityOnboardingScreen.layout(427, 480, 4).top)
    }

    @Test
    fun fades() {
        val fades = AccessibilityOnboardingScreen.Fades()
        assertEquals(0.0f, fades.alpha(0))
        assertEquals(0.0f, fades.alpha(1000))
        assertEquals(0.5f, fades.alpha(1500))
        assertEquals(1.0f, fades.alpha(2000))
        assertFalse(fades.fadingIn)

        fades.startOut(10_000)
        fades.startOut(10_100)
        assertEquals(0.5f, fades.alpha(10_250))
        assertEquals(0.0f, fades.alpha(10_500))
        assertFalse(fades.finished(10_999))
        assertTrue(fades.finished(11_000))
    }

    @Test
    fun `fade-out wins over fade-in`() {
        val fades = AccessibilityOnboardingScreen.Fades()
        fades.alpha(0)
        fades.startOut(1800)
        assertEquals(0.6f, fades.alpha(2000), 1.0e-6f)
    }

    @Test
    fun prompt() {
        val focused = AccessibilityOnboardingScreen.Prompt()
        assertEquals(41, (1..100).first { focused.tick(true) })
        assertFalse((1..100).any { focused.tick(true) })

        val unfocused = AccessibilityOnboardingScreen.Prompt()
        assertEquals(61, (1..100).first { unfocused.tick(it !in 41..60) })
    }

    @Test
    fun `narrator startup warning`() {
        var shown = 0
        assertFalse(NarratorWarning.confirm(NarratorModes.ALL, false) { shown++; 1 })
        assertEquals(1, shown)
        assertTrue(NarratorWarning.confirm(NarratorModes.ALL, false) { 0 })
        assertFalse(NarratorWarning.confirm(NarratorModes.ALL, false) { -1 })
        val failures = ArrayList<String?>()
        assertFalse(NarratorWarning.confirm(NarratorModes.ALL, false, { failures += it.message }) { throw IllegalStateException("no screen") })
        assertEquals(listOf<String?>("no screen"), failures)
        assertFalse(NarratorWarning.confirm(NarratorModes.ALL, false, { error("it was shown") }) { -1 })
        assertTrue(NarratorWarning.confirm(NarratorModes.OFF, false) { error("no box") })
        assertTrue(NarratorWarning.confirm(NarratorModes.ALL, true) { error("no box") })
        assertFalse(NarratorWarning.message().contains("Minecraft"))
        assertEquals(2, NarratorWarning.message().lines().size)
    }

    @Test
    fun `the narrator warning has English buttons before a language is loaded`() {
        val loaded = IntegratedLanguage.LANGUAGE.translators.toMap()
        IntegratedLanguage.LANGUAGE.translators.clear()
        try {
            assertEquals(listOf("Yes", "No"), NarratorWarning.answers().toList())
            assertTrue(NarratorWarning.message().startsWith("The text-to-speech library could not be started."))
        } finally {
            IntegratedLanguage.LANGUAGE.translators += loaded
        }
    }
}
