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

package org.libreblock.gui.rendering.font.loader

import de.bixilon.kutil.array.ArrayUtil.trim
import de.bixilon.kutil.concurrent.worker.unconditional.UnconditionalWorker
import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.factory.FontTypes
import org.libreblock.gui.rendering.font.types.font.Font
import org.libreblock.util.KUtil.toResourceLocation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.libreblock.util.nbt.tag.NBTUtil.listCast

object FontLoader {


    fun load(context: RenderContext, manager: FontManager, fontIndex: ResourceLocation, latch: AbstractLatch?): Font? {
        val fontIndex = context.environment.assets.getOrNull(fontIndex)?.readJsonObject() ?: return null

        val providersRaw = fontIndex["providers"].listCast<Map<String, Any>>()!!
        val providers: Array<FontType?> = arrayOfNulls(providersRaw.size)

        var error: Throwable? = null
        val worker = UnconditionalWorker { error = it }
        for ((index, provider) in providersRaw.withIndex()) {
            val type = provider["type"].toResourceLocation()
            worker += add@{
                val factory = FontTypes[type]
                if (factory == null) {
                    Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Unknown font provider: $type" }
                    return@add
                }
                providers[index] = factory.build(context, manager, provider)
            }
        }
        worker.work(latch)

        error?.let { throw it }

        val trimmed = providers.trim()
        if (trimmed.isEmpty()) return null

        return Font(trimmed)
    }
}
