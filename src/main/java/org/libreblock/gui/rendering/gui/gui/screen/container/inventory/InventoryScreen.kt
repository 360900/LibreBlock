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

package org.libreblock.gui.rendering.gui.gui.screen.container.inventory

import org.libreblock.data.container.types.PlayerInventory
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.Atlas.Companion.get
import org.libreblock.gui.rendering.gui.gui.screen.container.BackgroundedContainerScreen
import org.libreblock.recipes.book.RecipeBookWidget

open class InventoryScreen(
    guiRenderer: GUIRenderer,
    container: PlayerInventory,
) : BackgroundedContainerScreen<PlayerInventory>(
    guiRenderer,
    container,
    guiRenderer.atlas[ATLAS]["container"],
) {
    override val recipeBookAnchor get() = RecipeBookWidget.ToggleAnchor.INVENTORY
    override val largeResultGhost get() = false

    companion object {
        val ATLAS = minecraft("container/inventory")
    }
}
