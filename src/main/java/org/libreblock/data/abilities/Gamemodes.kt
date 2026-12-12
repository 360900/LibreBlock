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
package org.libreblock.data.abilities

import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum
import org.libreblock.data.entities.entities.player.local.Abilities

enum class Gamemodes(
    val canBuild: Boolean,
    val canBreak: Boolean,
    val useTools: Boolean,
    val canInteract: InteractionAbilities,
    val survival: Boolean,
) {
    SURVIVAL(
        canBuild = true,
        canBreak = true,
        useTools = true,
        canInteract = InteractionAbilities.EVERYTHING,
        survival = true,
    ),
    CREATIVE(
        canBuild = true,
        canBreak = true,
        useTools = true,
        canInteract = InteractionAbilities.EVERYTHING,
        survival = false,
    ),
    ADVENTURE(
        canBuild = false,
        canBreak = false,
        useTools = false,
        canInteract = InteractionAbilities.ONLY_ENTITIES,
        survival = true,
    ),
    SPECTATOR(
        canBuild = false,
        canBreak = false,
        useTools = false,
        canInteract = InteractionAbilities.ONLY_ENTITIES,
        survival = false,
    ),
    ;

    /** The ability rewrite of other/gaps-7 statement 28; speeds are never touched and creative keeps flying. */
    fun rewrite(abilities: Abilities): Abilities = when (this) {
        SURVIVAL -> abilities.copy(allowFly = false, flying = false, infiniteMaterials = false, invulnerable = false, mayBuild = true)
        CREATIVE -> abilities.copy(allowFly = true, infiniteMaterials = true, invulnerable = true, mayBuild = true)
        ADVENTURE -> abilities.copy(allowFly = false, flying = false, infiniteMaterials = false, invulnerable = false, mayBuild = false)
        SPECTATOR -> abilities.copy(allowFly = true, flying = true, infiniteMaterials = false, invulnerable = true, mayBuild = false)
    }

    fun next(): Gamemodes {
        return VALUES.getOrNull(ordinal + 1) ?: VALUES[0]
    }

    companion object : ValuesEnum<Gamemodes> {
        override val VALUES: Array<Gamemodes> = values()
        override val NAME_MAP: Map<String, Gamemodes> = EnumUtil.getEnumValues(VALUES)
    }
}
