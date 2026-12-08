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

package org.libreblock.gui.rendering.models.loader.legacy

import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.models.block.BlockModelPrototype
import org.libreblock.gui.rendering.models.loader.BlockLoader
import org.libreblock.gui.rendering.models.loader.BlockLoader.Companion.blockState
import org.libreblock.protocol.versions.Version

interface CustomModel {

    fun loadModel(loader: BlockLoader, version: Version): BlockModelPrototype? {
        val name = getModelName(version)?.blockState() ?: return null
        return loader.loadState(this.unsafeCast(), name)
    }

    fun getModelName(version: Version) = modelName
    val modelName: ResourceLocation? get() = this.nullCast<Identified>()?.identifier
}
