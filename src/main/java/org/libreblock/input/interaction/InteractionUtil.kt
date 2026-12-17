/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.input.interaction

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.properties.riding.InputSteerable
import org.libreblock.data.registries.FeatureFlags
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

object InteractionUtil {
    private val ITEM_REGISTRY = minecraft("item")

    /** An empty hand is always enabled. */
    fun PlaySession.enabled(stack: ItemStack?) = stack == null || FeatureFlags.visible(ITEM_REGISTRY, stack.item.identifier, features)

    /** Steering a boat keeps the hands busy (physics/vehicles 12). */
    fun LocalPlayerEntity.canInteract(): Boolean {
        return !handsBusy && (attachment.vehicle !is InputSteerable || input.isEmpty())
    }
}
