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
import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.container.ItemStackUtil
import org.libreblock.data.container.creative.ComponentDataFormReader
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.protocol.protocol.buffers.codec.DataFormCodec
import org.libreblock.protocol.protocol.buffers.codec.ItemComponentCodecs
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.popper.item.ItemInfoPopper
import org.libreblock.protocol.network.session.play.PlaySession

/** A show_item hover event: the item template of protocol/item-components, made into a stack when shown (ui/chat statement 30). */
class ItemHoverEvent(val template: Map<String, Any?>) : HoverEvent {
    private var popper: ItemInfoPopper? = null

    /** Shows the item tooltip of the stack at the pointer; nothing outside a play session */
    override fun onMouseEnter(guiRenderer: GUIRenderer, position: Vec2f, absolute: Vec2f): Boolean {
        val stack = guiRenderer.context.session?.let { stack(it) } ?: return false
        this.popper?.let { guiRenderer.popper -= it }
        this.popper = ItemInfoPopper(guiRenderer, absolute, stack, wrap = false).apply { show() }
        return true
    }

    override fun onMouseLeave(guiRenderer: GUIRenderer): Boolean {
        val popper = this.popper ?: return false
        guiRenderer.popper -= popper
        this.popper = null
        return true
    }

    override fun serialize(json: Boolean): JsonObject = mutableMapOf<String, Any>("action" to name).apply { for ((key, value) in template) if (value != null) this[key] = value }

    /**
     * The stack built from the template; a template that fails strict stack validation gives an empty (air) stack instead,
     * which keeps the template's tooltip_style when that value is a valid identifier.
     */
    fun stack(session: PlaySession): ItemStack? = build(session) ?: fallback(session)

    private fun fallback(session: PlaySession): ItemStack? {
        val air = session.registries.item[minecraft("air")] ?: return null
        val style = tooltipStyle() ?: return ItemStack(air)
        return ItemStack(air, components = ItemComponents(mapOf(TOOLTIP_STYLE to style), emptySet()))
    }

    private fun tooltipStyle(): String? {
        val components = template["components"] as? Map<*, *> ?: return null
        val raw = components.entries.lastOrNull { (key, _) -> key is String && !key.startsWith("!") && runCatching { ResourceLocation.of(key) == TOOLTIP_STYLE }.getOrDefault(false) }?.value
        return runCatching { DataFormCodec.identifier(raw) }.getOrNull()
    }

    private fun build(session: PlaySession): ItemStack? {
        return try {
            val id = template["id"] as? String ?: return null
            if (id == "minecraft:air") return null
            val item = session.registries.item[ResourceLocation.of(id)] ?: return null
            if (item.identifier.toString() == "minecraft:air") return null
            val count = when (val raw = template["count"]) { null -> 1; is Number -> raw.toInt().takeIf { it in 1..99 } ?: return null; else -> return null }
            ItemStackUtil.of(item, count, session, components(session) ?: return null)
        } catch (_: Exception) {
            null
        }
    }

    private fun components(session: PlaySession): ItemComponents? {
        val map = template["components"] as? Map<*, *> ?: return if (template["components"] == null) ItemComponents.EMPTY else null
        val added = LinkedHashMap<ResourceLocation, Any?>(); val removed = LinkedHashSet<ResourceLocation>()
        for ((key, value) in map) {
            val name = key as? String ?: return null; val removal = name.startsWith("!"); val id = ResourceLocation.of(if (removal) name.substring(1) else name)
            if (id.toString() !in ItemComponentCodecs.CODECS) return null
            if (removal) { if (value != null && (value !is Map<*, *> || value.isNotEmpty())) return null; removed += id }
            else { if (value == null) return null; added[id] = try { ComponentDataFormReader.patch(mapOf(name to value), session.registries).added[id] } catch (_: ComponentDataFormReader.UnsupportedComponent) { value } }
        }
        return ItemComponents(added, removed)
    }

    companion object : HoverEventFactory<ItemHoverEvent> {
        override val name: String = "show_item"
        private val TOOLTIP_STYLE = minecraft("tooltip_style")

        override fun build(json: JsonObject, restricted: Boolean): ItemHoverEvent {
            val data = json["contents"] ?: json["value"]
            return ItemHoverEvent(if (data is Map<*, *>) data.mapKeys { it.key.toString() } else json.filterKeys { it != "action" })
        }
    }
}
