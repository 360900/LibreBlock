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

package org.libreblock.protocol.protocol.buffers.codec

import org.libreblock.data.builtin.BlockStateTable
import org.libreblock.data.builtin.BuiltinRegistries
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.predicates.AdventurePredicates
import org.libreblock.data.registries.blocks.state.manager.PropertyStateManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.AbstractRegistry
import org.libreblock.data.text.TextComponentDecoder
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.RegistryLookups.readHolderId
import org.libreblock.protocol.protocol.buffers.RegistryLookups.readHolderOr
import org.libreblock.protocol.protocol.buffers.RegistryLookups.readHolderSet
import org.libreblock.protocol.protocol.buffers.RegistryLookups.readValueId
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.readItemComponents
import org.libreblock.protocol.protocol.buffers.play.writeItemComponents
import org.libreblock.util.nbt.ItemNbt

/** Network formats of item data components, by component id (protocol 778). */
object ItemComponentCodecs {
    const val BOOK_PAGE_LIMIT = 1024
    const val BOOK_TITLE_LIMIT = 32
    val FIREWORK_SHAPES = listOf("small_ball", "large_ball", "star", "creeper", "burst")

    private val SOUND_EVENT = Codecs.of<Map<String, Any?>>({
        val name = readResourceLocation().toString()
        linkedMapOf("sound_name" to name, "fixed_range" to if (readBoolean()) readFloat() else null)
    }, {
        writeString(it["sound_name"] as String)
        val range = it["fixed_range"] as Float?
        writeBoolean(range != null)
        if (range != null) writeFloat(range)
    })

    /** `Sound`: a registry id or an inline sound event. */
    val SOUND = Codecs.of({ readHolderOr(registry(this, "sound_event")) { SOUND_EVENT.read(this) } }, { Codecs.idOr(SOUND_EVENT).write(this, it) })

    /**
     * A text component: codec NBT, read into its canonical data form. Writing reads the data form back with the profile property checks, so a
     * player object whose property map was read with more than 16 properties, or an overlong name, fails here.
     */
    val TEXT = Codecs.of<Any?>({ readText(ItemNbt.read(this)) }, { ItemNbt.write(this, TextDataForm.of(it, registries, check = true)) })

    /** A text component in the trusted NBT form, without the size quota. */
    private val TRUSTED_TEXT = Codecs.of<Any?>({ readText(ItemNbt.read(this, accounted = false)) }, { ItemNbt.write(this, TextDataForm.of(it, registries, check = true)) })

    /**
     * The decoder checks both profile property forms as read (a property list against its limits, a property map only by its name count) and
     * expands a map into a list, so the canonical data form is built without checking that list again.
     */
    private fun InByteBuffer.readText(nbt: Any?): Any? = withSessionTags { TextDataForm.read(nbt, registries, check = false) }

    private val InByteBuffer.registries get() = (this as? PlayInByteBuffer)?.session?.registries
    private val OutByteBuffer.registries get() = (this as? PlayOutByteBuffer)?.session?.registries

    /** Runs a data-form read of received codec NBT with the session's tags, so a tag reference the session does not have fails, as does an unregistered id in a hover event. */
    private fun <T> InByteBuffer.withSessionTags(read: () -> T): T = DataFormCodec.withTags((this as? PlayInByteBuffer)?.session?.tags) { TextComponentDecoder.strict(read) }

    /** Codec NBT read into and written from its canonical data form. */
    private fun nbtForm(form: (Any?, Registries?) -> Any?) = Codecs.of<Any?>({ ItemNbt.read(this).let { withSessionTags { form(it, registries) } } }, { ItemNbt.write(this, form(it, registries)) })

    private fun textList(max: Int? = null) = Codecs.of<List<Any?>>({
        val count = readCount()
        if (max != null) require(count <= max) { "List too long: $count > $max" }
        List(count) { TEXT.read(this) }
    }, {
        if (max != null) require(it.size <= max) { "List too long: ${it.size} > $max" }
        writeVarInt(it.size)
        it.forEach { element -> TEXT.write(this, element) }
    })

    private fun <T> boundedList(codec: NetworkCodec<T>, max: Int) = Codecs.of<List<T>>({
        val count = readVarInt()
        require(count in 0..max) { "List length $count outside 0..$max" }
        List(count) { codec.read(this) }
    }, {
        require(it.size <= max) { "List too long: ${it.size} > $max" }
        writeVarInt(it.size)
        it.forEach { element -> codec.write(this, element) }
    })

    /** The registry of a built-in registry's ids: its table, or the session's registry where another spec has the table. */
    private fun registry(buffer: InByteBuffer, name: String): AbstractRegistry<*>? = BuiltinRegistries.find(name)?.registry ?: (buffer as? PlayInByteBuffer)?.session?.registries?.get(minecraft(name))

    /** Enum varint whose out-of-range ids read as [fallback] of the id and the value count. */
    private fun enum(count: Int, fallback: (Int) -> Int = { 0 }) = Codecs.of({ readVarInt().let { if (it in 0 until count) it else fallback(it) } }, { writeVarInt(it) })

    private fun clamped(count: Int) = enum(count) { it.coerceIn(0, count - 1) }

    private fun sparse(vararg ids: Int) = Codecs.of({ readVarInt().let { if (it in ids) it else ids[0] } }, { writeVarInt(it) })

    private val DYE = enum(16)

    /** A registry id that must exist in the built-in, session or synchronized registry [name], when the session has one. */
    private fun known(buffer: InByteBuffer, name: String, id: Int): Boolean {
        registry(buffer, name)?.let { if (it.size > 0) return it.contains(id) }
        val synced = (buffer as? PlayInByteBuffer)?.session?.registries?.synced?.get(minecraft(name)) ?: return id >= 0
        return id in synced.indices
    }

    private fun synced(name: String) = Codecs.of({ readVarInt().also { require(known(this, name, it)) { "Unknown $name id $it" } } }, { writeVarInt(it) })

    private fun <T> idOr(name: String, codec: NetworkCodec<T>) = Codecs.of({
        readHolderOr(null) { codec.read(this) }.also { require(it.id < 0 || known(this, name, it.id)) { "Unknown $name id ${it.id}" } }
    }, { Codecs.idOr(codec).write(this, it) })

    /** Direct holder id, also the direct value id of a registry without default. */
    private fun id(registry: String) = Codecs.of({ registry(this, registry)?.let { readHolderId(it) } ?: readVarInt() }, { writeVarInt(it) })

    /** Direct value id of `minecraft:entity_type`: an id out of range reads as the default's. */
    private val ENTITY_TYPE = Codecs.of({
        val types = (this as? PlayInByteBuffer)?.session?.registries?.entityType
        if (types == null) readVarInt() else readValueId(types, types[BuiltinRegistries["entity_type"].default!!]?.let(types::getId))
    }, { writeVarInt(it) })

    /** `Holder set`: a tag or listed registry ids. With a built-in or synchronized [registry] its ids must be in range and its tag bound. */
    private fun holderSet(registry: String? = null) = object : NetworkCodec<Codecs.IdSet> {
        override fun read(buffer: InByteBuffer): Codecs.IdSet {
            if (registry == null) return buffer.readHolderSet()
            val tags = (buffer as? PlayInByteBuffer)?.session?.tags
            val name = BuiltinRegistries.find(registry)?.name ?: minecraft(registry)
            return buffer.readHolderSet(registry(buffer, registry), tags?.let { { tag -> it.bound(name, tag) } }, tags?.let { { tag -> it.tag(name, tag) } })
        }

        override fun write(buffer: OutByteBuffer, value: Codecs.IdSet) = Codecs.ID_SET.write(buffer, value)
    }

    val HOLDER_SET = holderSet()

    private val ID_SET = HOLDER_SET
    private val ENTITY_TYPE_SET = holderSet("entity_type")
    private val DAMAGE_TYPE_SET = holderSet("damage_type")
    private val BLOCK_ENTITY_TYPE = id("block_entity_type")
    private val ITEM = id("item")

    private val PROPERTY = Codecs.of<Map<String, Any?>>({
        val name = readStringLimit(32767)
        val exact = readBoolean()
        val value = if (exact) readStringLimit(32767) else null
        val min = if (exact) null else if (readBoolean()) readStringLimit(32767) else null
        val max = if (exact) null else if (readBoolean()) readStringLimit(32767) else null
        linkedMapOf("name" to name, "exact" to exact, "value" to value, "min" to min, "max" to max)
    }, {
        writeString(it["name"] as String)
        val exact = it["exact"] as Boolean
        writeBoolean(exact)
        if (exact) {
            writeString(it["value"] as String)
        } else {
            val min = it["min"] as String?
            val max = it["max"] as String?
            writeBoolean(min != null); min?.let { value -> writeString(value) }
            writeBoolean(max != null); max?.let { value -> writeString(value) }
        }
    })

    val EXACT_COMPONENT = Codecs.of<Map<String, Any?>>({
        val type = readVarInt()
        linkedMapOf("type" to type, "value" to ItemComponentCodecs[componentType(this, type)].read(this))
    }, {
        val type = it["type"] as Int
        writeVarInt(type)
        (ItemComponentCodecs[componentType(this, type)] as NetworkCodec<Any?>).write(this, it["value"])
    })

    private val PREDICATE_TYPE = id("data_component_predicate_type")

    val PARTIAL_PREDICATE = Codecs.of<Map<String, Any?>>({
        val direct = readBoolean()
        val type = (if (direct) PREDICATE_TYPE else COMPONENT_TYPE).read(this)
        linkedMapOf("direct" to direct, "type" to type, "value" to ItemNbt.read(this).let { withSessionTags { predicateValue(direct, type, it, registries) } })
    }, {
        writeBoolean(it["direct"] as Boolean)
        writeVarInt(it["type"] as Int)
        ItemNbt.write(this, predicateValue(it["direct"] as Boolean, it["type"] as Int, it["value"], registries))
    })

    private fun predicateValue(direct: Boolean, type: Int, value: Any?, registries: Registries?): Any? {
        if (!direct) return DataFormCodec.presence(value)
        val name = DataFormCodec.PREDICATE_TYPES.getOrNull(type) ?: throw IllegalArgumentException("Unknown partial predicate type $type")
        return DataFormCodec.partialPredicate(name, value, registries)
    }

    /** Whether [block] has a block state property [property]; session registries win over the built-in table. */
    fun blockHasProperty(registries: Registries?, block: String, property: String): Boolean {
        val id = ResourceLocation.of(block)
        val type = registries?.block?.get(id) ?: return BlockStateTable[id]?.schema?.properties?.any { it.name == property } == true
        val manager = type.states as? PropertyStateManager
        if (manager != null) return manager.properties.keys.any { it.name == property }
        return type.properties?.get(property) != null || type.states.default.properties.keys.any { it.name == property }
    }

    private val BLOCK_SET = holderSet("block")

    private val PREDICATE_NBT = Codecs.of<Any?>({ ItemNbt.readCompound(this) }, { ItemNbt.write(this, it) })

    val BLOCK_PREDICATE = Codecs.of<Map<String, Any?>>({
        val blocks = Codecs.optional(BLOCK_SET).read(this)
        val state = Codecs.optional(Codecs.list(PROPERTY)).read(this)
        val nbt = Codecs.optional(PREDICATE_NBT).read(this)
        val components = Codecs.list(EXACT_COMPONENT).read(this)
        val predicates = boundedList(PARTIAL_PREDICATE, 64).read(this)
        val direct = HashSet<Int>()
        for (predicate in predicates) {
            if (predicate["direct"] as Boolean) require(direct.add(predicate["type"] as Int)) { "Repeated predicate type" }
        }
        linkedMapOf("blocks" to blocks, "state" to state, "nbt" to nbt, "components" to components, "predicates" to predicates)
    }, {
        Codecs.optional(ID_SET).write(this, it["blocks"] as Codecs.IdSet?)
        @Suppress("UNCHECKED_CAST")
        Codecs.optional(Codecs.list(PROPERTY)).write(this, it["state"] as List<Map<String, Any?>>?)
        Codecs.optional(PREDICATE_NBT).write(this, it["nbt"])
        @Suppress("UNCHECKED_CAST")
        Codecs.list(EXACT_COMPONENT).write(this, it["components"] as List<Map<String, Any?>>)
        @Suppress("UNCHECKED_CAST")
        Codecs.list(PARTIAL_PREDICATE).write(this, it["predicates"] as List<Map<String, Any?>>)
    })

    private val BLOCK_PREDICATES = Codecs.of<List<Map<String, Any?>>>({
        AdventurePredicates.decodePredicates(Codecs.list(BLOCK_PREDICATE).read(this))
    }, {
        Codecs.list(BLOCK_PREDICATE).write(this, it)
    })

    val FIREWORK_EXPLOSION = Codecs.record(
        "shape" to enum(5),
        "colors" to Codecs.list(Codecs.INT),
        "fade_colors" to Codecs.list(Codecs.INT),
        "has_trail" to Codecs.BOOLEAN,
        "has_twinkle" to Codecs.BOOLEAN,
    )

    val POTION_EFFECT_DETAILS: NetworkCodec<Map<String, Any?>> = Codecs.lazy {
        Codecs.of<Map<String, Any?>>({
            val amplifier = readVarInt().coerceIn(0, 255)
            linkedMapOf(
                "amplifier" to amplifier,
                "duration" to readVarInt(),
                "ambient" to readBoolean(),
                "show_particles" to readBoolean(),
                "show_icon" to readBoolean(),
                "hidden_effect" to if (readBoolean()) POTION_EFFECT_DETAILS.read(this) else null,
            )
        }, {
            writeVarInt(it["amplifier"] as Int)
            writeVarInt(it["duration"] as Int)
            writeBoolean(it["ambient"] as Boolean)
            writeBoolean(it["show_particles"] as Boolean)
            writeBoolean(it["show_icon"] as Boolean)
            @Suppress("UNCHECKED_CAST")
            val hidden = it["hidden_effect"] as Map<String, Any?>?
            writeBoolean(hidden != null)
            hidden?.let { effect -> POTION_EFFECT_DETAILS.write(this, effect) }
        })
    }

    private val MOB_EFFECT = id("mob_effect")

    val POTION_EFFECT = Codecs.record("type_id" to MOB_EFFECT, "details" to POTION_EFFECT_DETAILS)

    val TRIM_MATERIAL = Codecs.record(
        "palette_id" to Codecs.IDENTIFIER,
        "description" to TEXT,
    )

    val TRIM_PATTERN = Codecs.record(
        "asset_id" to Codecs.IDENTIFIER,
        "description" to TEXT,
        "decal" to Codecs.BOOLEAN,
    )

    private val MOB_EFFECT_SET = holderSet("mob_effect")

    val CONSUME_EFFECT = Codecs.of<Map<String, Any?>>({
        val type = readVarInt()
        val result = linkedMapOf<String, Any?>("type" to type)
        when (type) {
            0 -> {
                result["effects"] = Codecs.list(POTION_EFFECT).read(this)
                result["probability"] = readFloat()
            }

            1 -> result["effects"] = MOB_EFFECT_SET.read(this)
            2 -> {}
            3 -> {
                result["diameter"] = readFloat()
                result["directional_particles"] = readBoolean()
            }

            4 -> result["sound"] = SOUND.read(this)
            else -> throw IllegalArgumentException("Unknown consume effect type $type")
        }
        result
    }, {
        val type = it["type"] as Int
        writeVarInt(type)
        when (type) {
            0 -> {
                @Suppress("UNCHECKED_CAST")
                Codecs.list(POTION_EFFECT).write(this, it["effects"] as List<Map<String, Any?>>)
                writeFloat(it["probability"] as Float)
            }

            1 -> HOLDER_SET.write(this, it["effects"] as Codecs.IdSet)
            2 -> {}
            3 -> {
                writeFloat(it["diameter"] as Float)
                writeBoolean(it["directional_particles"] as Boolean)
            }

            4 -> (SOUND as NetworkCodec<Any?>).write(this, it["sound"])
            else -> throw IllegalArgumentException("Unknown consume effect type $type")
        }
    })

    val INSTRUMENT = Codecs.record(
        "sound_event" to SOUND,
        "use_duration" to Codecs.FLOAT,
        "range" to Codecs.FLOAT,
        "durability_damage" to Codecs.VAR_INT,
        "description" to TEXT,
    )

    val JUKEBOX_SONG = Codecs.record(
        "sound_event" to SOUND,
        "description" to TEXT,
        "duration" to Codecs.FLOAT,
        "output" to Codecs.VAR_INT,
    )

    val BANNER_PATTERN = Codecs.record("asset_id" to Codecs.IDENTIFIER, "translation_key" to Codecs.STRING)

    val KINETIC_WEAPON_CONDITIONS = Codecs.record(
        "max_duration_ticks" to Codecs.VAR_INT,
        "min_speed" to Codecs.FLOAT,
        "min_relative_speed" to Codecs.FLOAT,
    )

    private val PROFILE_PROPERTY = Codecs.of<Map<String, Any?>>({
        val name = readStringLimit(64)
        val value = readStringLimit(32767)
        val signature = if (readBoolean()) readStringLimit(1024) else null
        linkedMapOf("name" to name, "value" to value, "signature" to signature)
    }, {
        writeString(it["name"] as String)
        writeString(it["value"] as String)
        val signature = it["signature"] as String?
        writeBoolean(signature != null)
        signature?.let { value -> writeString(value) }
    })

    private val PROPERTIES = Codecs.of<List<Map<String, Any?>>>({
        val count = readVarInt()
        if (count < 0) {
            emptyList()
        } else {
            require(count <= 16) { "Too many profile properties: $count" }
            // regroup by name: names in first-appearance order, values in received order
            val values = linkedMapOf<String, MutableList<Map<String, Any?>>>()
            repeat(count) {
                val property = PROFILE_PROPERTY.read(this)
                values.getOrPut(property["name"] as String) { mutableListOf() } += property
            }
            values.values.flatten()
        }
    }, {
        DataFormCodec.checkProfileProperties(it)
        writeVarInt(it.size)
        it.forEach { property -> PROFILE_PROPERTY.write(this, property) }
    })

    private val PROFILE_NAME = Codecs.of<String>({ readStringLimit(16) }, {
        require(it.length <= 16) { "Profile name too long" }
        writeString(it)
    })

    private val COMPLETE_PROFILE = Codecs.record(
        "uuid" to Codecs.UUID,
        "name" to PROFILE_NAME,
        "properties" to PROPERTIES,
    )

    private val PARTIAL_PROFILE = Codecs.record(
        "name" to Codecs.optional(PROFILE_NAME),
        "uuid" to Codecs.optional(Codecs.UUID),
        "properties" to PROPERTIES,
    )

    private val SKIN_IDENTIFIER = Codecs.of<String>({ DataFormCodec.identifier(readString()) }, { writeString(DataFormCodec.identifier(it)) })

    /** A resolvable profile: complete or partial, then the optional skin. */
    val RESOLVABLE_PROFILE = Codecs.of<Map<String, Any?>>({
        val complete = readBoolean()
        val result = linkedMapOf<String, Any?>("complete" to complete)
        if (complete) {
            result.putAll(COMPLETE_PROFILE.read(this))
        } else {
            result.putAll(PARTIAL_PROFILE.read(this))
        }
        result["body"] = Codecs.optional(SKIN_IDENTIFIER).read(this)
        result["cape"] = Codecs.optional(SKIN_IDENTIFIER).read(this)
        result["elytra"] = Codecs.optional(SKIN_IDENTIFIER).read(this)
        result["model"] = Codecs.optional(Codecs.BOOLEAN).read(this)
        result
    }, {
        val complete = it["complete"] as Boolean
        writeBoolean(complete)
        if (complete) {
            @Suppress("UNCHECKED_CAST")
            COMPLETE_PROFILE.write(this, mapOf("uuid" to it["uuid"], "name" to it["name"], "properties" to it["properties"]))
        } else {
            @Suppress("UNCHECKED_CAST")
            PARTIAL_PROFILE.write(this, mapOf("name" to it["name"], "uuid" to it["uuid"], "properties" to it["properties"]))
        }
        Codecs.optional(SKIN_IDENTIFIER).write(this, it["body"] as String?)
        Codecs.optional(SKIN_IDENTIFIER).write(this, it["cape"] as String?)
        Codecs.optional(SKIN_IDENTIFIER).write(this, it["elytra"] as String?)
        Codecs.optional(Codecs.BOOLEAN).write(this, it["model"] as Boolean?)
    })

    val PAINTING_VARIANT = Codecs.record(
        "width" to Codecs.VAR_INT,
        "height" to Codecs.VAR_INT,
        "asset_id" to Codecs.IDENTIFIER,
        "title" to Codecs.optional(TRUSTED_TEXT),
        "author" to Codecs.optional(TRUSTED_TEXT),
    )

    private val LODESTONE_POSITION = Codecs.either(
        Codecs.record("dimension" to Codecs.IDENTIFIER, "position" to Codecs.POSITION),
        Codecs.record(),
    )

    private val LODESTONE_TRACKER = Codecs.of<Map<String, Any?>>({
        val global = LODESTONE_POSITION.read(this)
        val location = global.value as Map<String, Any?>
        val tracked = readBoolean()
        linkedMapOf(
            "has_global_position" to global.left,
            "dimension" to location["dimension"],
            "position" to location["position"],
            "tracked" to tracked,
        )
    }, {
        val global = it["has_global_position"] as Boolean
        val location = if (global) mapOf("dimension" to it["dimension"], "position" to it["position"]) else emptyMap()
        LODESTONE_POSITION.write(this, Codecs.Either(global, location))
        writeBoolean(it["tracked"] as Boolean)
    })

    /** `Resolvable int`: a constant or a provider id. */
    val RESOLVABLE_INT = Codecs.of<Any>({
        if (readBoolean()) readInt() else readResourceLocation().toString()
    }, {
        writeBoolean(it is Int)
        if (it is Int) writeInt(it) else writeString(it as String)
    })

    /** `Resolvable float`: a constant or a provider id. */
    val RESOLVABLE_FLOAT = Codecs.of<Any>({
        if (readBoolean()) readFloat() else readResourceLocation().toString()
    }, {
        writeBoolean(it is Float)
        if (it is Float) writeFloat(it) else writeString(it as String)
    })

    private val INT_FILTERABLE = Codecs.of<Map<String, Any?>>({
        val raw = readInt()
        linkedMapOf("raw" to raw, "filtered" to if (readBoolean()) readInt() else null)
    }, {
        writeInt(it["raw"] as Int)
        val filtered = it["filtered"] as Int?
        writeBoolean(filtered != null)
        filtered?.let { value -> writeInt(value) }
    })

    private val TEXT_FILTERABLE = Codecs.of<Map<String, Any?>>({
        val raw = TEXT.read(this)
        linkedMapOf("raw" to raw, "filtered" to if (readBoolean()) TEXT.read(this) else null)
    }, {
        TEXT.write(this, it["raw"])
        val filtered = it["filtered"]
        writeBoolean(filtered != null)
        filtered?.let { value -> TEXT.write(this, value) }
    })

    private val STRING_FILTERABLE = Codecs.of<Map<String, Any?>>({
        val raw = readStringLimit(BOOK_PAGE_LIMIT)
        val filtered = if (readBoolean()) readStringLimit(BOOK_PAGE_LIMIT) else null
        linkedMapOf("raw" to raw, "filtered" to filtered)
    }, {
        val raw = it["raw"] as String
        require(raw.length <= BOOK_PAGE_LIMIT) { "Page too long" }
        writeString(raw)
        val filtered = it["filtered"] as String?
        filtered?.let { value -> require(value.length <= BOOK_PAGE_LIMIT) { "Page too long" } }
        writeBoolean(filtered != null)
        filtered?.let { value -> writeString(value) }
    })

    private val ITEM_STACK_TEMPLATE = Codecs.of<ItemStackTemplate>({
        val item = ITEM.read(this)
        val count = readVarInt()
        require(count != 0) { "Template count 0" }
        require(item != 0) { "Template item air" }
        ItemStackTemplate(item, count, (this as PlayInByteBuffer).readItemComponents())
    }, {
        val template = it
        writeVarInt(template.item)
        writeVarInt(template.count)
        (this as PlayOutByteBuffer).writeItemComponents(template.components)
    })

    private val OPTIONAL_ITEM_STACK_TEMPLATE = Codecs.optional(ITEM_STACK_TEMPLATE)

    private val ATTRIBUTE = id("attribute")

    private val ATTRIBUTE_MODIFIER = Codecs.of<Map<String, Any?>>({
        val attribute = ATTRIBUTE.read(this)
        val id = readResourceLocation().toString()
        val amount = readDouble()
        val operation = enum(3).read(this)
        val slot = enum(11).read(this)
        val displayType = enum(3).read(this)
        val displayValue = if (displayType == 2) TEXT.read(this) else null
        linkedMapOf(
            "attribute" to attribute,
            "id" to id,
            "amount" to amount,
            "operation" to operation,
            "slot" to slot,
            "display_type" to displayType,
            "display_value" to displayValue,
        )
    }, {
        writeVarInt(it["attribute"] as Int)
        writeString(it["id"] as String)
        writeDouble(it["amount"] as Double)
        writeVarInt(it["operation"] as Int)
        writeVarInt(it["slot"] as Int)
        val displayType = it["display_type"] as Int
        writeVarInt(displayType)
        if (displayType == 2) TEXT.write(this, it["display_value"])
    })

    private val CUSTOM_MODEL_COLOR = Codecs.of<Int>({
        readInt()
    }, {
        writeInt(it)
    })

    private val CUSTOM_MODEL_DATA = Codecs.of<Map<String, Any?>>({
        val floats = Codecs.list(Codecs.FLOAT).read(this)
        val flags = Codecs.list(Codecs.BOOLEAN).read(this)
        val strings = Codecs.list(Codecs.STRING).read(this)
        val colors = Codecs.list(CUSTOM_MODEL_COLOR).read(this)
        linkedMapOf("floats" to floats, "flags" to flags, "strings" to strings, "colors" to colors)
    }, {
        @Suppress("UNCHECKED_CAST")
        Codecs.list(Codecs.FLOAT).write(this, it["floats"] as List<Float>)
        @Suppress("UNCHECKED_CAST")
        Codecs.list(Codecs.BOOLEAN).write(this, it["flags"] as List<Boolean>)
        @Suppress("UNCHECKED_CAST")
        Codecs.list(Codecs.STRING).write(this, it["strings"] as List<String>)
        @Suppress("UNCHECKED_CAST")
        Codecs.list(CUSTOM_MODEL_COLOR).write(this, it["colors"] as List<Int>)
    })

    private val COMPONENT_TYPE = id("data_component_type")

    private val TOOLTIP_DISPLAY = Codecs.of<Map<String, Any?>>({
        val splitLines = readBoolean()
        val hideTooltip = readBoolean()
        val hidden = LinkedHashSet<Int>()
        val count = readVarInt()
        require(count >= 0) { "Negative hidden component count" }
        repeat(count) { hidden += COMPONENT_TYPE.read(this) }
        linkedMapOf("split_lines" to splitLines, "hide_tooltip" to hideTooltip, "hidden_components" to hidden.toList())
    }, {
        writeBoolean(it["split_lines"] as Boolean)
        writeBoolean(it["hide_tooltip"] as Boolean)
        @Suppress("UNCHECKED_CAST")
        val hidden = it["hidden_components"] as List<Int>
        writeVarInt(hidden.size)
        hidden.forEach { id -> writeVarInt(id) }
    })

    private val EQUIPPABLE = Codecs.of<Map<String, Any?>>({
        linkedMapOf(
            "slot" to enum(8).read(this),
            "equip_sound" to Codecs.optional(SOUND).read(this),
            "asset_id" to Codecs.optional(Codecs.IDENTIFIER).read(this),
            "camera_overlay" to Codecs.optional(Codecs.IDENTIFIER).read(this),
            "allowed_entities" to Codecs.optional(ENTITY_TYPE_SET).read(this),
            "dispensable" to readBoolean(),
            "swappable" to readBoolean(),
            "damage_on_hurt" to readBoolean(),
            "equip_on_interact" to readBoolean(),
            "can_be_sheared" to readBoolean(),
            "shearing_sound" to Codecs.optional(SOUND).read(this),
        )
    }, {
        writeVarInt(it["slot"] as Int)
        Codecs.optional(SOUND).write(this, it["equip_sound"] as Codecs.IdOr<Map<String, Any?>>?)
        Codecs.optional(Codecs.IDENTIFIER).write(this, it["asset_id"] as String?)
        Codecs.optional(Codecs.IDENTIFIER).write(this, it["camera_overlay"] as String?)
        Codecs.optional(ID_SET).write(this, it["allowed_entities"] as Codecs.IdSet?)
        writeBoolean(it["dispensable"] as Boolean)
        writeBoolean(it["swappable"] as Boolean)
        writeBoolean(it["damage_on_hurt"] as Boolean)
        writeBoolean(it["equip_on_interact"] as Boolean)
        writeBoolean(it["can_be_sheared"] as Boolean)
        Codecs.optional(SOUND).write(this, it["shearing_sound"] as Codecs.IdOr<Map<String, Any?>>?)
    })

    private val SIGN_TEXT = Codecs.of<Map<String, Any?>>({
        val messages = List(4) { TEXT.read(this) }
        val rawFiltered = if (readBoolean()) List(4) { TEXT.read(this) } else null
        val filtered = rawFiltered?.takeIf { !sameText(it, messages) }
        linkedMapOf(
            "messages" to messages,
            "filtered_messages" to filtered,
            "color" to DYE.read(this),
            "has_glowing_text" to readBoolean(),
        )
    }, {
        @Suppress("UNCHECKED_CAST")
        val messages = it["messages"] as List<Any?>
        messages.forEach { message -> TEXT.write(this, message) }
        @Suppress("UNCHECKED_CAST")
        val rawFiltered = it["filtered_messages"] as List<Any?>?
        val filtered = rawFiltered?.takeIf { !sameText(it, messages) }
        writeBoolean(filtered != null)
        filtered?.forEach { message -> TEXT.write(this, message) }
        writeVarInt(it["color"] as Int)
        writeBoolean(it["has_glowing_text"] as Boolean)
    })

    private fun sameText(a: List<*>, b: List<*>): Boolean = a.size == b.size && a.indices.all { TextDataForm.of(a[it], check = false) == TextDataForm.of(b[it], check = false) }

    private val CONTAINER = Codecs.of<List<ItemStackTemplate?>>({
        val count = readVarInt()
        require(count in 0..256) { "Container length $count outside 0..256" }
        List(count) { if (readBoolean()) ITEM_STACK_TEMPLATE.read(this) else null }
    }, {
        require(it.size <= 256) { "Container too long: ${it.size}" }
        writeVarInt(it.size)
        it.forEach { template ->
            writeBoolean(template != null)
            template?.let { value -> ITEM_STACK_TEMPLATE.write(this, value) }
        }
    })

    private val POT_DECORATIONS = Codecs.of<Map<String, Any?>>({
        linkedMapOf(
            "back" to OPTIONAL_ITEM_STACK_TEMPLATE.read(this),
            "left" to OPTIONAL_ITEM_STACK_TEMPLATE.read(this),
            "right" to OPTIONAL_ITEM_STACK_TEMPLATE.read(this),
            "front" to OPTIONAL_ITEM_STACK_TEMPLATE.read(this),
        )
    }, {
        OPTIONAL_ITEM_STACK_TEMPLATE.write(this, it["back"] as ItemStackTemplate?)
        OPTIONAL_ITEM_STACK_TEMPLATE.write(this, it["left"] as ItemStackTemplate?)
        OPTIONAL_ITEM_STACK_TEMPLATE.write(this, it["right"] as ItemStackTemplate?)
        OPTIONAL_ITEM_STACK_TEMPLATE.write(this, it["front"] as ItemStackTemplate?)
    })

    private val BEE = Codecs.of<Map<String, Any?>>({
        val entityType = ENTITY_TYPE.read(this)
        val data = ItemNbt.readCompound(this)
        linkedMapOf(
            "entity_type" to entityType,
            "entity_data" to removeId(data),
            "ticks_in_hive" to readVarInt(),
            "min_ticks_in_hive" to readVarInt(),
        )
    }, {
        writeVarInt(it["entity_type"] as Int)
        ItemNbt.write(this, it["entity_data"])
        writeVarInt(it["ticks_in_hive"] as Int)
        writeVarInt(it["min_ticks_in_hive"] as Int)
    })

    private val RULE = Codecs.record(
        "blocks" to BLOCK_SET,
        "speed" to Codecs.optional(Codecs.FLOAT),
        "correct_for_drops" to Codecs.optional(Codecs.BOOLEAN),
    )

    private val BLOCKS_ATTACKS_DAMAGE_REDUCTION = Codecs.record(
        "horizontal_blocking_angle" to Codecs.FLOAT,
        "type" to Codecs.optional(DAMAGE_TYPE_SET),
        "base" to Codecs.FLOAT,
        "factor" to Codecs.FLOAT,
    )

    private val ENCHANTMENTS = Codecs.of<Map<Int, Int>>({
        val count = readVarInt()
        require(count >= 0) { "Negative enchantment count" }
        val out = linkedMapOf<Int, Int>()
        repeat(count) {
            val id = readVarInt()
            require(known(this, "enchantment", id)) { "Unknown enchantment id $id" }
            val level = readVarInt()
            require(level in 0..255) { "Enchantment level $level outside 0..255" }
            out[id] = level
        }
        out
    }, {
        writeVarInt(it.size)
        for ((id, level) in it) {
            writeVarInt(id); writeVarInt(level)
        }
    })

    val CODECS: Map<String, NetworkCodec<*>> = linkedMapOf(
        "minecraft:custom_data" to Codecs.of<Any?>({ ItemNbt.readCompoundOrSnbt(this) }, { value ->
            @Suppress("UNCHECKED_CAST")
            ItemNbt.write(this, value as Map<String, Any>)
        }),
        "minecraft:max_stack_size" to Codecs.VAR_INT,
        "minecraft:max_damage" to Codecs.VAR_INT,
        "minecraft:damage" to Codecs.VAR_INT,
        "minecraft:unbreakable" to Codecs.UNIT,
        "minecraft:use_effects" to Codecs.record(
            "can_sprint" to Codecs.BOOLEAN,
            "interact_vibrations" to Codecs.BOOLEAN,
            "speed_multiplier" to Codecs.FLOAT,
        ),
        "minecraft:custom_name" to TEXT,
        "minecraft:item_name" to TEXT,
        "minecraft:minimum_attack_charge" to Codecs.FLOAT,
        "minecraft:damage_type" to synced("damage_type"),
        "minecraft:item_model" to Codecs.IDENTIFIER,
        "minecraft:lore" to textList(256),
        "minecraft:rarity" to enum(4),
        "minecraft:enchantments" to ENCHANTMENTS,
        "minecraft:can_place_on" to BLOCK_PREDICATES,
        "minecraft:can_break" to BLOCK_PREDICATES,
        "minecraft:attribute_modifiers" to Codecs.list(ATTRIBUTE_MODIFIER),
        "minecraft:custom_model_data" to CUSTOM_MODEL_DATA,
        "minecraft:tooltip_display" to TOOLTIP_DISPLAY,
        "minecraft:repair_cost" to Codecs.VAR_INT,
        "minecraft:creative_slot_lock" to Codecs.UNIT,
        "minecraft:enchantment_glint_override" to Codecs.BOOLEAN,
        "minecraft:intangible_projectile" to Codecs.of<Any?>(
            { ItemNbt.read(this).let { emptyMap<String, Any>() } },
            { ItemNbt.write(this, emptyMap<String, Any>()) },
        ),
        "minecraft:food" to Codecs.record(
            "nutrition" to Codecs.VAR_INT,
            "saturation" to Codecs.FLOAT,
            "can_always_eat" to Codecs.BOOLEAN,
        ),
        "minecraft:consumable" to Codecs.of<Map<String, Any?>>({
            linkedMapOf(
                "consume_seconds" to readFloat(),
                "animation" to enum(12).read(this),
                "sound" to Codecs.optional(SOUND).read(this),
                "has_consume_particles" to readBoolean(),
                "effects" to Codecs.list(CONSUME_EFFECT).read(this),
            )
        }, {
            writeFloat(it["consume_seconds"] as Float)
            writeVarInt(it["animation"] as Int)
            Codecs.optional(SOUND).write(this, it["sound"] as Codecs.IdOr<Map<String, Any?>>?)
            writeBoolean(it["has_consume_particles"] as Boolean)
            @Suppress("UNCHECKED_CAST")
            Codecs.list(CONSUME_EFFECT).write(this, it["effects"] as List<Map<String, Any?>>)
        }),
        "minecraft:use_remainder" to ITEM_STACK_TEMPLATE,
        "minecraft:use_cooldown" to Codecs.record(
            "seconds" to Codecs.FLOAT,
            "cooldown_group" to Codecs.optional(Codecs.IDENTIFIER),
        ),
        "minecraft:damage_resistant" to Codecs.record("types" to DAMAGE_TYPE_SET),
        "minecraft:tool" to Codecs.record(
            "rules" to Codecs.list(RULE),
            "default_mining_speed" to Codecs.FLOAT,
            "damage_per_block" to Codecs.VAR_INT,
            "can_destroy_blocks_in_creative" to Codecs.BOOLEAN,
        ),
        "minecraft:weapon" to Codecs.record(
            "item_damage_per_attack" to Codecs.VAR_INT,
            "disable_blocking_for_seconds" to Codecs.FLOAT,
        ),
        "minecraft:attack_range" to Codecs.record(
            "min_reach" to Codecs.FLOAT,
            "max_reach" to Codecs.FLOAT,
            "min_creative_reach" to Codecs.FLOAT,
            "max_creative_reach" to Codecs.FLOAT,
            "hitbox_margin" to Codecs.FLOAT,
            "mob_factor" to Codecs.FLOAT,
        ),
        "minecraft:enchantable" to Codecs.of({ readVarInt().also { value -> require(value > 0) { "Enchantable value $value" } } }, { writeVarInt(it) }),
        "minecraft:equippable" to EQUIPPABLE,
        "minecraft:repairable" to Codecs.record("items" to holderSet("item")),
        "minecraft:glider" to Codecs.UNIT,
        "minecraft:tooltip_style" to Codecs.IDENTIFIER,
        "minecraft:death_protection" to Codecs.record("death_effects" to Codecs.list(CONSUME_EFFECT)),
        "minecraft:blocks_attacks" to Codecs.record(
            "block_delay_seconds" to Codecs.FLOAT,
            "disable_cooldown_scale" to Codecs.FLOAT,
            "damage_reductions" to Codecs.list(BLOCKS_ATTACKS_DAMAGE_REDUCTION),
            "item_damage_threshold" to Codecs.FLOAT,
            "item_damage_base" to Codecs.FLOAT,
            "item_damage_factor" to Codecs.FLOAT,
            "bypassed_by" to Codecs.optional(DAMAGE_TYPE_SET),
            "block_sound" to Codecs.optional(SOUND),
            "disabled_sound" to Codecs.optional(SOUND),
        ),
        "minecraft:piercing_weapon" to Codecs.record(
            "deals_knockback" to Codecs.BOOLEAN,
            "dismounts" to Codecs.BOOLEAN,
            "sound" to Codecs.optional(SOUND),
            "hit_sound" to Codecs.optional(SOUND),
        ),
        "minecraft:kinetic_weapon" to Codecs.record(
            "contact_cooldown_ticks" to Codecs.VAR_INT,
            "delay_ticks" to Codecs.VAR_INT,
            "dismount_conditions" to Codecs.optional(KINETIC_WEAPON_CONDITIONS),
            "knockback_conditions" to Codecs.optional(KINETIC_WEAPON_CONDITIONS),
            "damage_conditions" to Codecs.optional(KINETIC_WEAPON_CONDITIONS),
            "forward_movement" to Codecs.FLOAT,
            "damage_multiplier" to Codecs.FLOAT,
            "sound" to Codecs.optional(SOUND),
            "hit_sound" to Codecs.optional(SOUND),
        ),
        "minecraft:attack_animation" to Codecs.record("type" to enum(3), "duration" to Codecs.VAR_INT),
        "minecraft:interact_animation" to Codecs.record("type" to enum(3), "duration" to Codecs.VAR_INT),
        "minecraft:additional_trade_cost" to Codecs.VAR_INT,
        "minecraft:block_transformer" to synced("block_transformer"),
        "minecraft:villager_food" to Codecs.VAR_INT,
        "minecraft:dispense_behavior" to nbtForm(DataFormCodec::dispenseBehavior),
        "minecraft:stored_enchantments" to ENCHANTMENTS,
        "minecraft:dye" to DYE,
        "minecraft:dyed_color" to Codecs.INT,
        "minecraft:map_id" to Codecs.VAR_INT,
        "minecraft:map_decorations" to nbtForm { value, _ -> DataFormCodec.mapDecorations(value) },
        "minecraft:map_post_processing" to enum(2),
        "minecraft:charged_projectiles" to boundedList(ITEM_STACK_TEMPLATE, 1024),
        "minecraft:bundle_contents" to Codecs.list(ITEM_STACK_TEMPLATE),
        "minecraft:potion_contents" to Codecs.record(
            "potion_id" to Codecs.optional(id("potion")),
            "custom_color" to Codecs.optional(Codecs.INT),
            "custom_effects" to Codecs.list(POTION_EFFECT),
            "custom_name" to Codecs.optional(Codecs.STRING),
        ),
        "minecraft:potion_duration_scale" to Codecs.FLOAT,
        "minecraft:suspicious_stew_effects" to Codecs.list(Codecs.record(
            "type_id" to MOB_EFFECT,
            "duration" to Codecs.VAR_INT,
        )),
        "minecraft:writable_book_content" to Codecs.record("pages" to boundedList(STRING_FILTERABLE, 100)),
        "minecraft:written_book_content" to Codecs.of<Map<String, Any?>>({
            val rawTitle = readStringLimit(BOOK_TITLE_LIMIT)
            val filteredTitle = if (readBoolean()) readStringLimit(BOOK_TITLE_LIMIT) else null
            val author = readStringLimit(32767)
            val generation = readVarInt()
            require(generation in 0..3) { "Generation $generation outside 0..3" }
            val pages = Codecs.list(TEXT_FILTERABLE).read(this)
            linkedMapOf(
                "title" to linkedMapOf("raw" to rawTitle, "filtered" to filteredTitle),
                "author" to author,
                "generation" to generation,
                "pages" to pages,
                "resolved" to readBoolean(),
            )
        }, {
            @Suppress("UNCHECKED_CAST")
            val title = it["title"] as Map<String, Any?>
            writeString(title["raw"] as String)
            val filteredTitle = title["filtered"] as String?
            writeBoolean(filteredTitle != null)
            filteredTitle?.let { value -> writeString(value) }
            writeString(it["author"] as String)
            writeVarInt(it["generation"] as Int)
            @Suppress("UNCHECKED_CAST")
            Codecs.list(TEXT_FILTERABLE).write(this, it["pages"] as List<Map<String, Any?>>)
            writeBoolean(it["resolved"] as Boolean)
        }),
        "minecraft:trim" to Codecs.record(
            "material" to idOr("trim_material", TRIM_MATERIAL),
            "pattern" to idOr("trim_pattern", TRIM_PATTERN),
        ),
        "minecraft:debug_stick_state" to nbtForm(DataFormCodec::debugStickState),
        "minecraft:entity_data" to Codecs.of<Map<String, Any?>>({
            val type = ENTITY_TYPE.read(this)
            val data = ItemNbt.readCompound(this)
            linkedMapOf("entity_type" to type, "data" to removeId(data))
        }, {
            writeVarInt(it["entity_type"] as Int)
            ItemNbt.write(this, it["data"])
        }),
        "minecraft:bucket_entity_data" to Codecs.of<Any?>({ ItemNbt.readCompound(this) }, { ItemNbt.write(this, it) }),
        "minecraft:block_entity_data" to Codecs.of<Map<String, Any?>>({
            val type = BLOCK_ENTITY_TYPE.read(this)
            val data = ItemNbt.readCompound(this)
            linkedMapOf("block_entity_type" to type, "data" to removeId(data))
        }, {
            writeVarInt(it["block_entity_type"] as Int)
            ItemNbt.write(this, it["data"])
        }),
        "minecraft:instrument" to idOr("instrument", INSTRUMENT),
        "minecraft:provides_trim_material" to idOr("trim_material", TRIM_MATERIAL),
        "minecraft:ominous_bottle_amplifier" to Codecs.VAR_INT,
        "minecraft:jukebox_playable" to idOr("jukebox_song", JUKEBOX_SONG),
        "minecraft:provides_banner_patterns" to holderSet("banner_pattern"),
        "minecraft:recipes" to nbtForm { value, _ -> DataFormCodec.recipes(value) },
        "minecraft:lodestone_tracker" to LODESTONE_TRACKER,
        "minecraft:firework_explosion" to FIREWORK_EXPLOSION,
        "minecraft:fireworks" to Codecs.record(
            "flight_duration" to Codecs.VAR_INT,
            "explosions" to boundedList(FIREWORK_EXPLOSION, 256),
        ),
        "minecraft:profile" to RESOLVABLE_PROFILE,
        "minecraft:note_block_sound" to Codecs.IDENTIFIER,
        "minecraft:banner_patterns" to Codecs.list(Codecs.record(
            "pattern" to idOr("banner_pattern", BANNER_PATTERN),
            "color" to DYE,
        )),
        "minecraft:base_color" to DYE,
        "minecraft:pot_decorations" to POT_DECORATIONS,
        "minecraft:container" to CONTAINER,
        "minecraft:block_state" to Codecs.list(Codecs.record(
            "name" to Codecs.STRING,
            "value" to Codecs.STRING,
        )),
        "minecraft:bees" to Codecs.list(BEE),
        "minecraft:lock" to nbtForm(DataFormCodec::itemPredicate),
        "minecraft:container_loot" to nbtForm { value, _ -> DataFormCodec.containerLoot(value) },
        "minecraft:break_sound" to SOUND,
        "minecraft:sulfur_cube_content" to ITEM_STACK_TEMPLATE,
        "minecraft:compostable" to Codecs.record("layers" to RESOLVABLE_INT),
        "minecraft:cooking_fuel" to Codecs.record(
            "burn_time" to RESOLVABLE_INT,
            "speed_multiplier" to RESOLVABLE_FLOAT,
        ),
        "minecraft:brewing_fuel" to Codecs.record(
            "uses" to RESOLVABLE_INT,
            "speed_multiplier" to RESOLVABLE_FLOAT,
        ),
        "minecraft:mob_visibility" to Codecs.record(
            "targeting_entity_types" to ENTITY_TYPE_SET,
            "visibility" to Codecs.FLOAT,
        ),
        "minecraft:villager/variant" to id("villager_type"),
        "minecraft:wolf/variant" to synced("wolf_variant"),
        "minecraft:wolf/sound_variant" to synced("wolf_sound_variant"),
        "minecraft:wolf/collar" to DYE,
        "minecraft:fox/variant" to enum(2),
        "minecraft:salmon/size" to clamped(3),
        "minecraft:parrot/variant" to clamped(5),
        "minecraft:tropical_fish/pattern" to sparse(0, 256, 512, 768, 1024, 1280, 1, 257, 513, 769, 1025, 1281),
        "minecraft:tropical_fish/base_color" to DYE,
        "minecraft:tropical_fish/pattern_color" to DYE,
        "minecraft:mooshroom/variant" to clamped(2),
        "minecraft:rabbit/variant" to sparse(0, 1, 2, 3, 4, 5, 99),
        "minecraft:pig/variant" to synced("pig_variant"),
        "minecraft:pig/sound_variant" to synced("pig_sound_variant"),
        "minecraft:cow/variant" to synced("cow_variant"),
        "minecraft:cow/sound_variant" to synced("cow_sound_variant"),
        "minecraft:chicken/variant" to synced("chicken_variant"),
        "minecraft:chicken/sound_variant" to synced("chicken_sound_variant"),
        "minecraft:zombie_nautilus/variant" to synced("zombie_nautilus_variant"),
        "minecraft:frog/variant" to synced("frog_variant"),
        "minecraft:horse/variant" to enum(7) { it.mod(7) },
        "minecraft:painting/variant" to idOr("painting_variant", PAINTING_VARIANT),
        "minecraft:llama/variant" to clamped(4),
        "minecraft:axolotl/variant" to enum(5),
        "minecraft:cat/variant" to synced("cat_variant"),
        "minecraft:cat/sound_variant" to synced("cat_sound_variant"),
        "minecraft:cat/collar" to DYE,
        "minecraft:sheep/color" to DYE,
        "minecraft:shulker/color" to DYE,
        "minecraft:provides_pottery_pattern" to synced("decorated_pot_pattern"),
        "minecraft:sign_text_front" to SIGN_TEXT,
        "minecraft:sign_text_back" to SIGN_TEXT,
        "minecraft:waxed" to Codecs.UNIT,
        "minecraft:cushion/color" to DYE,
    )


    @Suppress("UNCHECKED_CAST")
    operator fun get(type: ResourceLocation) = CODECS[type.toString()] as NetworkCodec<Any?>? ?: throw IllegalArgumentException("Unknown item component $type")

    @Suppress("UNCHECKED_CAST")
    operator fun get(type: String) = CODECS[type] as NetworkCodec<Any?>? ?: throw IllegalArgumentException("Unknown item component $type")

    /** The `minecraft:data_component_type` ids of protocol 778. */
    val COMPONENT_IDS: Map<String, Int> by lazy { BuiltinRegistries["data_component_type"].entries.withIndex().associate { (id, entry) -> entry.toString() to id } }

    private fun removeId(data: Map<*, *>): Map<String, Any> = data.entries
        .filter { it.key.toString() != "id" && it.value != null }
        .associate { it.key.toString() to it.value!! }

    private fun componentType(buffer: InByteBuffer, id: Int): ResourceLocation {
        buffer as PlayInByteBuffer
        return buffer.session.registries.dataComponentType[id]
    }

    private fun componentType(buffer: OutByteBuffer, id: Int): ResourceLocation {
        buffer as PlayOutByteBuffer
        return buffer.session.registries.dataComponentType[id]
    }
}
