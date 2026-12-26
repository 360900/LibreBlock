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

package org.libreblock.data.container.creative

import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.PlayerInventory
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.gui.gui.screen.container.CreativeIcons
import org.libreblock.modding.event.events.LanguageChangeEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask

/** The creative inventory state of a session: content cache, search index and slot sync (ui/creative-inventory). */
class CreativeInventory(val player: LocalPlayerEntity) {
    private class Ahead(val parameters: CreativeParameters) {
        val build = FutureTask { CreativeContents(parameters) }

        fun matches(parameters: CreativeParameters) = this.parameters.tags === parameters.tags && parameters.matches(this.parameters)
    }

    /** The contents the next [update] needs, built in the background */
    @Volatile
    private var ahead: Ahead? = null

    @Volatile
    var contents: CreativeContents? = null
        private set
    val search = CreativeSearch()
    val sync = CreativeInventorySync(player)

    private val languageListener = player.session.events.listen<LanguageChangeEvent> { search.reload(it.session) }

    val infiniteMaterials get() = player.abilities.infiniteMaterials

    /** Rule 5: the option is the value sampled when the screen was constructed. */
    fun hasPermissions(operatorItemsTab: Boolean) = infiniteMaterials && player.permissionLevel >= GAMEMASTER && operatorItemsTab

    fun parameters(operatorItemsTab: Boolean): CreativeParameters {
        val session = player.session
        return CreativeParameters(session.features, hasPermissions(operatorItemsTab), session.registries, session.tags, session.connection.serverProtocol)
    }

    /** Rule 11: rebuilds every tab when the parameters changed; true when it did. */
    fun update(operatorItemsTab: Boolean): Boolean {
        val parameters = parameters(operatorItemsTab)
        if (parameters.matches(contents?.parameters)) return false
        val contents = build(parameters)
        this.contents = contents
        ahead = null
        contents.error?.let { player.session.world.failLookup(it) }
        search.rebuildLater(contents[CreativeTabs.SEARCH].items, player.session)
        return true
    }

    private fun build(parameters: CreativeParameters): CreativeContents {
        val build = ahead?.takeIf { it.matches(parameters) }?.build ?: return CreativeContents(parameters)
        build.run() // no worker took it yet
        try {
            return build.get()
        } catch (error: ExecutionException) {
            throw error.cause ?: error
        }
    }

    /** Builds the tabs and draws their first icons before the screen opens for the first time: that takes longer than a frame. */
    fun prepare(operatorItemsTab: Boolean) {
        if (!infiniteMaterials) return
        val parameters = parameters(operatorItemsTab)
        if (parameters.matches(contents?.parameters) || ahead?.matches(parameters) == true) return
        val ahead = Ahead(parameters)
        this.ahead = ahead
        DefaultThreadPool += ThreadPoolRunnable(forcePool = true) {
            ahead.build.run()
            if (this.ahead !== ahead) return@ThreadPoolRunnable
            val contents = try { ahead.build.get() } catch (_: ExecutionException) { return@ThreadPoolRunnable } // the screen reports it
            CreativeIcons.prepare(player.session, contents)
        }
    }

    fun tick() {
        sync.tick()
        if (player.session.world.loaded) prepare(player.session.profiles.controls.interaction.operatorItemsTab)
    }

    /** Rule 43: hotbar h in row h; an empty hotbar shows the placeholder at entry 9h + h. */
    fun hotbarEntries(hotbars: SavedHotbars, saveKey: String, hotbarKeys: List<String>): List<ItemStack?> {
        val rows = hotbars.rows(player.session.registries)
        val entries = ArrayList<ItemStack?>(SavedHotbars.HOTBARS * SavedHotbars.SLOTS)
        for (index in 0 until SavedHotbars.HOTBARS) {
            val row = rows.getOrNull(index)
            if (row != null) {
                entries += row.map { enabled(it) }
                continue
            }
            for (slot in 0 until SavedHotbars.SLOTS) entries += if (slot == index) placeholder(saveKey, hotbarKeys[index]) else null
        }
        return entries
    }

    private fun enabled(stack: ItemStack?) = stack?.takeIf { ItemRules.enabled(player.session, it) }

    fun placeholder(saveKey: String, hotbarKey: String): ItemStack? {
        val paper = player.session.registries.item[PAPER] ?: return null
        return ItemStack(paper, components = ItemComponents(mapOf(
            CREATIVE_SLOT_LOCK to Unit,
            ITEM_NAME to linkedMapOf("translate" to HOTBAR_INFO, "with" to listOf(saveKey, hotbarKey)),
        )))
    }

    /** Rule 45. */
    fun saveHotbar(index: Int, hotbars: SavedHotbars): Boolean {
        val inventory = player.items.inventory
        return hotbars.set(index, List(SavedHotbars.SLOTS) { inventory.getHotbarSlot(it) }, player.session.registries)
    }

    /** Rule 46. */
    fun loadHotbar(index: Int, hotbars: SavedHotbars) {
        val inventory = player.items.inventory
        val stacks = hotbars.getOrNull(index, player.session.registries)?.map { enabled(it) } ?: return
        for (slot in 0 until SavedHotbars.SLOTS) inventory.setHotbarSlot(slot, stacks[slot])
        for (slot in 0 until SavedHotbars.SLOTS) sync.send(PlayerInventory.HOTBAR_OFFSET + slot, stacks[slot])
        sync.broadcast()
    }

    /** Rule 37: the tag tree rebuilds from the current search contents. */
    fun onTags() {
        search.rebuildTags(player.session)
    }

    /** Another player took over: the session's events must not hold this one and the world around it. */
    fun unload() {
        player.session.events.unregister(languageListener)
    }

    companion object {
        const val GAMEMASTER = 2
        const val HOTBAR_INFO = "inventory.hotbarInfo"
        const val HOTBAR_SAVED = "inventory.hotbarSaved"
        private val PAPER = minecraft("paper")
        val CREATIVE_SLOT_LOCK = minecraft("creative_slot_lock")
        private val ITEM_NAME = minecraft("item_name")

        /** The selected tab, kept for the whole client run (rule 2). */
        var selected = CreativeTabs.DEFAULT

        /** Rule 2: on init, a selected tab that is not shown falls back to building blocks. */
        fun init(contents: CreativeContents): CreativeTabs {
            if (!contents.isShown(selected)) selected = CreativeTabs.DEFAULT
            return selected
        }
    }
}
