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
package org.libreblock.data.entities.entities.npc.villager.data

import org.libreblock.data.registries.entities.villagers.VillagerProfession
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.network.session.play.PlaySession

data class VillagerData(
    val type: ResourceLocation,
    val profession: VillagerProfession,
    val level: Int,
) {
    companion object {
        fun default(session: PlaySession): VillagerData? {
            val professions = session.registries.villagerProfession
            val profession = professions.getOrNull(professions.size.takeIf { it > 0 }?.let { kotlin.random.Random.nextInt(it) } ?: 0) ?: return null
            return VillagerData(minecraft("plains"), profession, 1)
        }
    }
}
