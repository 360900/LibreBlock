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

package org.libreblock.gui.rendering.camera.fog

import de.bixilon.kmath.vec.vec4.f.Vec4f
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import org.libreblock.data.world.environment.EnvColor

/** The fog of the current frame (rendering/sky, rules 28 to 46). */
class FogState {
    var enabled = true
    var type = FogType.ATMOSPHERIC
    var color = EnvColor.BLACK
    var start = 0.0f
    var end = 1024.0f
    var skyEnd = 512.0f
    var cloudEnd = 2048.0f
    var renderStart = 172.8f
    var renderEnd = 192.0f
    var skipSky = false
    var revision by observed(-1)

    val uniformColor get() = if (enabled) Vec4f(color.r, color.g, color.b, 1.0f) else Vec4f(0.0f, 0.0f, 0.0f, 0.0f)
    val uniformStart get() = if (enabled) start else Float.MAX_VALUE
    val uniformEnd get() = if (enabled) end else Float.MAX_VALUE
    val uniformSkyEnd get() = if (enabled) skyEnd else Float.MAX_VALUE
    val uniformCloudEnd get() = if (enabled) cloudEnd else Float.MAX_VALUE
    val uniformRenderStart get() = if (enabled) renderStart else Float.MAX_VALUE
    val uniformRenderEnd get() = if (enabled) renderEnd else Float.MAX_VALUE
}
