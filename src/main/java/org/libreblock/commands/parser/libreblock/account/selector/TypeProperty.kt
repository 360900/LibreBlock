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

package org.libreblock.commands.parser.libreblock.account.selector

import org.libreblock.commands.errors.ExpectedArgumentError
import org.libreblock.commands.parser.selector.TargetProperty
import org.libreblock.commands.parser.selector.TargetPropertyFactory
import org.libreblock.commands.util.CommandReader
import org.libreblock.data.accounts.Account
import org.libreblock.data.registries.identified.ResourceLocation

class TypeProperty(
    val type: ResourceLocation,
) : TargetProperty<Account> {

    override fun passes(value: Account): Boolean {
        return value.type == type
    }

    companion object : TargetPropertyFactory<Account> {
        override val name: String = "type"

        override fun read(reader: CommandReader): TypeProperty {
            return TypeProperty(reader.readResourceLocation() ?: throw ExpectedArgumentError(reader))
        }
    }
}
