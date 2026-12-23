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

/** Tabs and the active tab of an open advancements screen (spec ui/advancements-stats statements 2a, 2f, 4, 7 and 9). */
class AdvancementTabs(
    private val advancements: ClientAdvancements,
    private val built: (List<AdvancementTab>) -> Unit = {},
) : ClientAdvancements.Listener {
    var tabs: List<AdvancementTab> = emptyList()
        private set
    var active: AdvancementTab? = null
        private set
    private var scrolling = false

    fun open() = synchronized(advancements) {
        tabs = emptyList()
        active = null
        scrolling = false
        advancements.register(this)
        val active = active
        if (active == null && tabs.isNotEmpty()) select(tabs.first()) else advancements.select(active?.root)
    }

    fun close() = advancements.unregister(this)

    fun select(tab: AdvancementTab) = synchronized(advancements) {
        active = tab
        advancements.select(tab.root)
    }

    fun drag(left: Boolean, dx: Double, dy: Double) = synchronized(advancements) {
        if (left && scrolling) active?.scroll(dx, dy)
        scrolling = left
    }

    fun release() = synchronized(advancements) { scrolling = false }

    fun cursor() = synchronized(advancements) { if (scrolling) active?.cursor else null }

    override fun onReset() {
        tabs = emptyList()
        active = null
    }

    override fun onRebuild() {
        val activeRoot = active?.root?.id
        val tabs = AdvancementTab.build(advancements.tree, tabs)
        for (tab in tabs) tab.checkBounds()
        built(tabs)
        this.tabs = tabs
        active = tabs.find { it.root.id == activeRoot }
        if (active == null && tabs.isNotEmpty()) select(tabs.first())
    }

    override fun onSelected(node: AdvancementNode?) {
        active = tabs.find { it.root.id == node?.id }
    }
}
