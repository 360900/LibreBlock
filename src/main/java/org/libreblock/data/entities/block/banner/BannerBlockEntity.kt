/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.entities.block.banner

import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.JsonUtil.toJsonObject
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.BlockEntityFactory
import org.libreblock.data.entities.block.BlockEntityNbt.list
import org.libreblock.data.entities.block.BlockEntityNbt.map
import org.libreblock.data.entities.block.BlockEntityNbt.stringOrNull
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.synced.SyncedData
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.NbtComponents
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.banner.BannerBlockEntityRenderer
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.libreblock.util.math.SineTable
import kotlin.math.PI

class BannerBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state) {
    val patterns: MutableList<Layer> = mutableListOf()
    var customName: ChatComponent? = null

    /** A pattern layer; [pattern] is the pattern's asset id. */
    data class Layer(val pattern: String, val color: DyeColors, val holder: Any? = null)

    override fun read(nbt: JsonObject) {
        patterns.clear()
        customName = nbt["CustomName"]?.let {
            try {
                NbtComponents.of(it, session.languageView, session.registries)
            } catch (error: Exception) {
                Log.log(LogMessageType.OTHER, LogLevels.WARN) { "Can not read banner custom name: $error" }
                null
            }
        }
        val data = nbt.list("patterns") ?: return
        for (value in data) {
            val layer = value?.toJsonObject() ?: continue
            val holder = layer["pattern"]
            val pattern = SyncedData.bannerPatternAsset(session.registries, holder) ?: continue
            val color = DyeColors.NAME_MAP[layer.stringOrNull("color")?.lowercase()] ?: continue
            patterns += Layer(pattern, color, holder)
        }
    }

    override fun createRenderer(context: RenderContext): BlockEntityRenderer = BannerBlockEntityRenderer(this, context)

    fun sway(gameTime: Long, partial: Float): Float {
        val phi = ((7 * position.x + 9 * position.y + 13 * position.z + gameTime).mod(100) + partial) / 100.0f
        val twoPi = (2.0 * PI).toFloat()
        return (-0.0125f + 0.01f * SineTable.cos((twoPi * phi).toDouble())) * PI.toFloat()
    }

    companion object : BlockEntityFactory<BannerBlockEntity> {
        override val identifier = minecraft("banner")

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = BannerBlockEntity(session, position, state)
    }
}
