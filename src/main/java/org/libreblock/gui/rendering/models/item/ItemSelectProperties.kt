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

package org.libreblock.gui.rendering.models.item

import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.codec.ComponentDataForm
import org.libreblock.protocol.protocol.buffers.codec.DataFormCodec
import org.libreblock.protocol.protocol.buffers.codec.HashNode
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.chrono.Chronology
import java.util.Locale

sealed interface ItemSelectProperty {
    val registryDependent: Boolean get() = false

    fun get(ctx: ItemResolveContext): Any?

    fun decodeCaseValue(raw: Any?, registries: Registries? = null): Any?

    data class CustomModelData(val index: Int = 0) : ItemSelectProperty {
        override fun get(ctx: ItemResolveContext): String? {
            val cmd = ItemStackComponents.get(ctx.stack, ItemStackComponents.CUSTOM_MODEL_DATA, ctx.registries) as? Map<*, *>
            val strings = cmd?.get("strings") as? List<*>
            return strings?.getOrNull(index) as? String
        }

        override fun decodeCaseValue(raw: Any?, registries: Registries?): String =
            raw as? String ?: throw ItemDefinitionParseException("custom_model_data case value must be string: $raw")
    }

    data object MainHand : ItemSelectProperty {
        override fun get(ctx: ItemResolveContext): String? = when (ctx.livingOwner?.mainArm) {
            Arms.LEFT -> "left"
            Arms.RIGHT -> "right"
            null -> null
        }

        override fun decodeCaseValue(raw: Any?, registries: Registries?): String {
            val s = raw as? String ?: throw ItemDefinitionParseException("main_hand case must be string: $raw")
            if (s != "left" && s != "right") throw ItemDefinitionParseException("Invalid main_hand value: $s")
            return s
        }
    }

    data object ChargeType : ItemSelectProperty {
        private val FIREWORK_ROCKET = minecraft("firework_rocket")

        override fun get(ctx: ItemResolveContext): String {
            val projectiles = ItemStackComponents.get(ctx.stack, ItemStackComponents.CHARGED_PROJECTILES, ctx.registries) as? List<*>
            if (projectiles == null || projectiles.isEmpty()) return "none"
            for (entry in projectiles) {
                val id = when (entry) {
                    is ItemStackTemplate -> ctx.registries?.item?.getOrNull(entry.item)?.identifier
                    is Map<*, *> -> entry["id"]?.toString()?.let { ResourceLocation.of(it) }
                    else -> null
                }
                if (id == FIREWORK_ROCKET) return "rocket"
            }
            return "arrow"
        }

        override fun decodeCaseValue(raw: Any?, registries: Registries?): String {
            val s = raw as? String ?: throw ItemDefinitionParseException("charge_type case must be string: $raw")
            if (s != "none" && s != "arrow" && s != "rocket") throw ItemDefinitionParseException("Invalid charge_type: $s")
            return s
        }
    }

    data object TrimMaterial : ItemSelectProperty {
        override val registryDependent: Boolean get() = true
        private val TRIM_MATERIAL_REG = minecraft("trim_material")

        override fun get(ctx: ItemResolveContext): ResourceLocation? {
            val trim = ItemStackComponents.get(ctx.stack, ItemStackComponents.TRIM, ctx.registries) as? Map<*, *> ?: return null
            return when (val mat = trim["material"]) {
                is ResourceLocation -> mat
                is String -> ResourceLocation.of(mat)
                is Codecs.IdOr<*> -> {
                    if (mat.id < 0) return null
                    val entry = ctx.registries?.registries?.get(TRIM_MATERIAL_REG)?.getOrNull(mat.id)
                    (entry as? Identified)?.identifier ?: entry?.toString()?.let { ResourceLocation.of(it) }
                }

                else -> null
            }
        }

        override fun decodeCaseValue(raw: Any?, registries: Registries?): ResourceLocation {
            val s = raw as? String ?: throw ItemDefinitionParseException("trim_material case must be id: $raw")
            val id = ResourceLocation.of(s)
            if (registries != null) {
                val synced = registries.synced[TRIM_MATERIAL_REG]
                val known = if (synced != null) synced.any { it.first == id } else registries.syncedRegistry(TRIM_MATERIAL_REG)?.get(id) != null
                if (!known) throw ItemDefinitionParseException("Unknown trim_material: $id")
            }
            return id
        }
    }

    data class BlockState(val property: String) : ItemSelectProperty {
        override fun get(ctx: ItemResolveContext): String? {
            return when (val state = ItemStackComponents.get(ctx.stack, ItemStackComponents.BLOCK_STATE, ctx.registries)) {
                is Map<*, *> -> state[property]?.toString()
                is List<*> -> state.firstNotNullOfOrNull { entry ->
                    val map = entry as? Map<*, *> ?: return@firstNotNullOfOrNull null
                    if (map["name"] == property) map["value"]?.toString() else null
                }

                else -> null
            }
        }

        override fun decodeCaseValue(raw: Any?, registries: Registries?): String =
            raw as? String ?: throw ItemDefinitionParseException("block_state case must be string: $raw")
    }

    data object DisplayContextProperty : ItemSelectProperty {
        override fun get(ctx: ItemResolveContext): String = ctx.context.id

        override fun decodeCaseValue(raw: Any?, registries: Registries?): String {
            val s = raw as? String ?: throw ItemDefinitionParseException("display_context case must be string: $raw")
            if (DisplayContext.byName(s) == null) throw ItemDefinitionParseException("Unknown display_context: $s")
            return s
        }
    }

    class LocalTime(
        val pattern: String,
        val localeTag: String = "",
        val timeZoneId: String? = null,
        private val wallClock: () -> Long = System::currentTimeMillis,
        @Suppress("UNUSED_PARAMETER") monotonicClock: () -> Long = { System.nanoTime() / 1_000_000L },
    ) : ItemSelectProperty {
        private val zone: ZoneId = try {
            if (timeZoneId != null) ZoneId.of(timeZoneId) else ZoneId.systemDefault()
        } catch (e: Exception) {
            throw ItemDefinitionParseException("Invalid time_zone '$timeZoneId': ${e.message}")
        }

        private val formatter: DateTimeFormatter = try {
            val loc = if (localeTag.isEmpty()) Locale.ROOT else Locale.forLanguageTag(localeTag.replace('_', '-'))
            val fmt = DateTimeFormatter.ofPattern(pattern, loc).withChronology(Chronology.ofLocale(loc))
            fmt.format(ZonedDateTime.ofInstant(Instant.ofEpochMilli(wallClock()), zone))
            fmt
        } catch (e: Exception) {
            throw ItemDefinitionParseException("Invalid local_time pattern '$pattern': ${e.message}")
        }

        private var cachedText: String = ""
        private var nextUpdateTime: Long = 0L

        override fun get(ctx: ItemResolveContext) = getAt(ctx.environment.millis(), wallClock())

        fun getAt(monotonicMs: Long, wallEpochMs: Long): String {
            if (monotonicMs > nextUpdateTime) {
                cachedText = formatter.format(ZonedDateTime.ofInstant(Instant.ofEpochMilli(wallEpochMs), zone))
                nextUpdateTime = monotonicMs + REFRESH_MS
            }
            return cachedText
        }

        override fun decodeCaseValue(raw: Any?, registries: Registries?): String =
            raw as? String ?: throw ItemDefinitionParseException("local_time case must be string: $raw")

        companion object {
            const val REFRESH_MS = 1000L
        }
    }

    data object ContextEntityType : ItemSelectProperty {
        override fun get(ctx: ItemResolveContext): ResourceLocation? = ctx.livingOwner?.entityType

        override fun decodeCaseValue(raw: Any?, registries: Registries?): ResourceLocation {
            val s = raw as? String ?: throw ItemDefinitionParseException("context_entity_type case must be id: $raw")
            return ResourceLocation.of(s)
        }
    }

    data object ContextDimension : ItemSelectProperty {
        override val registryDependent: Boolean get() = true

        override fun get(ctx: ItemResolveContext): ResourceLocation? = ctx.level?.dimension

        override fun decodeCaseValue(raw: Any?, registries: Registries?): ResourceLocation {
            val s = raw as? String ?: throw ItemDefinitionParseException("context_dimension case must be id: $raw")
            return ResourceLocation.of(s)
        }
    }

    data class Component(val component: ResourceLocation) : ItemSelectProperty {
        override val registryDependent: Boolean get() = true

        override fun get(ctx: ItemResolveContext): Any? {
            val value = ItemStackComponents.get(ctx.stack, component, ctx.registries) ?: return null
            val registries = ctx.registries ?: return plain(value)
            return plain(runCatching { ComponentDataForm.of(component, value, registries) }.getOrNull() ?: return plain(value))
        }

        override fun decodeCaseValue(raw: Any?, registries: Registries?): Any? {
            if (raw == null) return null
            if (registries == null) return plain(raw)
            val decoded = DataFormCodec.patch(mapOf(component.toString() to raw), registries, aliases = true)[component.toString()]
            return plain(decoded)
        }

        private fun plain(value: Any?): Any? = when (value) {
            is HashNode.Empty -> null
            is HashNode.MapNode -> value.entries.associate { plain(it.first) to plain(it.second) }
            is HashNode.ListNode -> value.elements.map { plain(it) }
            is HashNode.ByteNode -> value.value.toDouble()
            is HashNode.ShortNode -> value.value.toDouble()
            is HashNode.IntNode -> value.value.toDouble()
            is HashNode.LongNode -> value.value.toDouble()
            is HashNode.FloatNode -> value.value.toDouble()
            is HashNode.DoubleNode -> value.value
            is HashNode.StringNode -> value.value
            is HashNode.BooleanNode -> value.value
            is HashNode.ByteListNode -> value.value.map { it.toDouble() }
            is HashNode.IntListNode -> value.value.map { it.toDouble() }
            is HashNode.LongListNode -> value.value.map { it.toDouble() }
            is Number -> value.toDouble()
            is Map<*, *> -> value.entries.associate { it.key.toString() to plain(it.value) }
            is List<*> -> value.map { plain(it) }
            is ResourceLocation -> value.toString()
            else -> value
        }
    }

    companion object {
        private val TRANSIENT_COMPONENTS = setOf(
            minecraft("creative_slot_lock"),
        )

        fun parse(data: JsonObject): ItemSelectProperty {
            val propStr = data["property"]?.toString() ?: throw ItemDefinitionParseException("Missing select property")
            val prop = ResourceLocation.of(propStr)
            if (prop.namespace != "minecraft") throw ItemDefinitionParseException("Unknown select property: $prop")
            return when (prop.path) {
                "custom_model_data" -> CustomModelData(ItemConditionProperty.index(data))

                "main_hand" -> MainHand
                "charge_type" -> ChargeType
                "trim_material" -> TrimMaterial
                "block_state" -> {
                    val name = data["block_state_property"]?.toString() ?: throw ItemDefinitionParseException("Missing block_state_property")
                    BlockState(name)
                }

                "display_context" -> DisplayContextProperty
                "local_time" -> {
                    val pattern = data["pattern"]?.toString() ?: throw ItemDefinitionParseException("Missing local_time.pattern")
                    val locale = data["locale"]?.toString() ?: ""
                    val tz = data["time_zone"]?.toString()
                    LocalTime(pattern, locale, tz)
                }

                "context_entity_type" -> ContextEntityType
                "context_dimension" -> ContextDimension
                "component" -> {
                    val compStr = data["component"]?.toString() ?: throw ItemDefinitionParseException("Missing component.component")
                    val comp = ResourceLocation.of(compStr)
                    if (comp in TRANSIENT_COMPONENTS) throw ItemDefinitionParseException("Transient component not allowed in select: $comp")
                    Component(comp)
                }

                else -> throw ItemDefinitionParseException("Unknown select property: $prop")
            }
        }
    }
}
