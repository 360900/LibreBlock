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

package de.bixilon.kutil.file

import de.bixilon.kutil.exception.ExceptionUtil.catchAll
import de.bixilon.kutil.stream.InputStreamUtil.readAsString
import de.bixilon.kutil.string.StringUtil
import java.io.*
import java.nio.charset.Charset
import java.nio.file.Files
import java.nio.file.StandardCopyOption

object FileUtil {
    val LINE_SEPARATOR = System.lineSeparator() ?: "\n"


    fun writeAtomic(destination: File, writer: (OutputStream) -> Unit) {
        destination.mkdirParent()

        val temp = File("${destination.path}.tmp")
        if (temp.exists() && !temp.delete()) {
            throw IOException("Could not delete temporary file $temp!")
        }
        try {
            FileOutputStream(temp).use { writer.invoke(it) }
            Files.move(temp.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } catch (error: Throwable) {
            catchAll { temp.delete() }
            throw error
        }
    }

    fun writeAtomic(destination: File, stream: InputStream) = writeAtomic(destination) { stream.copyTo(it) }
    fun writeAtomic(destination: File, content: ByteArray) = writeAtomic(destination) { it.write(content) }
    fun writeAtomic(destination: File, content: String) = writeAtomic(destination, content.toByteArray(Charsets.UTF_8))

    fun File.read(charset: Charset = StringUtil.DEFAULT_CHARSET): String {
        return FileInputStream(this).readAsString(charset)
    }

    fun File.mkdirParent(): Boolean {
        val parent = parentFile
        if (parent.exists()) {
            return false
        }
        parent.mkdirs()
        return true
    }

    operator fun File.div(file: String) = this.resolve(file)
    operator fun File.div(file: File) = this.resolve(file)
}
