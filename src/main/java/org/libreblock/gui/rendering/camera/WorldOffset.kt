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

package org.libreblock.gui.rendering.camera

import de.bixilon.kutil.observer.DataObserver.Companion.observed
import org.libreblock.data.world.World
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.renderer.drawable.Drawable
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil.blockPosition

class WorldOffset(private val camera: Camera) : Drawable {
    var offset by observed(BlockPosition())
        private set

    override fun draw() {
        val blockPosition = camera.view.view.eyePosition.blockPosition.inner()

        val previous = offset / MAX_DISTANCE
        val maxOffset = (blockPosition + THRESHOLD) / MAX_DISTANCE
        val minOffset = (blockPosition - THRESHOLD) / MAX_DISTANCE
        if (maxOffset == previous || minOffset == previous) {
            // we need to get away further
            // this makes the "border" not just 1 pixel wide, it is 256 blocks wide
            return
        }
        this.offset = (blockPosition / MAX_DISTANCE) * MAX_DISTANCE
        // Log.log(LogMessageType.OTHER, LogLevels.VERBOSE) { "Offset changed: $offset" }
    }


    /** Far enough inside the coordinate range for [THRESHOLD] to be added. */
    private fun BlockPosition.inner() = BlockPosition(
        x.coerceIn(BlockPosition.MIN_X + THRESHOLD, BlockPosition.MAX_X - THRESHOLD),
        y.coerceIn(BlockPosition.MIN_Y + THRESHOLD, BlockPosition.MAX_Y - THRESHOLD),
        z.coerceIn(BlockPosition.MIN_Z + THRESHOLD, BlockPosition.MAX_Z - THRESHOLD),
    )

    companion object {
        const val MAX_DISTANCE = (World.MAX_VIEW_DISTANCE / 2) * ChunkSize.SECTION_WIDTH_X // coordinates higher than that value are not allowed
        const val THRESHOLD = (World.MAX_VIEW_DISTANCE / 8) * ChunkSize.SECTION_WIDTH_X // only if value is lower that that value coordinates will be back offset
    }
}
