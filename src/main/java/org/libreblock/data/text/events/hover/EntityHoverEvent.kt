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

package org.libreblock.data.text.events.hover

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.uuid.UUIDUtil.toUUID
import org.libreblock.data.language.LanguageUtil.translation
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.TextVisit
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerGUIManager
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.util.KUtil.toResourceLocation
import org.libreblock.util.json.Jackson
import java.util.*

data class EntityHoverEvent(
    val uuid: UUID,
    val type: ResourceLocation?,
    val name: ChatComponent?,
) : HoverEvent {
    private var popper: TextPopper? = null

    /** Advanced tooltip lines: name when present, entity type and UUID, each line within its own piece budget; a dynamic name follows its language or key binding. */
    fun tooltip(translator: Translator?): ChatComponent {
        val type = type?.let {
            val type = translator?.forceTranslate(it.translation("entity")) ?: TextComponent(it.translation("entity").toString())
            translator?.forceTranslate(TYPE, type) ?: TextComponent(type.message)
        }
        val lines = listOfNotNull(name, type, TextComponent(uuid.toString()))
        return BaseComponent.dynamic({ lines.map { it.message } }) { BaseComponent(TextVisit.lines(lines)) }
    }

    override fun serialize(json: Boolean): JsonObject {
        val uuid = intArrayOf((uuid.mostSignificantBits shr 32).toInt(), uuid.mostSignificantBits.toInt(), (uuid.leastSignificantBits shr 32).toInt(), uuid.leastSignificantBits.toInt())
        val map = mutableMapOf<String, Any>("action" to Companion.name, "uuid" to if (json) uuid.toList() else uuid)
        type?.let { map["id"] = it.toString() }
        name?.let { map["name"] = if (json) it.toJson() else it.toNbt() }
        return map
    }

    override fun onMouseEnter(guiRenderer: GUIRenderer, position: Vec2f, absolute: Vec2f): Boolean {
        if (!ContainerGUIManager.advancedTooltips) return false
        val popper = TextPopper(guiRenderer, absolute, tooltip(guiRenderer.context.session?.language))
        popper.show()
        this.popper = popper
        return true
    }

    override fun onMouseLeave(guiRenderer: GUIRenderer): Boolean {
        this.popper?.let { guiRenderer.popper -= it }
        this.popper = null
        return true
    }

    companion object : HoverEventFactory<EntityHoverEvent> {
        override val name: String = "show_entity"
        private val TYPE = minecraft("gui.entity_tooltip.type")

        override fun build(json: JsonObject, restricted: Boolean) = build(json, restricted, null)

        override fun build(json: JsonObject, restricted: Boolean, translator: Translator?): EntityHoverEvent {
            val data = json.data
            var json: JsonObject = if (data is String) {
                Jackson.MAPPER.readValue(data, Jackson.JSON_MAP_TYPE)
            } else {
                data.unsafeCast()
            }
            json["text"]?.let {// minecraft (e.g. 1.14) is boxing the actual data in an nbt string
                when (it) {
                    is String -> json = Jackson.MAPPER_LENIENT.readValue(it, Jackson.JSON_MAP_TYPE)
                    is Map<*, *> -> json = it.unsafeCast()
                }
            }
            val modern = "uuid" in json
            val type = (if (modern) json["id"] else json["type"])?.nullCast<String>()?.toResourceLocation()

            val rawUUID = if (modern) json["uuid"] else json["id"]
            val uuid = if (rawUUID is IntArray) InByteBuffer(OutByteBuffer().apply { writeBareIntArray(rawUUID) }.toArray()).readUUID() else rawUUID.toString().toUUID()

            return EntityHoverEvent(uuid, type, json["name"]?.let { if (modern) ChatComponent.ofTree(it, translator, null, restricted) else ChatComponent.of(it, translator, restricted = restricted) })
        }
    }
}
