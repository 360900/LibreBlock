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

package org.libreblock.gui.eros.card

import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.eros.util.JavaFXUtil
import javafx.scene.control.ListCell

interface CardFactory<T : ListCell<*>> {
    val LAYOUT: ResourceLocation

    fun build(): T {
        val loader = JavaFXUtil.createLoader()

        loader.load<Any>(IntegratedAssets.DEFAULT[LAYOUT])

        return loader.getController()
    }
}
