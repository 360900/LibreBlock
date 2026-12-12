/*
 * LibreBlock
 * Copyright (C) 2020-2022 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.advancements

/** Progress reconciled against an advancement's requirements (spec ui/advancements-stats statements 2e and 3); a criterion is obtained when it has a timestamp. */
class AdvancementProgress(
    val requirements: List<List<String>>,
    val criteria: Map<String, Long?>,
) {
    val groups get() = requirements.size
    val obtained = requirements.count { group -> group.any { criteria[it] != null } }
    val done = requirements.isNotEmpty() && obtained == requirements.size
    val fraction = if (criteria.isEmpty()) 0.0f else obtained.toFloat() / requirements.size.toFloat()

    /** Arguments of `advancements.progress` (obtained groups, total groups), or null when no progress text shows. */
    val text: Pair<Int, Int>? = if (criteria.isEmpty() || requirements.size <= 1) null else Pair(obtained, requirements.size)

    companion object {

        fun reconcile(requirements: List<List<String>>, incoming: Map<String, Long?>): AdvancementProgress {
            val criteria = LinkedHashMap<String, Long?>()
            for ((name, time) in incoming) {
                if (requirements.any { name in it }) criteria[name] = time
            }
            for (group in requirements) {
                for (name in group) if (name !in criteria) criteria[name] = null
            }
            return AdvancementProgress(requirements, criteria)
        }
    }
}
