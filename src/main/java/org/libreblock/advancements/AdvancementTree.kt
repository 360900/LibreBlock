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

package org.libreblock.advancements

import org.libreblock.data.registries.identified.ResourceLocation

class AdvancementNode(
    val id: ResourceLocation,
    val advancement: Advancement,
    val parent: AdvancementNode?,
) {
    val children: MutableList<AdvancementNode> = mutableListOf()
    var x = 0.0f
    var y = 0.0f

    val root: AdvancementNode get() = parent?.root ?: this

    override fun toString() = id.toString()
}

/** The advancement tree in insertion order (spec ui/advancements-stats statements 2b to 2d). */
class AdvancementTree {
    val nodes: MutableMap<ResourceLocation, AdvancementNode> = LinkedHashMap()

    val roots get() = nodes.values.filter { it.parent == null }

    operator fun get(id: ResourceLocation) = nodes[id]

    fun clear() = nodes.clear()

    fun remove(ids: Collection<ResourceLocation>) {
        for (id in ids) {
            val node = nodes[id] ?: continue
            node.parent?.children?.remove(node)
            removeRecursive(node)
        }
    }

    private fun removeRecursive(node: AdvancementNode) {
        for (child in node.children) removeRecursive(child)
        nodes.remove(node.id)
    }

    fun add(entries: List<Pair<ResourceLocation, Advancement>>) {
        val remaining = entries.toMutableList()
        while (remaining.isNotEmpty()) {
            var inserted = false
            val iterator = remaining.iterator()
            while (iterator.hasNext()) {
                val (id, advancement) = iterator.next()
                val parentId = advancement.parent
                val parent = if (parentId == null) null else nodes[parentId] ?: continue
                insert(AdvancementNode(id, advancement, parent))
                iterator.remove()
                inserted = true
            }
            if (!inserted) break
        }
        for ((id, advancement) in entries) {
            val node = nodes[id] ?: continue
            node.x = advancement.position.x
            node.y = advancement.position.y
        }
    }

    /** A replaced node stays linked to its parent and children, which leave the tree with that parent. */
    private fun insert(node: AdvancementNode) {
        nodes[node.id] = node
        node.parent?.children?.add(node)
    }
}
