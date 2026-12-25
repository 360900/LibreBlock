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

package org.libreblock.gui.rendering.textures.atlas

import com.sun.management.HotSpotDiagnosticMXBean
import org.libreblock.assets.pack.PackMemoryError
import java.lang.management.BufferPoolMXBean
import java.lang.management.ManagementFactory

/**
 * Stops loading images while the other threads still have direct memory.
 * Once it gets short, [release] gives up the images that are loaded again anyway. Nothing more is loaded once the images are [dropped].
 */
class TextureMemory(
    private val limit: Long = LIMIT - LIMIT / RESERVE,
    private val used: () -> Long = ::usedMemory,
    private val collect: () -> Unit = ::collectGarbage,
    private val dropped: () -> Boolean = { false },
    private val release: () -> Unit = {},
) {
    private var released = false

    /** Has to be called before [bytes] are allocated */
    fun require(bytes: Long) {
        if (dropped()) throw PackMemoryError("The textures were given up for others")
        if (fits(bytes)) return
        makeRoom(bytes)
    }

    fun require(width: Int, height: Int) = require(width.toLong() * height * BYTES)

    private fun fits(bytes: Long) = used() + bytes <= limit

    @Synchronized
    private fun makeRoom(bytes: Long) {
        if (fits(bytes)) return // another thread made some
        if (!released) {
            released = true
            release()
        }
        collect()
        if (fits(bytes)) return
        throw PackMemoryError("The textures of the selected packs do not fit into the memory: ${used() shr 20} of ${limit shr 20} MiB used")
    }

    companion object {
        private const val BYTES = 4

        /** The part of the direct memory that stays free */
        private const val RESERVE = 8

        private const val COLLECT_TIME = 500L
        private const val COLLECT_STEP = 10L

        private val DIAGNOSTICS: HotSpotDiagnosticMXBean? = runCatching { ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean::class.java) }.getOrNull()
        private val POOL: BufferPoolMXBean? = ManagementFactory.getPlatformMXBeans(BufferPoolMXBean::class.java).find { it.name == "direct" }
        private val LIMIT = option("MaxDirectMemorySize")?.toLongOrNull()?.takeIf { it > 0 } ?: Runtime.getRuntime().maxMemory()

        private fun option(name: String) = runCatching { DIAGNOSTICS?.getVMOption(name)?.value }.getOrNull()

        private fun usedMemory() = POOL?.memoryUsed ?: 0L

        /** The memory of dropped buffers is freed by another thread shortly after the collection */
        private fun collectGarbage() {
            System.gc()
            val end = System.nanoTime() + COLLECT_TIME * 1_000_000
            val first = usedMemory()
            var last = first
            while (System.nanoTime() < end) {
                Thread.sleep(COLLECT_STEP)
                val now = usedMemory()
                if (now == last && now < first) return
                last = now
            }
        }
    }
}
