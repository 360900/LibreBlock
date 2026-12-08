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

package org.libreblock.data.registries.blocks.base

/** Ordered state rules: the first one whose properties all match wins. */
class StateRules<T>(private val rules: List<Pair<Map<String, String>, T>>, private val default: T) {

    operator fun get(properties: Map<String, String>): T {
        for ((condition, value) in rules) {
            if (condition.all { (key, value) -> properties[key] == value }) return value
        }
        return default
    }

    companion object {
        fun <T> of(value: T) = StateRules(emptyList(), value)
    }
}
