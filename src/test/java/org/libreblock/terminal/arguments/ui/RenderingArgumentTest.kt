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

package org.libreblock.terminal.arguments.ui

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.parse
import com.github.ajalt.clikt.parameters.groups.provideDelegate
import org.libreblock.gui.rendering.RenderingOptions
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RenderingArgumentTest {

    private class Command : CliktCommand() {
        val rendering by RenderingArgument()
        override fun run() = Unit
    }

    private fun apply(vararg args: String) = Command().apply { parse(args.toList()) }.rendering.apply()

    @AfterTest
    fun reset() {
        RenderingOptions.glErrors = false
        RenderingOptions.programCache = true
        RenderingOptions.width = null
        RenderingOptions.height = null
        RenderingOptions.fullscreen = false
    }

    @Test
    fun `no gl error reads and the program cache by default`() {
        apply()
        assertFalse(RenderingOptions.glErrors)
        assertTrue(RenderingOptions.programCache)
    }

    @Test
    fun `gl error reads and no program cache on request`() {
        apply("--debug-gl-errors", "--no-program-cache")
        assertTrue(RenderingOptions.glErrors)
        assertFalse(RenderingOptions.programCache)
    }

    @Test
    fun `launch window geometry and fullscreen flag`() {
        apply()
        assertNull(RenderingOptions.width)
        assertNull(RenderingOptions.height)
        assertFalse(RenderingOptions.fullscreen)
        apply("--width", "1280", "--height", "720", "--fullscreen")
        assertEquals(1280, RenderingOptions.width)
        assertEquals(720, RenderingOptions.height)
        assertTrue(RenderingOptions.fullscreen)
    }
}
