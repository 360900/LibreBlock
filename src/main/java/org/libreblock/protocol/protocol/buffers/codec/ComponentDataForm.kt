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
import org.libreblock.data.builtin.ItemDefaultsTable
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.libreblock.util.nbt.Snbt
import java.util.UUID

/** The data form of an item component value, as the hash sees it. Null when the component has no data form. */
object ComponentDataForm {
    private val NO_DATA_FORM = setOf("minecraft:creative_slot_lock", "minecraft:additional_trade_cost", "minecraft:map_post_processing")

    fun hasDataForm(type: String): Boolean = type !in NO_DATA_FORM

    /**
     * Without [check], profile property limits are not checked: the value was already read and is only being written back to its data form, so
     * a property map that was read passes here and fails when the value is re-encoded or hashed.
     */
    fun of(type: ResourceLocation, value: Any?, registries: Registries?, check: Boolean = true): HashNode? {
        if (type.toString() in NO_DATA_FORM) return null
        @Suppress("UNCHECKED_CAST")
        val map = value as? Map<String, Any?> ?: emptyMap()
        return when (type.toString()) {
            "minecraft:unbreakable", "minecraft:glider", "minecraft:intangible_projectile", "minecraft:waxed" -> HashNode.MapNode(emptyList())
            "minecraft:custom_data", "minecraft:bucket_entity_data" -> HashNode.of(value)
            "minecraft:map_decorations" -> HashNode.of(DataFormCodec.mapDecorations(value))
            "minecraft:recipes" -> HashNode.of(DataFormCodec.recipes(value))
            "minecraft:lock" -> HashNode.of(DataFormCodec.itemPredicate(value, registries, check = check))
            "minecraft:debug_stick_state" -> HashNode.of(DataFormCodec.debugStickState(value, registries))
            "minecraft:block_state" -> HashNode.MapNode((value as List<Map<String, Any?>>).map {
                HashNode.StringNode(it["name"] as String) to HashNode.of(it["value"])
            })
            "minecraft:container_loot" -> {
                val map = value as Map<String, Any?>
                val entries = mutableListOf(HashNode.StringNode("loot_table") to HashNode.of(map["loot_table"]))
                val seed = (map["seed"] as Number?)?.toLong() ?: 0L
                if (seed != 0L) entries += HashNode.StringNode("seed") to HashNode.of(seed)
                HashNode.MapNode(entries)
            }

            "minecraft:max_stack_size" -> HashNode.of(value).also { require((value as Int) in 1..99) { "Max stack size $value" } }
            "minecraft:max_damage" -> HashNode.of(value).also { require((value as Int) >= 1) { "Max damage $value" } }
            "minecraft:damage", "minecraft:repair_cost" -> HashNode.of(value).also { require((value as Int) >= 0) { "Negative value $value" } }
            "minecraft:map_id" -> HashNode.of(value)
            "minecraft:ominous_bottle_amplifier" -> HashNode.of(value).also { require((value as Int) in 0..4) { "Amplifier $value" } }
            "minecraft:enchantable" -> nodeMap("value" to HashNode.of(value)).also { require((value as Int) >= 1) { "Enchantable $value" } }

            "minecraft:minimum_attack_charge" -> HashNode.of(value).also { range(value as Float, 0.0f, 1.0f) }
            "minecraft:potion_duration_scale" -> HashNode.of(value).also { range(value as Float, 0.0f, Float.MAX_VALUE) }
            "minecraft:use_effects" -> {
                range(map["speed_multiplier"] as Float, 0.0f, 1.0f)
                record(value, "can_sprint" to false, "interact_vibrations" to true, "speed_multiplier" to 0.2f)
            }
            "minecraft:custom_name", "minecraft:item_name" -> text(value, registries, check)
            "minecraft:damage_type" -> name(registries, "damage_type", value)
            "minecraft:item_model", "minecraft:tooltip_style", "minecraft:note_block_sound" -> str(value)
            "minecraft:lore" -> list(value) { text(it, registries, check) }.also { require((it as HashNode.ListNode).elements.size <= 256) { "Too much lore" } }
            "minecraft:rarity" -> enumNode(listOf("common", "uncommon", "rare", "epic"), value as Int)
            "minecraft:enchantments", "minecraft:stored_enchantments" -> enchantments(value, registries)
            "minecraft:can_place_on", "minecraft:can_break" -> blockPredicates(value, registries, check).also {
                require((value as List<*>).isNotEmpty()) { "Empty block predicate list" }
            }
            "minecraft:attribute_modifiers" -> attributeModifiers(value, registries, check)
            "minecraft:custom_model_data" -> customModelData(value)
            "minecraft:tooltip_display" -> tooltipDisplay(value, registries)
            "minecraft:enchantment_glint_override" -> HashNode.of(value)
            "minecraft:food" -> record(value, "nutrition" to null, "saturation" to null, "can_always_eat" to false).also { require((map["nutrition"] as Int) >= 0) { "Negative nutrition" } }
            "minecraft:consumable" -> consumable(value, registries)
            "minecraft:use_remainder", "minecraft:sulfur_cube_content" -> template(value, registries, check)
            "minecraft:use_cooldown" -> {
                range(map["seconds"] as Float, 0.0f, Float.MAX_VALUE, inclusiveMin = false)
                nodeMap("seconds" to HashNode.of(map["seconds"]), "cooldown_group" to (map["cooldown_group"] as String?)?.let { HashNode.StringNode(DataFormCodec.identifier(it)) })
            }
            "minecraft:damage_resistant" -> nodeMap("types" to holderSet(map["types"], registries, "damage_type"))
            "minecraft:tool" -> tool(value, registries)
            "minecraft:weapon" -> {
                range(map["disable_blocking_for_seconds"] as Float, 0.0f, Float.MAX_VALUE)
                require((map["item_damage_per_attack"] as Int) >= 0) { "Negative item damage" }
                record(value, "item_damage_per_attack" to 1, "disable_blocking_for_seconds" to 0.0f)
            }
            "minecraft:attack_range" -> {
                range(map["mob_factor"] as Float, 0.0f, 2.0f)
                for (key in listOf("min_reach", "max_reach", "min_creative_reach", "max_creative_reach")) range(map[key] as Float, 0.0f, 64.0f)
                range(map["hitbox_margin"] as Float, 0.0f, 1.0f)
                record(value,
                    "min_reach" to 0.0f, "max_reach" to 3.0f, "min_creative_reach" to 0.0f, "max_creative_reach" to 5.0f,
                    "hitbox_margin" to 0.3f, "mob_factor" to 1.0f)
            }
            "minecraft:equippable" -> equippable(value, registries)
            "minecraft:repairable" -> nodeMap("items" to holderSet(map["items"], registries, "item"))
            "minecraft:death_protection" -> deathProtection(value, registries)
            "minecraft:blocks_attacks" -> blocksAttacks(value, registries)
            "minecraft:piercing_weapon" -> piercingWeapon(value, registries)
            "minecraft:kinetic_weapon" -> kineticWeapon(value, registries)
            "minecraft:attack_animation", "minecraft:interact_animation" -> {
                val duration = map["duration"] as Int
                require(duration >= 0) { "Negative animation duration" }
                val type = enumNode(listOf("none", "whack", "stab"), map["type"] as Int)
                nodeMap("type" to type.takeIf { it.value != "whack" }, "duration" to HashNode.of(duration).takeIf { duration != 6 })
            }
            "minecraft:block_transformer" -> name(registries, "block_transformer", value)
            "minecraft:dispense_behavior" -> HashNode.of(DataFormCodec.dispenseBehavior(value))
            "minecraft:villager_food" -> nodeMap("nutrition" to HashNode.of(value)).also { require((value as Int) >= 1) { "Villager food $value" } }
            "minecraft:dye", "minecraft:base_color", "minecraft:wolf/collar", "minecraft:cat/collar",
            "minecraft:sheep/color", "minecraft:shulker/color", "minecraft:tropical_fish/base_color",
            "minecraft:tropical_fish/pattern_color", "minecraft:cushion/color",
            -> enumNode(DYE_COLORS, value as Int)
            "minecraft:dyed_color" -> HashNode.of(value)
            "minecraft:charged_projectiles", "minecraft:bundle_contents" -> list(value) { template(it, registries, check) }
            "minecraft:potion_contents" -> potionContents(value, registries)
            "minecraft:suspicious_stew_effects" -> list(value) { effect ->
                @Suppress("UNCHECKED_CAST")
                val map = effect as Map<String, Any?>
                val entries = mutableListOf(HashNode.StringNode("id") to name(registries, "mob_effect", map["type_id"] as Int))
                val duration = map["duration"] as Int
                if (duration != 160) entries += HashNode.StringNode("duration") to HashNode.of(duration)
                HashNode.MapNode(entries)
            }
            "minecraft:writable_book_content" -> {
                val pages = (value as Map<String, Any?>)["pages"] as List<Map<String, Any?>>
                require(pages.size <= 100 && pages.all { page -> page.values.all { it == null || (it as String).length <= 1024 } }) { "Writable book too long" }
                val entries = mutableListOf<Pair<HashNode, HashNode>>()
                if (pages.isNotEmpty()) entries += HashNode.StringNode("pages") to HashNode.ListNode(pages.map { filterable(it) })
                HashNode.MapNode(entries)
            }
            "minecraft:written_book_content" -> writtenBook(value, registries, check)
            "minecraft:trim" -> nodeMap(
                "material" to holder(map["material"], registries, "trim_material", check),
                "pattern" to holder(map["pattern"], registries, "trim_pattern", check),
            )
            "minecraft:entity_data" -> entityData(value, registries, "entity_type")
            "minecraft:block_entity_data" -> entityData(value, registries, "block_entity_type")
            "minecraft:instrument" -> holder(value, registries, "instrument", check)
            "minecraft:jukebox_playable" -> holder(value, registries, "jukebox_song", check)
            "minecraft:painting/variant" -> holder(value, registries, "painting_variant", check)
            "minecraft:provides_trim_material" -> holder(value, registries, "trim_material", check)
            "minecraft:provides_banner_patterns" -> holderSet(value, registries, "banner_pattern")
            "minecraft:lodestone_tracker" -> lodestone(value)
            "minecraft:firework_explosion" -> fireworkExplosion(value)
            "minecraft:fireworks" -> fireworks(value)
            "minecraft:profile" -> profile(value, check)
            "minecraft:banner_patterns" -> list(value) { layer ->
                @Suppress("UNCHECKED_CAST")
                val layerMap = layer as Map<String, Any?>
                nodeMap(
                    "pattern" to holder(layerMap["pattern"], registries, "banner_pattern", check),
                    "color" to enumNode(DYE_COLORS, layerMap["color"] as Int),
                )
            }
            "minecraft:pot_decorations" -> potDecorations(value, registries, check)
            "minecraft:container" -> container(value, registries, check)
            "minecraft:bees" -> bees(value, registries)
            "minecraft:break_sound" -> sound(value, registries)
            "minecraft:compostable" -> nodeMap("layers" to resolvableInt(map["layers"]))
            "minecraft:cooking_fuel" -> nodeMap(
                "burn_time" to resolvableInt(map["burn_time"]),
                "speed_multiplier" to resolvableFloat(map["speed_multiplier"]),
            )
            "minecraft:brewing_fuel" -> nodeMap(
                "uses" to resolvableInt(map["uses"]),
                "speed_multiplier" to resolvableFloat(map["speed_multiplier"]),
            )
            "minecraft:mob_visibility" -> nodeMap(
                "targeting_entity_types" to holderSet(map["targeting_entity_types"], registries, "entity_type"),
                "visibility" to HashNode.of(map["visibility"]),
            ).also { range(map["visibility"] as Float, 0.0f, 10.0f) }
            "minecraft:sign_text_front", "minecraft:sign_text_back" -> signText(value, registries, check)
            "minecraft:villager/variant", "minecraft:wolf/variant", "minecraft:wolf/sound_variant",
            "minecraft:pig/variant", "minecraft:pig/sound_variant", "minecraft:cow/variant",
            "minecraft:cow/sound_variant", "minecraft:chicken/variant", "minecraft:chicken/sound_variant",
            "minecraft:zombie_nautilus/variant", "minecraft:frog/variant", "minecraft:cat/variant",
            "minecraft:cat/sound_variant", "minecraft:provides_pottery_pattern",
            -> name(registries, when (type.path) {
                "villager/variant" -> "villager_type"
                "provides_pottery_pattern" -> "decorated_pot_pattern"
                else -> type.path.replace('/', '_')
            }, value)
            "minecraft:fox/variant", "minecraft:salmon/size", "minecraft:parrot/variant",
            "minecraft:mooshroom/variant", "minecraft:horse/variant", "minecraft:llama/variant",
            "minecraft:axolotl/variant", "minecraft:tropical_fish/pattern", "minecraft:rabbit/variant",
            -> variantNode(type, value as Int)
            else -> HashNode.of(value)
        }
    }

    /** Game-own float range in the total order: negative zero is below zero, not-a-number is above infinity. */
    internal fun range(value: Float, min: Float, max: Float, inclusiveMin: Boolean = true, inclusiveMax: Boolean = true) {
        require(!value.isNaN()) { "Not-a-number in a range" }
        val low = if (inclusiveMin) java.lang.Float.compare(value, min) >= 0 else java.lang.Float.compare(value, min) > 0
        val high = if (inclusiveMax) java.lang.Float.compare(value, max) <= 0 else java.lang.Float.compare(value, max) < 0
        require(low && high) { "Value $value outside range" }
    }

    private fun nodeMap(vararg entries: Pair<String, HashNode?>) = HashNode.MapNode(entries.filter { it.second != null }.map { HashNode.StringNode(it.first) to it.second!! })

    private fun str(value: Any?) = HashNode.StringNode(DataFormCodec.identifier(value))

    private fun name(registries: Registries?, registry: String, id: Any?): HashNode =
        HashNode.StringNode(registryName(registries, registry, id))

    /** The name of [id] in [registry]: the session's synced entries, then its registry, then the built-in tables; a name kept by the reader is itself. */
    private fun registryName(registries: Registries?, registry: String, id: Any?): String {
        if (id !is Int) return id as String
        val name = ResourceLocation.of(if (':' in registry) registry else "minecraft:$registry")
        val found = registries?.synced?.get(name)?.getOrNull(id)?.first ?: registries?.syncedRegistry(name)?.getOrNull(id)
            ?: BuiltinRegistries.find(registry)?.takeIf { it.registry != null }?.get(id)
            ?: if (registry == "item") ItemDefaultsTable[id]?.identifier else if (registry == "block") BlockStateTable[id]?.identifier else null
        return when (found) {
            null -> id.toString()
            is Identified -> found.identifier.toString()
            else -> found.toString()
        }
    }

    private fun differs(value: Any?, default: Any?) = !ItemDefaultsEquals(value, default)

    private fun enumNode(names: List<String>, id: Int) = HashNode.StringNode(names.getOrElse(id) { names.firstOrNull() ?: "" })

    private fun record(value: Any?, vararg fields: Pair<String, Any?>): HashNode {
        @Suppress("UNCHECKED_CAST")
        val map = value as Map<String, Any?>
        val entries = mutableListOf<Pair<HashNode, HashNode>>()
        for ((key, default) in fields) {
            val actual = map[key]
            if (actual == null) continue
            if (default != null && ItemDefaultsEquals(actual, default)) continue
            entries += HashNode.StringNode(key) to HashNode.of(actual)
        }
        return HashNode.MapNode(entries)
    }

    private fun list(value: Any?, transform: (Any?) -> Any?): HashNode {
        @Suppress("UNCHECKED_CAST")
        return HashNode.ListNode((value as List<Any?>).map { HashNode.of(transform(it)) })
    }

    /** With the session [registries], so the synced references a text names keep their names when canonicalized again. */
    private fun text(value: Any?, registries: Registries?, check: Boolean): HashNode = HashNode.of(TextDataForm.of(value, registries, check = check))

    private fun sound(value: Any?, registries: Registries?): HashNode {
        val sound = value as Codecs.IdOr<*>
        if (sound.id >= 0) return HashNode.StringNode(registryName(registries, "sound_event", sound.id))
        if (sound.value is String) return HashNode.StringNode(sound.value)
        @Suppress("UNCHECKED_CAST")
        val inline = sound.value as Map<String, Any?>
        val entries = mutableListOf<Pair<HashNode, HashNode>>(HashNode.StringNode("sound_id") to HashNode.StringNode(inline["sound_name"] as String))
        val range = inline["fixed_range"] as Float?
        if (range != null) entries += HashNode.StringNode("range") to HashNode.of(range)
        return HashNode.MapNode(entries)
    }

    private fun holderSet(value: Any?, registries: Registries?, registry: String): HashNode {
        val set = value as Codecs.IdSet
        val tag = set.tag
        if (tag != null) return HashNode.StringNode("#$tag")
        val ids = set.ids!!
        if (ids.size == 1) return HashNode.StringNode(registryName(registries, registry, ids[0]))
        return HashNode.ListNode(ids.map { HashNode.StringNode(registryName(registries, registry, it)) })
    }

    private fun holder(value: Any?, registries: Registries?, registry: String, check: Boolean): HashNode {
        val holder = value as Codecs.IdOr<*>
        if (holder.id >= 0 || holder.value is String) return HashNode.StringNode(registryName(registries, registry, holder.value ?: holder.id))
        @Suppress("UNCHECKED_CAST")
        val inline = holder.value as Map<String, Any?>
        return when (registry) {
            "trim_material" -> nodeMap("palette_id" to HashNode.of(inline["palette_id"]), "description" to text(inline["description"], registries, check))
            "trim_pattern" -> nodeMap(
                "asset_id" to HashNode.of(inline["asset_id"]),
                "description" to text(inline["description"], registries, check),
                "decal" to HashNode.of(inline["decal"]),
            )
            "instrument" -> nodeMap(
                "sound_event" to sound(inline["sound_event"], registries),
                "use_duration" to HashNode.of(inline["use_duration"]).also { range(inline["use_duration"] as Float, 0.0f, Float.MAX_VALUE) },
                "range" to HashNode.of(inline["range"]).also { range(inline["range"] as Float, 0.0f, Float.MAX_VALUE, inclusiveMin = false) },
                "durability_damage" to (inline["durability_damage"] as Int).also { require(it >= 0) { "Negative durability damage" } }.takeIf { it != 0 }?.let { HashNode.of(it) },
                "description" to text(inline["description"], registries, check),
            )
            "jukebox_song", "painting_variant" -> throw IllegalArgumentException("Inline value of a reference-only holder")
            else -> HashNode.of(inline)
        }
    }

    private val FISH_PATTERNS = mapOf(
        0 to "kob", 256 to "sunstreak", 512 to "snooper", 768 to "dasher", 1024 to "brinely", 1280 to "spotty",
        1 to "flopper", 257 to "stripey", 513 to "glitter", 769 to "blockfish", 1025 to "betty", 1281 to "clayfish",
    )
    private val RABBIT_VARIANTS = mapOf(0 to "brown", 1 to "white", 2 to "black", 3 to "white_splotched", 4 to "gold", 5 to "salt", 99 to "evil")

    /** Id to name of the variants with sparse ids, tropical_fish/pattern and rabbit/variant; the first entry is the fallback of an unknown id. */
    internal fun sparseVariants(type: ResourceLocation): Map<Int, String> = when (type.path) {
        "tropical_fish/pattern" -> FISH_PATTERNS
        "rabbit/variant" -> RABBIT_VARIANTS
        else -> emptyMap()
    }

    private fun variantNode(type: ResourceLocation, id: Int): HashNode {
        val sparse = sparseVariants(type)
        return HashNode.StringNode(if (sparse.isNotEmpty()) sparse[id] ?: sparse.values.first() else variantNames(type).getOrElse(id) { "" })
    }

    private fun template(value: Any?, registries: Registries?, check: Boolean): HashNode {
        val template = value as ItemStackTemplate
        require(template.count in 1..99) { "Template count ${template.count}" }
        val entries = mutableListOf<Pair<HashNode, HashNode>>(HashNode.StringNode("id") to HashNode.StringNode(registryName(registries, "item", template.item)))
        if (template.count != 1) entries += HashNode.StringNode("count") to HashNode.of(template.count)
        val patch = patch(template.components, registries, check)
        if ((patch as HashNode.MapNode).entries.isNotEmpty()) entries += HashNode.StringNode("components") to patch
        return HashNode.MapNode(entries)
    }

    fun patch(components: ItemComponents, registries: Registries?, check: Boolean = true): HashNode {
        val entries = mutableListOf<Pair<HashNode, HashNode>>()
        for ((type, value) in components.added) {
            entries += HashNode.StringNode(type.toString()) to (of(type, value, registries, check) ?: continue)
        }
        for (type in components.removed) {
            if (type.toString() in NO_DATA_FORM) continue
            entries += HashNode.StringNode("!${type}") to HashNode.MapNode(emptyList())
        }
        return HashNode.MapNode(entries)
    }

    private fun enchantments(value: Any?, registries: Registries?): HashNode {
        @Suppress("UNCHECKED_CAST")
        val map = value as Map<Any, Int>
        return HashNode.MapNode(map.map { (id, level) ->
            require(level in 1..255) { "Enchantment level $level" }
            HashNode.StringNode(registryName(registries, "enchantment", id)) to HashNode.of(level)
        })
    }

    private fun blockPredicates(value: Any?, registries: Registries?, check: Boolean): HashNode {
        @Suppress("UNCHECKED_CAST")
        val list = value as List<Map<String, Any?>>
        return if (list.size == 1) blockPredicate(list[0], registries, check) else HashNode.ListNode(list.map { blockPredicate(it, registries, check) })
    }

    private fun blockPredicate(value: Map<String, Any?>, registries: Registries?, check: Boolean): HashNode {
        val entries = mutableListOf<Pair<HashNode, HashNode>>()
        val blocks = value["blocks"] as Codecs.IdSet?
        if (blocks != null) entries += HashNode.StringNode("blocks") to holderSet(blocks, registries, "block")
        @Suppress("UNCHECKED_CAST")
        val state = value["state"] as List<Map<String, Any?>>?
        if (state != null) {
            val properties = LinkedHashMap<String, HashNode>()
            for (property in state) {
                val name = property["name"] as String
                require(name !in properties) { "Duplicate block property $name" }
                properties[name] = if (property["exact"] as Boolean) {
                    HashNode.of(property["value"])
                } else {
                    nodeMap("min" to property["min"]?.let(HashNode::of), "max" to property["max"]?.let(HashNode::of))
                }
            }
            entries += HashNode.StringNode("state") to HashNode.MapNode(properties.map { HashNode.StringNode(it.key) to it.value })
        }
        val nbt = value["nbt"]
        if (nbt != null) entries += HashNode.StringNode("nbt") to HashNode.StringNode(Snbt.write(nbt))
        @Suppress("UNCHECKED_CAST")
        val components = value["components"] as List<Map<String, Any?>>?
        if (!components.isNullOrEmpty()) {
            val mapped = mutableListOf<Pair<HashNode, HashNode>>()
            for (component in components) {
                val type = component["type"] as Int
                val name = registryName(registries, "data_component_type", type)
                val form = of(ResourceLocation.of(name), component["value"], registries, check) ?: continue
                require(mapped.none { (it.first as HashNode.StringNode).value == name }) { "Duplicate component $name" }
                mapped += HashNode.StringNode(name) to form
            }
            entries += HashNode.StringNode("components") to HashNode.MapNode(mapped)
        }
        @Suppress("UNCHECKED_CAST")
        val predicates = value["predicates"] as List<Map<String, Any?>>?
        if (!predicates.isNullOrEmpty()) {
            val mapped = predicates.map { predicate ->
                val direct = predicate["direct"] as Boolean
                val type = predicate["type"] as Int
                if (direct) {
                    val name = DataFormCodec.PREDICATE_TYPES.getOrNull(type) ?: throw IllegalArgumentException("Unknown partial predicate type $type")
                    HashNode.StringNode(name) to HashNode.of(DataFormCodec.partialPredicate(name, predicate["value"], registries, check = check))
                } else {
                    HashNode.StringNode(registryName(registries, "data_component_type", type)) to HashNode.MapNode(emptyList())
                }
            }
            entries += HashNode.StringNode("predicates") to HashNode.MapNode(mapped)
        }
        return HashNode.MapNode(entries)
    }

    private fun attributeModifiers(value: Any?, registries: Registries?, check: Boolean): HashNode = list(value) { modifier ->
        @Suppress("UNCHECKED_CAST")
        val map = modifier as Map<String, Any?>
        val entries = mutableListOf<Pair<HashNode, HashNode>>()
        entries += HashNode.StringNode("type") to HashNode.StringNode(registryName(registries, "attribute", map["attribute"] as Int))
        entries += HashNode.StringNode("id") to HashNode.StringNode(DataFormCodec.identifier(map["id"]))
        entries += HashNode.StringNode("amount") to HashNode.of(map["amount"])
        entries += HashNode.StringNode("operation") to HashNode.StringNode(enumNode(listOf("add_value", "add_multiplied_base", "add_multiplied_total"), map["operation"] as Int).let { (it as HashNode.StringNode).value })
        val slot = enumNode(listOf("any", "mainhand", "offhand", "hand", "feet", "legs", "chest", "head", "armor", "body", "saddle"), map["slot"] as Int).let { (it as HashNode.StringNode).value }
        if (slot != "any") entries += HashNode.StringNode("slot") to HashNode.StringNode(slot)
        when (map["display_type"] as Int) {
            1 -> entries += HashNode.StringNode("display") to nodeMap("type" to HashNode.StringNode("hidden"))
            2 -> entries += HashNode.StringNode("display") to nodeMap("type" to HashNode.StringNode("override"), "value" to text(map["display_value"], registries, check))
        }
        HashNode.MapNode(entries)
    }

    private fun tooltipDisplay(value: Any?, registries: Registries?): HashNode {
        val map = value as Map<String, Any?>
        val entries = mutableListOf<Pair<HashNode, HashNode>>()
        if (!(map["split_lines"] as Boolean)) entries += HashNode.StringNode("split_lines") to HashNode.of(false)
        if (map["hide_tooltip"] as Boolean) entries += HashNode.StringNode("hide_tooltip") to HashNode.of(true)
        @Suppress("UNCHECKED_CAST")
        val hidden = map["hidden_components"] as List<Int>
        if (hidden.isNotEmpty()) entries += HashNode.StringNode("hidden_components") to HashNode.ListNode(
            hidden.map { HashNode.StringNode(registryName(registries, "data_component_type", it)) },
        )
        return HashNode.MapNode(entries)
    }

    private fun tool(value: Any?, registries: Registries?): HashNode {
        val map = value as Map<String, Any?>
        val entries = mutableListOf<Pair<HashNode, HashNode>>()
        @Suppress("UNCHECKED_CAST")
        val rules = map["rules"] as List<Map<String, Any?>>
        entries += HashNode.StringNode("rules") to HashNode.ListNode(rules.map { rule ->
            val ruleEntries = mutableListOf<Pair<HashNode, HashNode>>()
            ruleEntries += HashNode.StringNode("blocks") to holderSet(rule["blocks"], registries, "block")
            (rule["speed"] as Float?)?.let { range(it, 0.0f, Float.MAX_VALUE, inclusiveMin = false); ruleEntries += HashNode.StringNode("speed") to HashNode.of(it) }
            (rule["correct_for_drops"] as Boolean?)?.let { ruleEntries += HashNode.StringNode("correct_for_drops") to HashNode.of(it) }
            HashNode.MapNode(ruleEntries)
        })
        val speed = map["default_mining_speed"] as Float
        if (differs(speed, 1.0f)) entries += HashNode.StringNode("default_mining_speed") to HashNode.of(speed)
        val damage = map["damage_per_block"] as Int
        require(damage >= 0) { "Negative damage per block" }
        if (damage != 1) entries += HashNode.StringNode("damage_per_block") to HashNode.of(damage)
        if (!(map["can_destroy_blocks_in_creative"] as Boolean)) entries += HashNode.StringNode("can_destroy_blocks_in_creative") to HashNode.of(false)
        return HashNode.MapNode(entries)
    }

    private fun equippable(value: Any?, registries: Registries?): HashNode {
        val map = value as Map<String, Any?>
        val entries = mutableListOf<Pair<HashNode, HashNode>>()
        @Suppress("UNCHECKED_CAST")
        val slot = enumNode(listOf("mainhand", "feet", "legs", "chest", "head", "offhand", "body", "saddle"), map["slot"] as Int).let { (it as HashNode.StringNode).value }
        entries += HashNode.StringNode("slot") to HashNode.StringNode(slot)
        (map["equip_sound"] as Codecs.IdOr<*>?)?.let { entries += HashNode.StringNode("equip_sound") to sound(it, registries) }
        (map["asset_id"] as String?)?.let { entries += HashNode.StringNode("asset_id") to HashNode.StringNode(DataFormCodec.identifier(it)) }
        (map["camera_overlay"] as String?)?.let { entries += HashNode.StringNode("camera_overlay") to HashNode.StringNode(DataFormCodec.identifier(it)) }
        (map["allowed_entities"] as Codecs.IdSet?)?.let { entries += HashNode.StringNode("allowed_entities") to holderSet(it, registries, "entity_type") }
        if (!(map["dispensable"] as Boolean)) entries += HashNode.StringNode("dispensable") to HashNode.of(false)
        if (!(map["swappable"] as Boolean)) entries += HashNode.StringNode("swappable") to HashNode.of(false)
        if (!(map["damage_on_hurt"] as Boolean)) entries += HashNode.StringNode("damage_on_hurt") to HashNode.of(false)
        if (map["equip_on_interact"] as Boolean) entries += HashNode.StringNode("equip_on_interact") to HashNode.of(true)
        if (map["can_be_sheared"] as Boolean) entries += HashNode.StringNode("can_be_sheared") to HashNode.of(true)
        (map["shearing_sound"] as Codecs.IdOr<*>?)?.let { entries += HashNode.StringNode("shearing_sound") to sound(it, registries) }
        return HashNode.MapNode(entries)
    }

    private fun piercingWeapon(value: Any?, registries: Registries?): HashNode {
        val map = value as Map<String, Any?>
        val entries = mutableListOf<Pair<HashNode, HashNode>>()
        if (!(map["deals_knockback"] as Boolean)) entries += HashNode.StringNode("deals_knockback") to HashNode.of(false)
        if (map["dismounts"] as Boolean) entries += HashNode.StringNode("dismounts") to HashNode.of(true)
        (map["sound"] as Codecs.IdOr<*>?)?.let { entries += HashNode.StringNode("sound") to sound(it, registries) }
        (map["hit_sound"] as Codecs.IdOr<*>?)?.let { entries += HashNode.StringNode("hit_sound") to sound(it, registries) }
        return HashNode.MapNode(entries)
    }

    private fun kineticWeapon(value: Any?, registries: Registries?): HashNode {
        val map = value as Map<String, Any?>
        val entries = mutableListOf<Pair<HashNode, HashNode>>()
        val cooldown = map["contact_cooldown_ticks"] as Int
        require(cooldown >= 0 && map["delay_ticks"] as Int >= 0) { "Negative kinetic ticks" }
        if (cooldown != 10) entries += HashNode.StringNode("contact_cooldown_ticks") to HashNode.of(cooldown)
        val delay = map["delay_ticks"] as Int
        if (delay != 0) entries += HashNode.StringNode("delay_ticks") to HashNode.of(delay)
        for (key in listOf("dismount_conditions", "knockback_conditions", "damage_conditions")) {
            @Suppress("UNCHECKED_CAST")
            val conditions = map[key] as Map<String, Any?>?
            if (conditions == null) continue
            val conditionEntries = mutableListOf<Pair<HashNode, HashNode>>()
            val ticks = conditions["max_duration_ticks"] as Int
            require(ticks >= 0) { "Negative kinetic ticks" }
            conditionEntries += HashNode.StringNode("max_duration_ticks") to HashNode.of(ticks)
            val speed = conditions["min_speed"] as Float
            if (differs(speed, 0.0f)) conditionEntries += HashNode.StringNode("min_speed") to HashNode.of(speed)
            val relative = conditions["min_relative_speed"] as Float
            if (differs(relative, 0.0f)) conditionEntries += HashNode.StringNode("min_relative_speed") to HashNode.of(relative)
            entries += HashNode.StringNode(key) to HashNode.MapNode(conditionEntries)
        }
        val forward = map["forward_movement"] as Float
        if (differs(forward, 0.0f)) entries += HashNode.StringNode("forward_movement") to HashNode.of(forward)
        val multiplier = map["damage_multiplier"] as Float
        if (differs(multiplier, 1.0f)) entries += HashNode.StringNode("damage_multiplier") to HashNode.of(multiplier)
        (map["sound"] as Codecs.IdOr<*>?)?.let { entries += HashNode.StringNode("sound") to sound(it, registries) }
        (map["hit_sound"] as Codecs.IdOr<*>?)?.let { entries += HashNode.StringNode("hit_sound") to sound(it, registries) }
        return HashNode.MapNode(entries)
    }

    private fun blocksAttacks(value: Any?, registries: Registries?): HashNode {
        val map = value as Map<String, Any?>
        val entries = mutableListOf<Pair<HashNode, HashNode>>()
        val delay = map["block_delay_seconds"] as Float
        range(delay, 0.0f, Float.MAX_VALUE)
        if (differs(delay, 0.0f)) entries += HashNode.StringNode("block_delay_seconds") to HashNode.of(delay)
        val scale = map["disable_cooldown_scale"] as Float
        range(scale, 0.0f, Float.MAX_VALUE)
        if (differs(scale, 1.0f)) entries += HashNode.StringNode("disable_cooldown_scale") to HashNode.of(scale)
        @Suppress("UNCHECKED_CAST")
        val reductions = map["damage_reductions"] as List<Map<String, Any?>>
        if (differs(reductions, listOf(mapOf("horizontal_blocking_angle" to 90.0f, "type" to null, "base" to 0.0f, "factor" to 1.0f)))) {
            entries += HashNode.StringNode("damage_reductions") to HashNode.ListNode(reductions.map { reduction ->
                val reductionEntries = mutableListOf<Pair<HashNode, HashNode>>()
                val angle = reduction["horizontal_blocking_angle"] as Float
                range(angle, 0.0f, Float.MAX_VALUE, inclusiveMin = false)
                if (differs(angle, 90.0f)) reductionEntries += HashNode.StringNode("horizontal_blocking_angle") to HashNode.of(angle)
                (reduction["type"] as Codecs.IdSet?)?.let { reductionEntries += HashNode.StringNode("type") to holderSet(it, registries, "damage_type") }
                reductionEntries += HashNode.StringNode("base") to HashNode.of(reduction["base"])
                reductionEntries += HashNode.StringNode("factor") to HashNode.of(reduction["factor"])
                HashNode.MapNode(reductionEntries)
            })
        }
        val threshold = map["item_damage_threshold"] as Float
        val itemBase = map["item_damage_base"] as Float
        val itemFactor = map["item_damage_factor"] as Float
        range(threshold, 0.0f, Float.MAX_VALUE)
        if (differs(listOf(threshold, itemBase, itemFactor), listOf(1.0f, 0.0f, 1.0f))) {
            entries += HashNode.StringNode("item_damage") to HashNode.MapNode(listOf(
                HashNode.StringNode("threshold") to HashNode.of(threshold),
                HashNode.StringNode("base") to HashNode.of(itemBase),
                HashNode.StringNode("factor") to HashNode.of(itemFactor),
            ))
        }
        (map["bypassed_by"] as Codecs.IdSet?)?.let { entries += HashNode.StringNode("bypassed_by") to holderSet(it, registries, "damage_type") }
        (map["block_sound"] as Codecs.IdOr<*>?)?.let { entries += HashNode.StringNode("block_sound") to sound(it, registries) }
        (map["disabled_sound"] as Codecs.IdOr<*>?)?.let { entries += HashNode.StringNode("disabled_sound") to sound(it, registries) }
        return HashNode.MapNode(entries)
    }

    private fun consumable(value: Any?, registries: Registries?): HashNode {
        val map = value as Map<String, Any?>
        val entries = mutableListOf<Pair<HashNode, HashNode>>()
        val seconds = map["consume_seconds"] as Float
        range(seconds, 0.0f, Float.MAX_VALUE)
        if (differs(seconds, 1.6f)) entries += HashNode.StringNode("consume_seconds") to HashNode.of(seconds)
        val animation = enumNode(listOf("none", "eat", "drink", "block", "bow", "trident", "crossbow", "spyglass", "toot_horn", "brush", "bundle", "spear"), map["animation"] as Int)
        if ((animation as HashNode.StringNode).value != "eat") entries += HashNode.StringNode("animation") to animation
        (map["sound"] as Codecs.IdOr<*>?)?.let { entries += HashNode.StringNode("sound") to sound(it, registries) }
        if (!(map["has_consume_particles"] as Boolean)) entries += HashNode.StringNode("has_consume_particles") to HashNode.of(false)
        @Suppress("UNCHECKED_CAST")
        val effects = map["effects"] as List<Map<String, Any?>>
        if (effects.isNotEmpty()) entries += HashNode.StringNode("on_consume_effects") to consumeEffects(effects, registries)
        return HashNode.MapNode(entries)
    }

    private fun deathProtection(value: Any?, registries: Registries?): HashNode {
        val map = value as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val effects = map["death_effects"] as List<Map<String, Any?>>
        return if (effects.isEmpty()) HashNode.MapNode(emptyList()) else HashNode.MapNode(listOf(
            HashNode.StringNode("death_effects") to consumeEffects(effects, registries),
        ))
    }

    private fun consumeEffects(value: List<Map<String, Any?>>, registries: Registries?): HashNode =
        HashNode.ListNode(value.map { consumeEffect(it, registries) })

    private fun consumeEffect(value: Map<String, Any?>, registries: Registries?): HashNode {
        val type = value["type"] as Int
        val name = listOf("apply_effects", "remove_effects", "clear_all_effects", "teleport_randomly", "play_sound")[type]
        val entries = mutableListOf<Pair<HashNode, HashNode>>(HashNode.StringNode("type") to HashNode.StringNode("minecraft:$name"))
        when (type) {
            0 -> {
                @Suppress("UNCHECKED_CAST")
                val effects = value["effects"] as List<Map<String, Any?>>
                entries += HashNode.StringNode("effects") to HashNode.ListNode(effects.map { potionEffect(it, registries) })
                val probability = value["probability"] as Float
                range(probability, 0.0f, 1.0f)
                if (differs(probability, 1.0f)) entries += HashNode.StringNode("probability") to HashNode.of(probability)
            }

            1 -> entries += HashNode.StringNode("effects") to holderSet(value["effects"], registries, "mob_effect")
            2 -> {}
            3 -> {
                val diameter = value["diameter"] as Float
                range(diameter, 0.0f, Float.MAX_VALUE, inclusiveMin = false)
                if (differs(diameter, 16.0f)) entries += HashNode.StringNode("diameter") to HashNode.of(diameter)
                if (!(value["directional_particles"] as Boolean)) entries += HashNode.StringNode("directional_particles") to HashNode.of(false)
            }

            4 -> entries += HashNode.StringNode("sound") to sound(value["sound"], registries)
        }
        return HashNode.MapNode(entries)
    }

    private fun customModelData(value: Any?): HashNode {
        val lists = DataFormCodec.customModelData(value).filterValues { it.isNotEmpty() }
        return HashNode.MapNode(lists.map { (key, list) -> HashNode.StringNode(key) to HashNode.of(list) })
    }

    private fun potionContents(value: Any?, registries: Registries?): HashNode {
        val map = value as Map<String, Any?>
        val entries = mutableListOf<Pair<HashNode, HashNode>>()
        (map["potion_id"] as Int?)?.let { entries += HashNode.StringNode("potion") to HashNode.StringNode(registryName(registries, "potion", it)) }
        (map["custom_color"] as Int?)?.let { entries += HashNode.StringNode("custom_color") to HashNode.of(it) }
        @Suppress("UNCHECKED_CAST")
        val effects = map["custom_effects"] as List<Map<String, Any?>>
        if (effects.isNotEmpty()) entries += HashNode.StringNode("custom_effects") to HashNode.ListNode(effects.map { potionEffect(it, registries) })
        (map["custom_name"] as String?)?.let { entries += HashNode.StringNode("custom_name") to HashNode.of(it) }
        return HashNode.MapNode(entries)
    }

    /** Potion effect (protocol/item-components, data form rules): the id, then the details, with `show_icon` always written. */
    private fun potionEffect(value: Map<String, Any?>, registries: Registries?): HashNode {
        @Suppress("UNCHECKED_CAST")
        val details = effectDetails(value["details"] as Map<String, Any?>)
        return HashNode.MapNode(listOf(HashNode.StringNode("id") to HashNode.StringNode(registryName(registries, "mob_effect", value["type_id"] as Int))) + details.entries)
    }

    private fun effectDetails(value: Map<String, Any?>): HashNode.MapNode {
        val entries = mutableListOf<Pair<HashNode, HashNode>>()
        val amplifier = value["amplifier"] as Int
        if (amplifier != 0) entries += HashNode.StringNode("amplifier") to HashNode.ByteNode(amplifier.toByte())
        val duration = value["duration"] as Int
        if (duration != 0) entries += HashNode.StringNode("duration") to HashNode.of(duration)
        if (value["ambient"] as Boolean) entries += HashNode.StringNode("ambient") to HashNode.of(true)
        if (!(value["show_particles"] as Boolean)) entries += HashNode.StringNode("show_particles") to HashNode.of(false)
        entries += HashNode.StringNode("show_icon") to HashNode.of(value["show_icon"] as Boolean)
        @Suppress("UNCHECKED_CAST")
        (value["hidden_effect"] as Map<String, Any?>?)?.let { entries += HashNode.StringNode("hidden_effect") to effectDetails(it) }
        return HashNode.MapNode(entries)
    }

    private fun writtenBook(value: Any?, registries: Registries?, check: Boolean): HashNode {
        val map = value as Map<String, Any?>
        val entries = mutableListOf<Pair<HashNode, HashNode>>()
        entries += HashNode.StringNode("title") to filterable(map["title"], ItemComponentCodecs.BOOK_TITLE_LIMIT)
        entries += HashNode.StringNode("author") to HashNode.of(map["author"] as String)
        val generation = map["generation"] as Int
        require(generation in 0..3) { "Generation $generation outside 0..3" }
        if (generation != 0) entries += HashNode.StringNode("generation") to HashNode.of(generation)
        @Suppress("UNCHECKED_CAST")
        val pages = map["pages"] as List<Map<String, Any?>>
        if (pages.isNotEmpty()) entries += HashNode.StringNode("pages") to HashNode.ListNode(pages.map { filterableText(it, registries, check) })
        if (map["resolved"] as Boolean) entries += HashNode.StringNode("resolved") to HashNode.of(true)
        return HashNode.MapNode(entries)
    }

    private fun filterable(value: Any?, max: Int? = null): HashNode {
        val map = value as Map<String, Any?>
        if (max != null) {
            require((map["raw"] as String).length <= max && ((map["filtered"] as String?)?.length ?: 0) <= max) { "String too long" }
        }
        return nodeMap("raw" to HashNode.of(map["raw"]), "filtered" to map["filtered"]?.let { HashNode.of(it) })
    }

    private fun filterableText(value: Any?, registries: Registries?, check: Boolean): HashNode {
        val map = value as Map<String, Any?>
        return nodeMap("raw" to text(map["raw"], registries, check), "filtered" to map["filtered"]?.let { text(it, registries, check) })
    }

    private fun entityData(value: Any?, registries: Registries?, typeKey: String): HashNode {
        @Suppress("UNCHECKED_CAST")
        val map = value as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val data = LinkedHashMap(map["data"] as Map<String, Any>)
        data["id"] = registryName(registries, if (typeKey == "entity_type") "entity_type" else "block_entity_type", map[typeKey] as Int)
        return HashNode.of(data)
    }

    private fun lodestone(value: Any?): HashNode {
        val map = value as Map<String, Any?>
        val entries = mutableListOf<Pair<HashNode, HashNode>>()
        if (map["has_global_position"] as Boolean) {
            val position = map["position"] as Long
            entries += HashNode.StringNode("target") to HashNode.MapNode(listOf(
                HashNode.StringNode("dimension") to HashNode.StringNode(map["dimension"] as String),
                HashNode.StringNode("pos") to HashNode.IntListNode(intArrayOf((position shr 38).toInt(), (position shl 52 shr 52).toInt(), (position shl 26 shr 38).toInt())),
            ))
        }
        if (!(map["tracked"] as Boolean)) entries += HashNode.StringNode("tracked") to HashNode.of(false)
        return HashNode.MapNode(entries)
    }

    private fun fireworkExplosion(value: Any?): HashNode {
        val map = value as Map<String, Any?>
        val entries = mutableListOf<Pair<HashNode, HashNode>>()
        val shape = enumNode(ItemComponentCodecs.FIREWORK_SHAPES, map["shape"] as Int).let { (it as HashNode.StringNode).value }
        entries += HashNode.StringNode("shape") to HashNode.StringNode(shape)
        @Suppress("UNCHECKED_CAST")
        val colors = map["colors"] as List<Int>
        if (colors.isNotEmpty()) entries += HashNode.StringNode("colors") to HashNode.ListNode(colors.map { HashNode.of(it) })
        @Suppress("UNCHECKED_CAST")
        val fade = map["fade_colors"] as List<Int>
        if (fade.isNotEmpty()) entries += HashNode.StringNode("fade_colors") to HashNode.ListNode(fade.map { HashNode.of(it) })
        if (map["has_trail"] as Boolean) entries += HashNode.StringNode("has_trail") to HashNode.of(true)
        if (map["has_twinkle"] as Boolean) entries += HashNode.StringNode("has_twinkle") to HashNode.of(true)
        return HashNode.MapNode(entries)
    }

    private fun fireworks(value: Any?): HashNode {
        val map = value as Map<String, Any?>
        val entries = mutableListOf<Pair<HashNode, HashNode>>()
        val duration = map["flight_duration"] as Int
        if (duration != 0) {
            require(duration <= 255) { "Fireworks duration $duration above 255" }
            entries += HashNode.StringNode("flight_duration") to HashNode.ByteNode(duration.toByte())
        }
        @Suppress("UNCHECKED_CAST")
        val explosions = map["explosions"] as List<Any?>
        require(explosions.size <= 256) { "Too many fireworks explosions" }
        if (explosions.isNotEmpty()) entries += HashNode.StringNode("explosions") to HashNode.ListNode(explosions.map { fireworkExplosion(it) })
        return HashNode.MapNode(entries)
    }

    private fun profile(value: Any?, check: Boolean): HashNode {
        val map = value as Map<String, Any?>
        val entries = mutableListOf<Pair<HashNode, HashNode>>()
        val complete = map["complete"] as Boolean
        if (complete) {
            entries += HashNode.StringNode("id") to uuid(map["uuid"] as UUID)
            val name = DataFormCodec.profileName(map["name"])
            entries += HashNode.StringNode("name") to HashNode.StringNode(name)
        } else {
            (map["name"] as String?)?.let {
                entries += HashNode.StringNode("name") to HashNode.StringNode(DataFormCodec.profileName(it))
            }
            (map["uuid"] as UUID?)?.let { entries += HashNode.StringNode("id") to uuid(it) }
        }
        val properties = DataFormCodec.profileProperties(map["properties"] ?: emptyList<Any>(), check = false).also { if (check) DataFormCodec.checkProfileProperties(it) }
        if (properties.isNotEmpty()) {
            entries += HashNode.StringNode("properties") to HashNode.ListNode(properties.map { property ->
                val propertyEntries = mutableListOf<Pair<HashNode, HashNode>>()
                propertyEntries += HashNode.StringNode("name") to HashNode.of(property["name"])
                propertyEntries += HashNode.StringNode("value") to HashNode.of(property["value"])
                (property["signature"] as String?)?.let { propertyEntries += HashNode.StringNode("signature") to HashNode.of(it) }
                HashNode.MapNode(propertyEntries)
            })
        }
        (map["body"] as String?)?.let { entries += HashNode.StringNode("texture") to HashNode.StringNode(DataFormCodec.identifier(it)) }
        (map["cape"] as String?)?.let { entries += HashNode.StringNode("cape") to HashNode.StringNode(DataFormCodec.identifier(it)) }
        (map["elytra"] as String?)?.let { entries += HashNode.StringNode("elytra") to HashNode.StringNode(DataFormCodec.identifier(it)) }
        (map["model"] as Boolean?)?.let { entries += HashNode.StringNode("model") to HashNode.StringNode(if (it) "slim" else "wide") }
        return HashNode.MapNode(entries)
    }

    private fun uuid(value: UUID): HashNode = HashNode.IntListNode(DataFormCodec.uuidInts(value))

    private fun potDecorations(value: Any?, registries: Registries?, check: Boolean): HashNode {
        val map = value as Map<String, Any?>
        val entries = mutableListOf<Pair<HashNode, HashNode>>()
        for (key in listOf("back", "left", "right", "front")) {
            (map[key] as ItemStackTemplate?)?.let { entries += HashNode.StringNode(key) to template(it, registries, check) }
        }
        return HashNode.MapNode(entries)
    }

    private fun container(value: Any?, registries: Registries?, check: Boolean): HashNode {
        @Suppress("UNCHECKED_CAST")
        val slots = value as List<ItemStackTemplate?>
        val entries = slots.mapIndexedNotNull { index, template ->
            if (template == null) null else HashNode.MapNode(listOf(
                HashNode.StringNode("slot") to HashNode.of(index),
                HashNode.StringNode("item") to template(template, registries, check),
            ))
        }
        return HashNode.ListNode(entries)
    }

    private fun bees(value: Any?, registries: Registries?): HashNode = list(value) { bee ->
        @Suppress("UNCHECKED_CAST")
        val map = bee as Map<String, Any?>
        val entries = mutableListOf<Pair<HashNode, HashNode>>()
        entries += HashNode.StringNode("entity_data") to entityData(mapOf("entity_type" to map["entity_type"], "data" to map["entity_data"]), registries, "entity_type")
        entries += HashNode.StringNode("ticks_in_hive") to HashNode.of(map["ticks_in_hive"])
        entries += HashNode.StringNode("min_ticks_in_hive") to HashNode.of(map["min_ticks_in_hive"])
        HashNode.MapNode(entries)
    }

    private fun resolvableInt(value: Any?): HashNode = if (value is Int) HashNode.of(value) else HashNode.StringNode(value as String)
    private fun resolvableFloat(value: Any?): HashNode = if (value is Float) HashNode.of(value) else HashNode.StringNode(value as String)

    private fun signText(value: Any?, registries: Registries?, check: Boolean): HashNode {
        val map = value as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val messages = map["messages"] as List<Any?>
        require(messages.size == 4) { "Sign text needs 4 lines" }
        @Suppress("UNCHECKED_CAST")
        val filtered = map["filtered_messages"] as List<Any?>?
        if (filtered != null) require(filtered.size == 4) { "Filtered sign text needs 4 lines" }
        val entries = mutableListOf<Pair<HashNode, HashNode>>()
        entries += HashNode.StringNode("messages") to HashNode.ListNode(messages.map { text(it, registries, check) })
        if (filtered != null && filtered != messages) entries += HashNode.StringNode("filtered_messages") to HashNode.ListNode(filtered.map { text(it, registries, check) })
        entries += HashNode.StringNode("color") to enumNode(DYE_COLORS, map["color"] as Int)
        entries += HashNode.StringNode("has_glowing_text") to HashNode.of(map["has_glowing_text"])
        return HashNode.MapNode(entries)
    }

    private fun ItemDefaultsEquals(value: Any?, default: Any?): Boolean = org.libreblock.data.container.stack.ItemDefaults.equals(value, default)

    val DYE_COLORS = listOf("white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black")

    internal fun variantNames(type: ResourceLocation): List<String> = when (type.path) {
        "fox/variant" -> listOf("red", "snow")
        "salmon/size" -> listOf("small", "medium", "large")
        "parrot/variant" -> listOf("red_blue", "blue", "green", "yellow_blue", "gray")
        "mooshroom/variant" -> listOf("red", "brown")
        "horse/variant" -> listOf("white", "creamy", "chestnut", "brown", "black", "gray", "dark_brown")
        "llama/variant" -> listOf("creamy", "white", "brown", "gray")
        "axolotl/variant" -> listOf("lucy", "wild", "gold", "cyan", "blue")
        else -> emptyList()
    }
}
