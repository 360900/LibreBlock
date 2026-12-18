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

package org.libreblock.gui.rendering.gui.hud.elements.other

import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.PlayerSlots
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.tutorial.Tutorial
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.tags.MinecraftTagTypes

/** The tutorial's view of a session (other/gaps-6 statements 32, 34 to 37 and 41): the local player's game mode, inventory, statistics and the received tags. */
class TutorialHost(val session: PlaySession, private val toasts: ToastsElement) : Tutorial.Host {
    override val survival get() = session.player.localGamemode == Gamemodes.SURVIVAL
    override val hasPlayer get() = true

    override fun inventoryHas(itemTag: ResourceLocation): Boolean {
        val inventory = session.player.items.inventory
        return (0 until PlayerSlots.SIZE).any { slot -> inventory.getInventoryItem(slot)?.item?.let { itemIn(it, itemTag) } == true }
    }

    private fun counted(type: ResourceLocation, registry: ResourceLocation, tag: ResourceLocation): Boolean {
        val statistics = session.player.statistics ?: return false
        return session.tags[registry]?.get(tag)?.any { statistics[type, it] > 0 } == true
    }

    override fun mined(blockTag: ResourceLocation) = counted(MINED, MinecraftTagTypes.BLOCK, blockTag)
    override fun crafted(itemTag: ResourceLocation) = counted(CRAFTED, MinecraftTagTypes.ITEM, itemTag)
    override fun blockIn(block: Any, tag: ResourceLocation) = session.tags.isIn(MinecraftTagTypes.BLOCK, tag, block as? RegistryItem)
    override fun itemIn(item: Any, tag: ResourceLocation) = session.tags.isIn(MinecraftTagTypes.ITEM, tag, item as? RegistryItem)
    override fun show(toast: Tutorial.Toasts): Tutorial.Toast = toasts.tutorial(toast)

    companion object {
        private val MINED = minecraft("mined")
        private val CRAFTED = minecraft("crafted")

        /** The first-server trigger and the tutorial tick of an unpaused client tick, after the entity ticks and before the level tick. */
        fun tick(session: PlaySession) {
            val tutorial = Tutorial.instance
            val host = tutorial.host as? TutorialHost ?: return
            if (host.session !== session || !session.world.loaded) return
            host.toasts.firstServer(session)
            val input = session.player.input
            tutorial.input(input.forward || input.backward || input.left || input.right || input.jump)
            tutorial.tick()
        }

        /** The look event of every client tick with a level, paused or not, after picking. */
        fun look(session: PlaySession) {
            val tutorial = Tutorial.instance
            if ((tutorial.host as? TutorialHost)?.session !== session || !session.world.loaded) return
            tutorial.look((session.camera.target.target as? BlockTarget)?.state?.block)
        }
    }
}
