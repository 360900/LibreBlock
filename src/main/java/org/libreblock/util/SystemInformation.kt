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

package org.libreblock.util

import de.bixilon.kutil.string.WhitespaceUtil.removeMultipleWhitespaces
import de.bixilon.kutil.unit.Bytes.Companion.bytes
import oshi.SystemInfo
import java.util.concurrent.CompletableFuture

@Deprecated(message = "Will be refactored")
object SystemInformation {
    private class Details {
        val hardware = SystemInfo().hardware
        val memory = hardware.memory.total.bytes
        val os = SystemInfo().operatingSystem.let { "${System.getProperty("os.name")}: ${it.family} ${it.bitness}bit" }
        val processor = "${Runtime.getRuntime().availableProcessors()}x ${hardware.processor.processorIdentifier.name.removeMultipleWhitespaces()}"
    }

    /** Reading them can take seconds. */
    private val details = CompletableFuture.supplyAsync({ Details() }) { Thread(it, "System information").apply { isDaemon = true }.start() }

    val HARDWARE_SYSTEM_INFO get() = details.join().hardware
    val SYSTEM_MEMORY get() = details.join().memory
    val OS_TEXT get() = details.join().os
    val PROCESSOR_TEXT get() = details.join().processor

    /** For the render thread: null until known, or when reading failed. */
    val LOADED_PROCESSOR_TEXT get() = if (details.isDone && !details.isCompletedExceptionally) details.join().processor else null
}
