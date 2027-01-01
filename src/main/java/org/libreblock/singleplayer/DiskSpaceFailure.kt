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

package org.libreblock.singleplayer

import com.sun.jna.LastErrorException
import com.sun.jna.NativeLibrary
import com.sun.jna.Platform
import com.sun.jna.platform.win32.Kernel32Util
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.file.FileSystemException

internal object DiskSpaceFailure {
    private const val ENOSPC = 28
    private const val EDQUOT_LINUX = 122
    private const val EDQUOT_MAC = 69
    private const val ERROR_HANDLE_DISK_FULL = 39
    private const val ERROR_DISK_FULL = 112
    private const val ERROR_DISK_QUOTA_EXCEEDED = 1295
    private val codes = when {
        Platform.isWindows() -> setOf(ERROR_HANDLE_DISK_FULL, ERROR_DISK_FULL, ERROR_DISK_QUOTA_EXCEEDED)
        Platform.isMac() -> setOf(ENOSPC, EDQUOT_MAC)
        else -> setOf(ENOSPC, EDQUOT_LINUX)
    }
    private val io = Regex(
        """^(?:\[server] )?(?:\[[^]]+] \[[^]]+/(?:WARN|ERROR|FATAL)]: )?\s*""" +
            """(?:Caused by: |Exception in thread "[^"]+" )?""" +
            """(java\.io\.IOException|java\.io\.FileNotFoundException|java\.nio\.file\.FileSystemException): (.+)$""",
    )

    // Both the JDK and the server log can lose the numeric code. Get its wording from the operating system.
    internal val reasons: Set<String> by lazy {
        codes.mapNotNullTo(linkedSetOf()) { code ->
            nativeReason {
                if (Platform.isWindows()) Kernel32Util.formatMessage(code)
                else NativeLibrary.getInstance(Platform.C_LIBRARY_NAME).getFunction("strerror").invokeString(arrayOf(code), false)
            }
        }
    }

    private fun nativeReason(read: () -> String?): String? = try {
        read()?.trim()?.removeSuffix(".")?.takeIf(String::isNotEmpty)
    } catch (_: RuntimeException) {
        null
    } catch (_: LinkageError) {
        null
    }

    fun causedBy(error: Throwable): Boolean = generateSequence(error) { it.cause }.any {
        when (it) {
            is SingleplayerDiskSpaceException -> true
            is LastErrorException -> it.errorCode in codes
            is FileSystemException -> reason(it.reason)
            is FileNotFoundException -> fileNotFound(it.message)
            is IOException -> reason(it.message)
            else -> false
        }
    }

    fun inLog(line: String): Boolean {
        val (_, type, detail) = io.matchEntire(line)?.groupValues ?: return false
        return when (type) {
            "java.nio.file.FileSystemException" -> reason(detail.substringAfterLast(": "))
            "java.io.FileNotFoundException" -> fileNotFound(detail)
            else -> reason(detail)
        }
    }

    private fun fileNotFound(message: String?) = message != null && message.endsWith(")") && reason(message.substringAfterLast(" (", "").dropLast(1))
    private fun reason(text: String?) = text?.trim()?.removeSuffix(".") in reasons
}
