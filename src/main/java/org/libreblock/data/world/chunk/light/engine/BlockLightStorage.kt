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

package org.libreblock.data.world.chunk.light.engine

import org.libreblock.data.world.chunk.light.engine.LightQueue.Companion.ALL
import org.libreblock.data.world.chunk.light.engine.LightQueue.Companion.entry
import org.libreblock.data.world.chunk.light.engine.LightQueue.Companion.except

/** Block light, spec `light/engine` section 10. */
class BlockLightStorage(engine: LightEngine) : LightStorage(engine) {

    override fun create(sx: Int, sy: Int, sz: Int) = LightLayer()

    override fun check(x: Int, y: Int, z: Int) {
        val layer = layerAt(x, y, z) ?: return
        val state = engine.state(x, y, z)
        val emission = engine.emission(x, z, state)
        val level = layer[index(x, y, z)]
        val position = CheckSet.pack(x, y, z)
        if (emission < level) {
            write(x, y, z, 0)
            darkening.add(position, entry(level, ALL))
        } else {
            pullIn(x, y, z)
        }
        if (emission > 0) brightening.add(position, entry(emission, ALL, emission = true, shapeless = LightRules.shapeless(state)))
    }

    override fun darkened(fx: Int, fy: Int, fz: Int, tx: Int, ty: Int, tz: Int, direction: Int, level: Int) {
        val state = engine.state(tx, ty, tz)
        val emission = engine.emission(tx, tz, state)
        val position = CheckSet.pack(tx, ty, tz)
        if (emission < level) darkening.add(position, entry(level, except(direction xor 1)))
        if (emission > 0) brightening.add(position, entry(emission, ALL, emission = true, shapeless = LightRules.shapeless(state)))
    }
}
