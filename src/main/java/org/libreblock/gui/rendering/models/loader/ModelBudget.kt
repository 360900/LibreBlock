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

package org.libreblock.gui.rendering.models.loader

import com.sun.management.HotSpotDiagnosticMXBean
import org.libreblock.assets.pack.PackMemoryError
import org.libreblock.gui.rendering.models.block.element.ModelElement
import org.libreblock.gui.rendering.models.block.element.PackedElements
import org.libreblock.gui.rendering.models.block.state.baked.SoftValue
import java.lang.management.ManagementFactory

/** Stops loading models while the rest of the client still has memory: an exhausted heap fails any thread, not just the load. */
class ModelBudget(private val reserve: Long = Runtime.getRuntime().maxMemory() / RESERVE, private val release: () -> Unit = { SoftValue.release() }, private val free: () -> Long? = ::freeMemory) {
    private var used = 0L
    private var limit = 0L
    private var released = false

    fun add(elements: List<ModelElement>) = add((elements as? PackedElements)?.bytes ?: elements.sumOf { ELEMENT + it.faces.size * FACE })

    @Synchronized
    fun add(bytes: Long) {
        used += bytes
        if (used < UNCHECKED) return
        if (limit == 0L) limit = limit()
        if (used > limit && !released) {
            // the geometry of drawn models is made again when it is needed, so it does not count
            released = true
            release()
            limit = limit()
        }
        if (used > limit) throw PackMemoryError("The models of the selected packs do not fit into the memory: ${used shr 20} MiB so far")
    }

    private fun limit() = free()?.let { used + it - reserve } ?: Long.MAX_VALUE

    companion object {
        private const val ELEMENT = 270L
        private const val FACE = 64L

        /** The part of the heap that stays free */
        private const val RESERVE = 8

        /** Models smaller than this always load */
        const val UNCHECKED = 128L shl 20

        /** What is left of the heap once the garbage is gone; null if that can not be told */
        private fun freeMemory(): Long? {
            val explicit = runCatching { ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean::class.java).getVMOption("DisableExplicitGC").value != "true" }.getOrDefault(false)
            if (!explicit) return null
            System.gc()
            return Runtime.getRuntime().let { it.maxMemory() - it.totalMemory() + it.freeMemory() }
        }
    }
}
