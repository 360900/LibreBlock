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

package org.libreblock.data.registries.registries.synced

import org.libreblock.client.crash.CrashReportSection
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation

/** Registries that can not be loaded; [title] and [sections] belong to its disconnect report. */
class RegistryLoadException(val title: String, message: String, val sections: List<CrashReportSection>) : RuntimeException(message)

/** The failures of one registry load, by registry and entry. */
class RegistryLoadErrors {
    private val errors = ArrayList<Triple<ResourceLocation, ResourceLocation, String>>()
    val empty get() = errors.isEmpty()

    fun entry(registry: ResourceLocation, entry: ResourceLocation, message: String) {
        errors += Triple(registry, entry, message)
    }

    fun registry(registry: ResourceLocation, message: String) = entry(ROOT, registry, message)

    fun check(received: () -> CrashReportSection) {
        if (empty) return
        val info = CrashReportSection("Loading info")
        info["Errors"] = errors.sortedWith(compareBy(ID, Triple<ResourceLocation, ResourceLocation, String>::first).thenBy(ID) { it.second }).lines { (registry, entry, message) -> "$registry/$entry: $message" }
        throw RegistryLoadException("Registry Loading", "Failed to load registries due to errors", listOf(info, received()))
    }

    companion object {
        private val ROOT = minecraft("root")
        val ID = compareBy<ResourceLocation>({ it.path }, { it.namespace })

        fun <T> Iterable<T>.lines(text: (T) -> String) = joinToString("") { "\n\t\t${text(it)}" }
    }
}
