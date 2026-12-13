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

package org.libreblock.gui.rendering.font.types.factory

import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.types.FontType


interface FontTypeFactory<T : FontType> : Identified {

    /** Throws a [FontCodecException] if the definition is invalid */
    fun validate(data: JsonObject) = Unit

    fun build(context: RenderContext, manager: FontManager, data: JsonObject): T

    /** The assets [build] reads besides the definition */
    fun files(data: JsonObject): Collection<ResourceLocation> = emptyList()
}
