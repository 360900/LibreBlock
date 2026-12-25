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

package org.libreblock.gui.rendering

object RenderingOptions {
    var disabled = false
    var cursorCatch = true
    var profileFrames = false
    var debugGpuMemoryLeaks = false
    /** Reads the driver's error flag after every frame: a sync point for threaded drivers, so only on request */
    var glErrors = false
    /** Draws every GUI element a second time without its kept drawing and reports differences */
    var debugGuiCache = false
    /** Keeps driver binaries of the shader programs between runs and the programs of the last join, to warm them before the next */
    var programCache = true
    /** Initial windowed size of the launch arguments, null for the default */
    var width: Int? = null
    var height: Int? = null
    var fullscreen = false
}
