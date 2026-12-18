/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.client.crash

object GpuWarnings {
    data class Patterns(
        val renderer: List<Regex> = emptyList(),
        val version: List<Regex> = emptyList(),
        val vendor: List<Regex> = emptyList(),
    )

    val NONE = Patterns()

    fun evaluate(renderer: String, version: String, vendor: String, patterns: Patterns): String = buildString {
        for ((kind, text, list) in listOf(
            Triple("renderer", renderer, patterns.renderer),
            Triple("version", version, patterns.version),
            Triple("vendor", vendor, patterns.vendor),
        )) {
            val matches = list.flatMap { pattern -> pattern.findAll(text).map { it.value }.toList() }
            if (matches.isEmpty()) continue
            append(kind).append(": ").append(matches.joinToString(", "))
        }
    }
}
