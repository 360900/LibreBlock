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

package org.libreblock.gui.rendering.sky.clouds

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.hash.HashUtil.murmur64
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.gui.rendering.sky.SkyRenderer
import org.libreblock.util.Backports.nextFloatPort
import java.util.*
import kotlin.math.abs

class CloudLayer(
    private val sky: SkyRenderer,
    val clouds: CloudRenderer,
    val index: Int,
    var height: IntRange,
) {
    private var position = ChunkPosition(-ChunkPosition.MAX_X, -ChunkPosition.MAX_Z)
    private val arrays: Array<CloudArray> = arrayOfNulls<CloudArray?>(3 * 3).unsafeCast()
    private var offset = 0.0f
    var movement = true
    private var day = -1L
    private var randomSpeed = 0.0f

    private fun fill(index: Int) {
        val offset = Vec2i((index % 3) - 1, (index / 3) - 1)
        arrays[index] = CloudArray(this, position.cloudPosition() + offset)
    }

    fun pushX(negative: Boolean) {
        for (row in 0..2) {
            val base = row * 3
            if (negative) {
                arrays[base].unload()
                arrays[base] = arrays[base + 1]
                arrays[base + 1] = arrays[base + 2]
                fill(base + 2)
            } else {
                arrays[base + 2].unload()
                arrays[base + 2] = arrays[base + 1]
                arrays[base + 1] = arrays[base]
                fill(base)
            }
        }
    }

    fun pushZ(negative: Boolean) {
        for (column in 0..2) {
            if (negative) {
                arrays[column].unload()
                arrays[column] = arrays[column + 3]
                arrays[column + 3] = arrays[column + 6]
                fill(column + 6)
            } else {
                arrays[column + 6].unload()
                arrays[column + 6] = arrays[column + 3]
                arrays[column + 3] = arrays[column]
                fill(column)
            }
        }
    }

    fun push(offset: Vec2i) {
        if (offset.x != 0) pushX(offset.x == 1)
        if (offset.y != 0) pushZ(offset.y == 1)
    }

    fun reset() {

    }

    private fun reset(cloudPosition: Vec2i) {
        for (array in arrays.unsafeCast<Array<CloudArray?>>()) {
            array?.unload()
        }
        for (x in -1..1) {
            for (z in -1..1) {
                arrays[(x + 1) + 3 * (z + 1)] = CloudArray(this, cloudPosition + Vec2i(x, z))
            }
        }
    }

    private fun ChunkPosition.cloudPosition(): Vec2i {
        return Vec2i(x shr 4, z shr 4)
    }

    private fun calculateCloudPosition(): ChunkPosition {
        val offset = this.offset.toInt()
        return clouds.session.player.physics.positionInfo.chunkPosition + ChunkPosition(offset / CloudArray.CLOUD_SIZE, offset / CloudArray.CLOUD_SIZE)
    }

    private fun updatePosition() {
        val position = calculateCloudPosition()
        if (position == this.position) {
            return
        }

        val cloudPosition = position.cloudPosition()
        val arrayDelta = cloudPosition - this.position.cloudPosition()


        this.position = position
        if (abs(arrayDelta.x) > 1 || abs(arrayDelta.y) > 1) {
            // major position change (e.g. teleport)
            reset(cloudPosition)
        } else {
            push(arrayDelta)
        }
    }

    fun prepareAsync() {
        val day = sky.time.day
        if (day != this.day) {
            this.day = day
            randomSpeed = Random(index.toLong().murmur64() * (sky.time.age + 1000L).murmur64()).nextFloatPort(0.0f, 0.1f)
        }
    }

    fun prepare() {
        updateOffset()
        updatePosition()
    }

    private fun getCloudSpeed(): Float {
        return randomSpeed + 0.03f
    }

    private fun updateOffset() {
        if (!movement) {
            return
        }
        var offset = this.offset
        offset += getCloudSpeed() * clouds.delta * 10
        if (offset > MAX_OFFSET) {
            offset -= MAX_OFFSET
        }
        this.offset = offset
    }

    fun draw() {
        if (movement) {
            clouds.shader.offset = offset
        }


        for (array in arrays) {
            array.draw()
        }
    }

    fun unload() {
        for (array in arrays.unsafeCast<Array<CloudArray?>>()) {
            array?.unload()
        }
    }

    companion object {
        private const val MAX_OFFSET = CloudMatrix.CLOUD_MATRIX_MASK * CloudArray.CLOUD_SIZE
    }
}
