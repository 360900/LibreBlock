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

package org.libreblock.data.registries.effects.attributes.integrated

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.effects.attributes.AttributeOperations
import org.libreblock.data.registries.effects.attributes.AttributeType
import org.libreblock.data.registries.effects.attributes.container.AttributeModifier

class IntegratedAttribute(
    val attribute: AttributeType,
    name: String,
    id: ResourceLocation,
    amount: Double,
    operation: AttributeOperations,
) {
    val modifier = AttributeModifier(name, id, amount, operation)

}
