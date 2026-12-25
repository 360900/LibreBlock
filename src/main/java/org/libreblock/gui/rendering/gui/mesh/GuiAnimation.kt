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
package org.libreblock.gui.rendering.gui.mesh

/**
 * Tracks drawing that changes every frame (obfuscated text, rendering/text statement 31; scrolling labels, ui/widgets statement 29).
 * A cache that received such drawing is rebuilt on the next frame, and so is every cache it was drawn into.
 */
object GuiAnimation {
    private val drawn = ThreadLocal.withInitial { false }

    /** The current drawing changes every frame */
    fun mark() = drawn.set(true)

    /** Starts a cache scope; returns the state of the enclosing scope */
    fun enter(): Boolean = drawn.get().also { drawn.set(false) }

    /** Runs [draw] for a drawing nobody sees: what it marks does not count. */
    fun ignore(draw: () -> Unit) {
        val outer = drawn.get()
        try {
            draw()
        } finally {
            drawn.set(outer)
        }
    }

    /** Ends a cache scope started by [enter]; returns whether the scope drew anything animated */
    fun leave(outer: Boolean): Boolean = drawn.get().also { drawn.set(outer || it) }
}
