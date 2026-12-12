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

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.AbstractRegistry
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.codec.ItemComponentCodecs
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.libreblock.util.nbt.Snbt
import java.util.*

/** The `minecraft:component` condition's data component predicates (spec other/gaps-8 statements 25 to 29). */
object ItemComponentPredicates {
    val TYPES = setOf(
        "damage", "enchantments", "stored_enchantments", "potion_contents", "custom_data", "container", "bundle_contents", "firework_explosion",
        "fireworks", "writable_book_content", "written_book_content", "attribute_modifiers", "trim", "jukebox_playable", "villager/variant",
    ).map { minecraft(it) }.toSet()

    private val SHAPES = listOf("small_ball", "large_ball", "star", "creeper", "burst")
    private val OPERATIONS = listOf("add_value", "add_multiplied_base", "add_multiplied_total")
    private val SLOT_GROUPS = listOf("any", "mainhand", "offhand", "hand", "feet", "legs", "chest", "head", "armor", "body", "saddle")

    /** Statement 25: a predicate type id first, then a component type id in the presence form. */
    fun parse(predicate: ResourceLocation, value: Any?): ItemConditionProperty.ComponentPredicate {
        if (predicate in TYPES) return ItemConditionProperty.ComponentPredicate(predicate, if (predicate.path == "custom_data") customData(value) else value, false)
        if (predicate.toString() !in ItemComponentCodecs.CODECS) throw ItemDefinitionParseException("Unknown component predicate: $predicate")
        return ItemConditionProperty.ComponentPredicate(predicate, value, true)
    }

    /** `minecraft:custom_data` takes the SNBT text of a compound, or a compound. */
    private fun customData(value: Any?): Map<*, *> = when (value) {
        is String -> try {
            Snbt.read(value) as? Map<*, *>
        } catch (error: Exception) {
            throw ItemDefinitionParseException("Invalid custom_data predicate: ${error.message}")
        } ?: throw ItemDefinitionParseException("custom_data predicate is not a compound: $value")

        is Map<*, *> -> value
        else -> throw ItemDefinitionParseException("Invalid custom_data predicate: $value")
    }

    /** Statement 26: matching reads the stack's effective components. */
    fun matches(predicate: ResourceLocation, value: Any?, presence: Boolean, stack: ItemStack, registries: Registries?): Boolean {
        if (presence) return ItemStackComponents.has(stack, predicate, false, registries)
        if (predicate.path == "custom_data") return partial(value, ItemStackComponents.get(stack, predicate, registries) ?: emptyMap<String, Any>())
        val component = when (predicate.path) {
            "damage" -> ItemStackComponents.damage(stack)
            else -> ItemStackComponents.get(stack, predicate, registries)
        } ?: return false
        val map = value as? Map<*, *>
        return when (predicate.path) {
            "damage" -> {
                val damage = (component as Number).toInt()
                intBounds(map?.get("durability"), (ItemStackComponents.maxDamage(stack) ?: 0) - damage) && intBounds(map?.get("damage"), damage)
            }

            "enchantments", "stored_enchantments" -> enchantments(value as? List<*> ?: return false, component as? Map<*, *> ?: return false, registries)
            "potion_contents" -> potion(map ?: return false, component as? Map<*, *> ?: return false, registries)
            "container" -> collection(map?.get("items"), (component as? List<*> ?: return false).filterNotNull()) { test, element -> item(test, element, registries) }
            "bundle_contents" -> collection(map?.get("items"), component as? List<*> ?: return false) { test, element -> item(test, element, registries) }
            "firework_explosion" -> explosion(map ?: return false, component as? Map<*, *> ?: return false)
            "fireworks" -> {
                val fireworks = component as? Map<*, *> ?: return false
                intBounds(map?.get("flight_duration"), (fireworks["flight_duration"] as? Number)?.toInt() ?: 0) &&
                    collection(map?.get("explosions"), fireworks["explosions"] as? List<*> ?: emptyList<Any>()) { test, element -> explosion(test as? Map<*, *> ?: return@collection false, element as? Map<*, *> ?: return@collection false) }
            }

            "writable_book_content" -> collection(map?.get("pages"), (component as? Map<*, *>)?.get("pages") as? List<*> ?: emptyList<Any>()) { test, page -> (page as? Map<*, *>)?.get("raw") == test }
            "written_book_content" -> writtenBook(map ?: return false, component as? Map<*, *> ?: return false)
            "attribute_modifiers" -> collection(map?.get("modifiers"), component as? List<*> ?: return false) { test, modifier -> modifier(test as? Map<*, *> ?: return@collection false, modifier as? Map<*, *> ?: return@collection false, registries) }
            "trim" -> {
                val trim = component as? Map<*, *> ?: return false
                (map?.get("material") == null || member(map["material"], trim["material"], registries, "trim_material")) && (map?.get("pattern") == null || member(map["pattern"], trim["pattern"], registries, "trim_pattern"))
            }

            "jukebox_playable" -> map?.get("song") == null || member(map["song"], component, registries, "jukebox_song")
            "villager/variant" -> member(value, component, registries, "villager_type")
            else -> false
        }
    }

    /** Statement 27.1. */
    fun intBounds(bounds: Any?, value: Int): Boolean = when (bounds) {
        null -> true
        is Number -> value == bounds.toInt()
        is Map<*, *> -> ((bounds["min"] as? Number)?.toInt()?.let { it <= value } ?: true) && ((bounds["max"] as? Number)?.toInt()?.let { value <= it } ?: true)
        else -> false
    }

    /** Statement 27.1: a not-a-number value matches any double bounds. */
    fun doubleBounds(bounds: Any?, value: Double): Boolean = when {
        bounds == null || value.isNaN() -> true
        bounds is Number -> value == bounds.toDouble()
        bounds is Map<*, *> -> ((bounds["min"] as? Number)?.toDouble()?.let { it <= value } ?: true) && ((bounds["max"] as? Number)?.toDouble()?.let { value <= it } ?: true)
        else -> false
    }

    /** Statement 27.3: every present part must hold. */
    fun <T> collection(predicate: Any?, elements: List<T>, test: (Any?, T) -> Boolean): Boolean {
        val map = predicate as? Map<*, *> ?: return true
        (map["contains"] as? List<*>)?.let { contains -> if (!contains.all { wanted -> elements.any { test(wanted, it) } }) return false }
        (map["count"] as? List<*>)?.let { counts ->
            for (entry in counts) {
                val entry = entry as? Map<*, *> ?: return false
                if (!intBounds(entry["count"], elements.count { test(entry["test"], it) })) return false
            }
        }
        return intBounds(map["size"], elements.size)
    }

    private fun name(element: Any?, registry: AbstractRegistry<*>?): ResourceLocation? = when (element) {
        is ResourceLocation -> element
        is String -> ResourceLocation.of(element)
        is Identified -> element.identifier
        is Codecs.IdOr<*> -> if (element.id >= 0) name(element.id, registry) else null
        is Int -> (registry?.getOrNull(element) as? Identified)?.identifier ?: (registry?.getOrNull(element) as? ResourceLocation)
        else -> null
    }

    /** Statement 27.2: an id or a list of ids holds exactly those elements; an inline value is never a member. Tags are not resolved here. */
    fun member(set: Any?, element: Any?, registries: Registries?, registry: String): Boolean {
        val name = name(element, registries?.registries?.get(minecraft(registry))) ?: return false
        return when (set) {
            is String -> !set.startsWith("#") && ResourceLocation.of(set) == name
            is List<*> -> set.any { it is String && ResourceLocation.of(it) == name }
            else -> false
        }
    }

    private fun enchantments(entries: List<*>, levels: Map<*, *>, registries: Registries?): Boolean = entries.all { entry ->
        val entry = entry as? Map<*, *> ?: return@all false
        val filter = entry["enchantments"]
        val bounds = entry["levels"]
        when {
            filter != null -> levels.any { (enchantment, level) -> member(filter, enchantment, registries, "enchantment") && (level as Number).toInt() >= 1 && intBounds(bounds, level.toInt()) }
            bounds != null -> levels.values.any { intBounds(bounds, (it as Number).toInt()) }
            else -> levels.isNotEmpty()
        }
    }

    private fun potion(predicate: Map<*, *>, contents: Map<*, *>, registries: Registries?): Boolean {
        predicate["potions"]?.let { if (!member(it, contents["potion_id"] ?: return false, registries, "potion")) return false }
        val effects = contents["custom_effects"] as? List<*> ?: emptyList<Any>()
        return collection(predicate["effects"], effects) { test, effect -> effect(test as? Map<*, *> ?: return@collection false, effect as? Map<*, *> ?: return@collection false, registries) }
    }

    private fun effect(map: Map<*, *>, effect: Map<*, *>, registries: Registries?): Boolean {
        val details = effect["details"] as? Map<*, *> ?: return false
        val id = name(effect["type_id"], registries?.registries?.get(minecraft("mob_effect"))) ?: return false
        val wanted = map.entries.firstOrNull { ResourceLocation.of(it.key.toString()) == id }?.value as? Map<*, *> ?: return false
        return intBounds(wanted["amplifier"], (details["amplifier"] as Number).toInt()) && intBounds(wanted["duration"], (details["duration"] as Number).toInt()) &&
            (wanted["ambient"] == null || wanted["ambient"] == details["ambient"]) && (wanted["visible"] == null || wanted["visible"] == details["show_particles"])
    }

    /** Statement 27.4 over an element of a container or bundle. */
    private fun item(test: Any?, element: Any?, registries: Registries?): Boolean {
        val test = test as? Map<*, *> ?: return false
        val stack = when (element) {
            is ItemStack -> element
            is ItemStackTemplate -> registries?.item?.getOrNull(element.item)?.let { ItemStack(it, element.count, components = element.components) }
            else -> null
        } ?: return false
        test["items"]?.let { if (!member(it, stack.item, registries, "item")) return false }
        if (!intBounds(test["count"], stack.count)) return false
        (test["components"] as? Map<*, *>)?.let { components ->
            for ((id, value) in components) if (ItemStackComponents.get(stack, ResourceLocation.of(id.toString()), registries)?.let { it == value } != true) return false
        }
        (test["predicates"] as? Map<*, *>)?.let { predicates ->
            for ((id, value) in predicates) {
                val parsed = parse(ResourceLocation.of(id.toString()), value)
                if (!matches(parsed.predicate, parsed.value, parsed.presence, stack, registries)) return false
            }
        }
        return true
    }

    private fun explosion(predicate: Map<*, *>, explosion: Map<*, *>): Boolean {
        predicate["shape"]?.let { if (SHAPES.getOrNull((explosion["shape"] as? Number)?.toInt() ?: -1) != it.toString().removePrefix("minecraft:")) return false }
        predicate["has_twinkle"]?.let { if (explosion["has_twinkle"] != it) return false }
        predicate["has_trail"]?.let { if (explosion["has_trail"] != it) return false }
        return true
    }

    private fun writtenBook(predicate: Map<*, *>, book: Map<*, *>): Boolean {
        predicate["author"]?.let { if (book["author"] != it) return false }
        predicate["title"]?.let { if ((book["title"] as? Map<*, *>)?.get("raw") != it) return false }
        if (!intBounds(predicate["generation"], (book["generation"] as? Number)?.toInt() ?: 0)) return false
        predicate["resolved"]?.let { if (book["resolved"] != it) return false }
        return collection(predicate["pages"], book["pages"] as? List<*> ?: emptyList<Any>()) { test, page -> text((page as? Map<*, *>)?.get("raw")) == text(test) }
    }

    private fun text(value: Any?) = when (value) {
        null -> null
        is ChatComponent -> value.legacy
        else -> ChatComponent.of(value).legacy
    }

    private fun modifier(predicate: Map<*, *>, modifier: Map<*, *>, registries: Registries?): Boolean {
        predicate["attribute"]?.let { if (!member(it, modifier["attribute"], registries, "attribute")) return false }
        predicate["id"]?.let { if (ResourceLocation.of(it.toString()) != ResourceLocation.of(modifier["id"].toString())) return false }
        if (!doubleBounds(predicate["amount"], (modifier["amount"] as Number).toDouble())) return false
        predicate["operation"]?.let { if (OPERATIONS.getOrNull((modifier["operation"] as Number).toInt()) != it) return false }
        predicate["slot"]?.let { if (SLOT_GROUPS.getOrNull((modifier["slot"] as Number).toInt()) != it) return false }
        return true
    }

    /** Statement 29: partial NBT match of [expected] against [actual]. */
    fun partial(expected: Any?, actual: Any?): Boolean {
        if (actual == null) return false
        return when (expected) {
            is Map<*, *> -> actual is Map<*, *> && expected.all { (key, value) -> key in actual && partial(value, actual[key]) }
            is List<*> -> actual is List<*> && if (expected.isEmpty()) actual.isEmpty() else actual.size >= expected.size && expected.all { wanted -> actual.any { partial(wanted, it) } }
            else -> expected?.javaClass == actual.javaClass && Objects.deepEquals(expected, actual)
        }
    }
}
