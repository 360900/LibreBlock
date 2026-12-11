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

package org.libreblock.gui.rendering.system.base.texture.skin.vanilla

import org.libreblock.data.entities.entities.player.properties.textures.metadata.SkinModel
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import java.util.*

object DefaultSkins {
    val NAMES = arrayOf("alex", "ari", "efe", "kai", "makena", "noor", "steve", "sunny", "zuri")
    const val SIZE = 18
    const val NO_PROFILE = 6

    fun model(index: Int) = if (index < NAMES.size) SkinModel.SLIM else SkinModel.WIDE

    fun texture(index: Int): ResourceLocation = minecraft("textures/entity/player/${model(index).id}/${NAMES[index % NAMES.size]}.png")

    fun index(uuid: UUID): Int {
        val hilo = uuid.mostSignificantBits xor uuid.leastSignificantBits
        val hash = (hilo shr 32).toInt() xor hilo.toInt()
        return Math.floorMod(hash, SIZE)
    }
}
