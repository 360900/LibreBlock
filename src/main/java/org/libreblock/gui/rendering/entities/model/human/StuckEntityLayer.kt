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

package org.libreblock.gui.rendering.entities.model.human

import java.util.Random

object StuckEntityLayer {
    val PARTS = arrayOf("head", "body", "left_arm", "right_arm", "left_leg", "right_leg")

    data class Placement(
        val partIndex: Int,
        val cubeIndex: Int,
        val mx: Float,
        val my: Float,
        val mz: Float,
    )

    fun placements(entityId: Int, count: Int, stinger: Boolean): List<Placement> {
        if (count <= 0) return emptyList()
        val random = Random(entityId.toLong())
        val result = ArrayList<Placement>(count)
        for (i in 0 until count) {
            val partIndex = random.nextInt(PARTS.size)
            val cubeIndex = random.nextInt(1)
            var mx = random.nextFloat()
            var my = random.nextFloat()
            var mz = random.nextFloat()
            if (stinger) {
                when (random.nextInt(3)) {
                    0 -> mx = if (mx > 0.5f) 1.0f else 0.5f
                    1 -> my = if (my > 0.5f) 1.0f else 0.5f
                    2 -> mz = if (mz > 0.5f) 1.0f else 0.5f
                }
            }
            result += Placement(partIndex, cubeIndex, mx, my, mz)
        }
        return result
    }
}
