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

package org.libreblock.data.entities.block.sign

import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.JsonUtil.asJsonList
import de.bixilon.kutil.json.JsonUtil.toJsonObject
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.BlockEntityFactory
import org.libreblock.data.entities.block.BlockEntityNbt.boolean
import org.libreblock.data.entities.block.BlockEntityNbt.text
import org.libreblock.data.entities.block.BlockEntityNeighbours
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.EmptyComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.ProtocolVersions
import org.libreblock.protocol.via.ViaTranslation

class SignBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state) {
    val front = SignTextProperties()
    val back = SignTextProperties()
    var waxed = false
    var allowOpFeatures = false

    override fun read(nbt: JsonObject) {
        allowOpFeatures = nbt.boolean("allow_op_features", false)
        waxed = nbt.boolean("is_waxed", false)
        val front = nbt["front_text"]?.toJsonObject()
        val back = nbt["back_text"]?.toJsonObject()
        if (front == null && back == null && session.version < ProtocolVersions.V_26_4) {
            updateLegacy(nbt)
            return
        }
        this.front.update(front, session, allowOpFeatures)
        this.back.update(back, session, allowOpFeatures)
    }

    private fun updateLegacy(nbt: JsonObject) {
        this.front.update(null, session, allowOpFeatures)
        this.back.update(null, session, allowOpFeatures)
        this.front.update(nbt["Color"], nbt.boolean("GlowingText", false))
        for (i in 1..LINES) {
            val line = nbt["Text$i"]?.toString() ?: continue
            front.text[i - 1] = ChatComponent.of(line, translator = session.languageView)
            front.filtered[i - 1] = front.text[i - 1]
        }
        front.changed()
    }

    operator fun get(side: SignSides) = when (side) {
        SignSides.FRONT -> front
        SignSides.BACK -> back
    }

    fun replace(side: SignSides, lines: Array<ChatComponent>, color: RGBAColor?, dye: DyeColors, glowing: Boolean) {
        val properties = this[side]
        properties.color = color
        properties.dye = dye
        properties.glowing = glowing
        for (index in 0 until LINES) {
            properties.text[index] = lines[index]
            properties.filtered[index] = lines[index]
        }
        properties.changed()
        session.world.invalidate(position)
        BlockEntityNeighbours.changed(session.world, position)
    }

    class SignTextProperties(
        var glowing: Boolean = false,
        var color: RGBAColor? = null,
        var dye: DyeColors = DyeColors.BLACK,
        val text: Array<ChatComponent> = Array(LINES) { EmptyComponent },
        val filtered: Array<ChatComponent> = Array(LINES) { EmptyComponent },
    ) {
        @Volatile
        private var revision = 0

        @Volatile
        private var drawn: Drawn? = null

        private class Drawn(val revision: Int, val filtering: Boolean, val lines: List<ChatComponent>)

        /** Has to follow every change of the text. */
        fun changed() {
            revision++
        }

        /** The lines to draw, each made by [line] when the side is first drawn and kept until it gets a new text or [filtering] changes. */
        fun drawn(filtering: Boolean, line: (ChatComponent) -> ChatComponent): List<ChatComponent> {
            val revision = revision
            drawn?.takeIf { it.revision == revision && it.filtering == filtering }?.let { return it.lines }
            val source = if (filtering) filtered else text
            val lines = if (source.all { it === EmptyComponent }) EMPTY_LINES else source.map { if (it === EmptyComponent) EmptyComponent else line(it) }
            return lines.also { drawn = Drawn(revision, filtering, it) }
        }

        private companion object {
            val EMPTY_LINES = List(LINES) { EmptyComponent }
        }

        private fun parseText(line: Any?, session: PlaySession): ChatComponent {
            if (line is String && line.startsWith("\"")) {
                return ChatComponent.of(line.removeSurrounding("\""))
            }
            return ChatComponent.of(line, translator = session.languageView)
        }

        fun update(data: JsonObject?, session: PlaySession, allowOpFeatures: Boolean) {
            load(data, session, allowOpFeatures)
            changed()
        }

        private fun load(data: JsonObject?, session: PlaySession, allowOpFeatures: Boolean) {
            for (index in 0 until LINES) {
                text[index] = EmptyComponent
                filtered[index] = EmptyComponent
            }
            if (data == null) {
                update(null, false)
                return
            }
            if (session.version >= ProtocolVersions.V_26_4) {
                if (!read(data, session, allowOpFeatures)) update(null, false)
                return
            }
            update(data["color"], data.boolean("has_glowing_text", false))
            data["messages"]?.asJsonList()?.let {
                for ((index, line) in it.withIndex()) {
                    if (index >= LINES) break
                    this.text[index] = parseText(line, session)
                }
            }
            val filtered = data["filtered_messages"]?.asJsonList()?.takeIf { it.size == LINES }
            for (index in 0 until LINES) {
                this.filtered[index] = if (allowOpFeatures || filtered == null) {
                    text[index]
                } else {
                    parseText(filtered[index], session)
                }
            }
        }

        /** Reads a side as one value: four decoding `messages`, else nothing of it. */
        private fun read(data: JsonObject, session: PlaySession, allowOpFeatures: Boolean): Boolean {
            val color = data["color"]
            val glowing = data["has_glowing_text"]
            if (color != null && (color !is String || color !in DyeColors.NAME_MAP) || glowing != null && glowing !is Number) return false
            val messages = lines(data["messages"], session) ?: return false
            val filtered = if (allowOpFeatures) null else data["filtered_messages"]?.let { lines(it, session) }
            for (index in 0 until LINES) {
                this.text[index] = messages[index]
                this.filtered[index] = (filtered ?: messages)[index]
            }
            update(color, data.boolean("has_glowing_text", false))
            return true
        }

        private fun lines(value: Any?, session: PlaySession): List<ChatComponent>? {
            var lines = value as? List<*> ?: return null
            // the translation leaves out lines that were never set
            if (lines.size < LINES && ViaTranslation.older(session.connection, ProtocolVersion.v1_20)) lines = lines + List(LINES - lines.size) { "" }
            if (lines.size != LINES) return null
            return lines.map { text(session, if (it is Map<*, *> && it.size == 1 && "" in it) it[""] else it) ?: return null }
        }

        fun update(color: Any?, glowing: Boolean) {
            this.color = color?.toString()?.lowercase()?.let { ChatColors.NAME_MAP[it] }
            this.dye = color?.toString()?.lowercase()?.let { DyeColors.NAME_MAP[it] } ?: DyeColors.BLACK
            this.glowing = glowing
        }
    }

    companion object : BlockEntityFactory<SignBlockEntity> {
        override val identifier = minecraft("sign")
        const val LINES = 4

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = SignBlockEntity(session, position, state)
    }
}

/** Sign text colors (block/entities, Sign and hanging sign, Colors). */
object SignColors {
    data class Colors(val text: RGBAColor, val outline: RGBAColor?, val fullBright: Boolean)

    fun of(color: RGBAColor?, glowing: Boolean, outlineVisible: Boolean): Colors {
        val bright = color ?: ChatColors.BLACK.rgba()
        val dark = RGBAColor((bright.red * 0.4).toInt(), (bright.green * 0.4).toInt(), (bright.blue * 0.4).toInt(), 255)
        if (!glowing) return Colors(dark, null, false)
        if (bright.red == 0 && bright.green == 0 && bright.blue == 0) {
            return Colors(RGBAColor(0, 0, 0), RGBAColor(0xf0, 0xeb, 0xcc), true)
        }
        return Colors(bright, if (outlineVisible) dark else null, true)
    }
}
