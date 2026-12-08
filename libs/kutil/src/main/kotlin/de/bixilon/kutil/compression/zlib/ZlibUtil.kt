/*
 * KUtil
 * Copyright (C) 2021-2022 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package de.bixilon.kutil.compression.zlib

import de.bixilon.kutil.buffer.ByteBufferUtil.createBuffer
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import java.util.zip.Inflater

object ZlibUtil {

    fun ByteArray.decompress(size: Int = this.size, buffer: ByteArray = createBuffer()): ByteArray {
        val inflater = Inflater()
        inflater.setInput(this, 0, size)
        val stream = ByteArrayOutputStream(this.size)
        while (!inflater.finished()) {
            stream.write(buffer, 0, inflater.inflate(buffer))
        }
        stream.close()
        return stream.toByteArray()
    }

    fun ByteArray.decompress(output: ByteArray, size: Int = this.size, buffer: ByteArray = createBuffer()): Int {
        val inflater = Inflater()
        inflater.setInput(this, 0, size)
        var pointer = 0

        while (!inflater.finished()) {
            val length = inflater.inflate(buffer)
            System.arraycopy(buffer, 0, output, pointer, length)
            pointer += length
        }
        return pointer
    }


    fun ByteArray.compress(size: Int = this.size, buffer: ByteArray = createBuffer(this.size)): ByteArray {
        val deflater = Deflater()
        deflater.setInput(this, 0, size)
        deflater.finish()
        val stream = ByteArrayOutputStream(this.size)
        while (!deflater.finished()) {
            stream.write(buffer, 0, deflater.deflate(buffer))
        }
        stream.close()
        return stream.toByteArray()
    }
}
