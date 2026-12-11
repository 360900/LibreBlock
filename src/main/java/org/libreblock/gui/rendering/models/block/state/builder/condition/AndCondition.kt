/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.models.block.state.builder.condition

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.registries.blocks.properties.BlockProperty
import org.libreblock.data.registries.blocks.types.Block

class AndCondition(
    val conditions: List<BuilderCondition>,
) : BuilderCondition {

    override fun matches(properties: Map<BlockProperty<*>, Any>): Boolean {
        for (condition in conditions) {
            if (!condition.matches(properties)) return false
        }
        return true
    }

    override fun toString() = conditions.joinToString(" && ")

    companion object {
        const val KEY = "AND"

        fun deserialize(block: Block, data: Map<String, Any>): BuilderCondition {
            if (data.size == 1) {
                data[KEY]?.let { return AndCondition(it.unsafeCast<List<Map<String, Any>>>().map { entry -> deserialize(block, entry) }) }
                data[OrCondition.KEY]?.let { return OrCondition(it.unsafeCast<List<Map<String, Any>>>().map { entry -> deserialize(block, entry) }) }
            }

            return PropertyCondition.deserialize(block, data)
        }
    }
}
