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

package org.libreblock.gui.rendering.entities.renderer

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.time.TimeUtil.now
import org.libreblock.data.world.chunk.light.types.LightLevel
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

/** Placement of an entity drawn by a block entity: [transform] follows the entity position, and the entity is drawn only while the block entity is. */
class EntityDisplay {
    @Volatile
    var transform = Mat4f()

    /** The block entity's own light, used instead of the entity light by the flame (rendering/entity-flames 16.3.4). */
    @Volatile
    var light: LightLevel? = null

    /** The entity's own position, which the name tag distance gates measure from (other/gaps-14 statement 19.2). */
    @Volatile
    var position: Vec3d? = null

    @Volatile
    private var last: ValueTimeMark? = null

    val drawn get() = last?.let { now() - it < TIMEOUT } == true

    fun draw(transform: Mat4f) {
        this.transform = transform
        last = now()
    }

    private companion object {
        val TIMEOUT = 200.milliseconds
    }
}
