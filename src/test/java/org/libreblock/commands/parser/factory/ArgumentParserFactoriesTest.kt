/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.commands.parser.factory

import org.junit.jupiter.api.Test
import org.libreblock.commands.parser.brigadier._int.IntParser
import org.libreblock.commands.parser.minecraft.range._float.FloatRangeParser
import org.libreblock.commands.parser.minecraft.range._int.IntRangeParser
import org.libreblock.data.registries.identified.Namespaces.minecraft
import kotlin.test.assertEquals

class ArgumentParserFactoriesTest {

    @Test
    fun `26_4 parser names`() {
        assertEquals(IntParser, ArgumentParserFactories[minecraft("integer")])
        assertEquals(IntRangeParser, ArgumentParserFactories[minecraft("int_range")])
        assertEquals(FloatRangeParser, ArgumentParserFactories[minecraft("float_range")])
    }
}
