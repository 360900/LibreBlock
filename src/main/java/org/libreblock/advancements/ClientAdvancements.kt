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
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.packets.c2s.play.advancement.tab.AdvancementOpenTabC2SP

/**
 * The play connection's advancement state (spec ui/advancements-stats statements 1 to 5).
 * Calls are synchronized on this object; the advancements screen draws under the same lock.
 */
class ClientAdvancements(private val send: (PlayC2SPacket) -> Unit) {
    val tree = AdvancementTree()
    val progress: MutableMap<ResourceLocation, AdvancementProgress> = HashMap()
    var selected: AdvancementNode? = null
        private set
    var listener: Listener? = null
        private set
    var toasts: ((AdvancementNode) -> Unit)? = null
    var completed: ((AdvancementNode) -> Unit)? = null

    @Synchronized
    fun reset() {
        tree.clear()
        progress.clear()
        selected = null
    }

    @Synchronized
    fun update(reset: Boolean, added: List<Pair<ResourceLocation, Advancement>>, removed: Set<ResourceLocation>, progress: Map<ResourceLocation, Map<String, Long?>>, show: Boolean) {
        if (reset) {
            tree.clear()
            this.progress.clear()
            listener?.onReset()
        }
        tree.remove(removed)
        tree.add(added)
        for ((id, incoming) in progress) {
            val node = tree[id] ?: continue
            val reconciled = AdvancementProgress.reconcile(node.advancement.requirements, incoming)
            this.progress[id] = reconciled
            if (reset || !reconciled.done) continue
            completed?.invoke(node)
            val display = node.advancement.display ?: continue
            if (show && display.toast) toasts?.invoke(node)
        }
        for (tab in AdvancementTab.build(tree, emptyList())) tab.checkBounds()
        listener?.onRebuild()
    }

    @Synchronized
    fun selectFromServer(id: ResourceLocation?) {
        val node = id?.let { tree[it] }
        if (node === selected) return
        selected = node
        listener?.onSelected(node)
    }

    /** Selects a tab on the client and tells the server (statement 5). */
    @Synchronized
    fun select(node: AdvancementNode?) {
        if (node != null) send(AdvancementOpenTabC2SP(node.id))
        if (node === selected) return
        selected = node
        listener?.onSelected(node)
    }

    @Synchronized
    fun register(listener: Listener) {
        this.listener = listener
        listener.onRebuild()
        listener.onSelected(selected)
    }

    @Synchronized
    fun unregister(listener: Listener) {
        if (this.listener === listener) this.listener = null
    }

    interface Listener {
        fun onReset()
        fun onRebuild()
        fun onSelected(node: AdvancementNode?)
    }
}
