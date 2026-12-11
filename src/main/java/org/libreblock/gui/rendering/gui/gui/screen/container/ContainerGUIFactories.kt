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

package org.libreblock.gui.rendering.gui.gui.screen.container

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.container.Container
import org.libreblock.data.registries.factory.clazz.mapping.DefaultClassMappingFactory
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.container.enchanting.EnchantingContainerScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.generic.GenericContainerScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.processing.smelting.BlastFurnaceContainerScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.processing.smelting.FurnaceContainerScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.processing.smelting.SmokerContainerScreen

object ContainerGUIFactories : DefaultClassMappingFactory<ContainerGUIFactory<*, *>>(
    GenericContainerScreen,
    CraftingContainerScreen,
    CartographyContainerScreen,

    BlastFurnaceContainerScreen,
    FurnaceContainerScreen,
    SmokerContainerScreen,
    EnchantingContainerScreen,
) {

    fun build(guiRenderer: GUIRenderer, container: Container): ContainerScreen<*>? {
        val factory = this.forObject(container)?.unsafeCast<ContainerGUIFactory<ContainerScreen<Container>, Container>>() ?: return null
        return factory.build(guiRenderer, container)
    }
}
