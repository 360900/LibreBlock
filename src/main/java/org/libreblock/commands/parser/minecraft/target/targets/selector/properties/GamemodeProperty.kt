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

package org.libreblock.commands.parser.minecraft.target.targets.selector.properties

import org.libreblock.commands.errors.ExpectedArgumentError
import org.libreblock.commands.parser.minecraft.target.targets.selector.EntitySelectorProperties
import org.libreblock.commands.parser.libreblock.enums.EnumParser
import org.libreblock.commands.util.CommandReader
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.player.PlayerEntity

data class GamemodeProperty(
    val gamemode: Gamemodes,
    val negated: Boolean,
) : EntityTargetProperty {

    override fun passes(properties: EntitySelectorProperties, entity: Entity): Boolean {
        if (entity !is PlayerEntity) {
            return false
        }
        if (negated) {
            return entity.gamemode != gamemode
        }
        return entity.gamemode == gamemode
    }


    companion object : EntityTargetPropertyFactory<GamemodeProperty> {
        override val name: String = "gamemode"
        private val parser = EnumParser(Gamemodes)

        override fun read(reader: CommandReader): GamemodeProperty {
            val (gamemode, negated) = reader.readNegateable { parser.parse(reader) } ?: throw ExpectedArgumentError(reader)
            return GamemodeProperty(gamemode, negated)
        }
    }
}
