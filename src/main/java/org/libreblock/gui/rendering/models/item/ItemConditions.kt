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
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.protocol.protocol.buffers.codec.Codecs

sealed interface ItemConditionProperty {
    fun test(ctx: ItemResolveContext): Boolean

    data class CustomModelData(val index: Int = 0) : ItemConditionProperty {
        override fun test(ctx: ItemResolveContext): Boolean {
            val cmd = ItemStackComponents.get(ctx.stack, ItemStackComponents.CUSTOM_MODEL_DATA, ctx.registries) as? Map<*, *>
            val flags = cmd?.get("flags") as? List<*>
            return flags?.getOrNull(index) == true
        }
    }

    data object UsingItem : ItemConditionProperty {
        override fun test(ctx: ItemResolveContext): Boolean {
            val living = ctx.livingOwner ?: return false
            return living.useStack === ctx.stack
        }
    }

    data object Broken : ItemConditionProperty {
        override fun test(ctx: ItemResolveContext): Boolean {
            if (!ItemStackComponents.isDamageable(ctx.stack)) return false
            val max = ItemStackComponents.maxDamage(ctx.stack) ?: return false
            val dmg = ItemStackComponents.damage(ctx.stack) ?: return false
            return dmg >= max - 1
        }
    }

    data object Damaged : ItemConditionProperty {
        override fun test(ctx: ItemResolveContext): Boolean {
            if (!ItemStackComponents.isDamageable(ctx.stack)) return false
            val max = ItemStackComponents.maxDamage(ctx.stack) ?: return false
            val dmg = (ItemStackComponents.damage(ctx.stack) ?: return false).coerceIn(0, max)
            return dmg > 0
        }
    }

    data object FishingRodCast : ItemConditionProperty {
        override fun test(ctx: ItemResolveContext): Boolean {
            val living = ctx.livingOwner ?: return false
            if (!living.player || !living.fishing) return false
            val casting = if (living.mainHand?.item?.identifier == FISHING_ROD) living.mainHand else living.offHand
            return casting === ctx.stack
        }
    }

    data class HasComponent(val component: ResourceLocation, val ignoreDefault: Boolean = false) : ItemConditionProperty {
        override fun test(ctx: ItemResolveContext): Boolean =
            ItemStackComponents.has(ctx.stack, component, ignoreDefault, ctx.registries)
    }

    data object BundleHasSelectedItem : ItemConditionProperty {
        override fun test(ctx: ItemResolveContext): Boolean = ctx.stack.bundleSelectedIndex != -1
    }

    data object Selected : ItemConditionProperty {
        override fun test(ctx: ItemResolveContext): Boolean {
            val living = ctx.livingOwner ?: return false
            return living.localPlayer && living.selected === ctx.stack
        }
    }

    data object Carried : ItemConditionProperty {
        override fun test(ctx: ItemResolveContext): Boolean {
            val living = ctx.livingOwner ?: return false
            return living.localPlayer && living.carried === ctx.stack
        }
    }

    data object ExtendedView : ItemConditionProperty {
        override fun test(ctx: ItemResolveContext): Boolean = ctx.context == DisplayContext.GUI && ctx.environment.shiftDown
    }

    data class KeybindDown(val keybind: String) : ItemConditionProperty {
        override fun test(ctx: ItemResolveContext): Boolean = ctx.environment.keyDown(keybind)
    }

    data object ViewEntity : ItemConditionProperty {
        override fun test(ctx: ItemResolveContext): Boolean {
            val living = ctx.livingOwner
            return when {
                ctx.environment.cameraPresent -> living?.camera == true
                ctx.environment.localPlayerPresent -> living?.localPlayer == true
                else -> living == null
            }
        }
    }

    data class ComponentPredicate(val predicate: ResourceLocation, val value: Any?) : ItemConditionProperty {
        override fun test(ctx: ItemResolveContext): Boolean =
            matchPartialPredicate(predicate, value, ctx.stack, ctx.registries)
    }

    companion object {
        private val FISHING_ROD = minecraft("fishing_rod")

        val KEYBINDS = setOf(
            "key.attack", "key.use", "key.forward", "key.left", "key.back", "key.right", "key.jump", "key.sneak", "key.sprint", "key.drop",
            "key.inventory", "key.chat", "key.playerlist", "key.pickItem", "key.command", "key.friends", "key.otherPlayers", "key.toggleGui",
            "key.toggleSpectatorShaderEffects", "key.screenshot", "key.togglePerspective", "key.smoothCamera", "key.fullscreen", "key.spectatorOutlines",
            "key.spectatorHotbar", "key.swapOffhand", "key.repeatRecipeOrTrade", "key.saveToolbarActivator", "key.loadToolbarActivator", "key.advancements",
            "key.quickActions", "key.debug.overlay", "key.debug.modifier", "key.debug.reloadChunk", "key.debug.showHitboxes", "key.debug.clearChat",
            "key.debug.crash", "key.debug.showChunkBorders", "key.debug.showAdvancedTooltips", "key.debug.copyRecreateCommand", "key.debug.spectate",
            "key.debug.switchGameMode", "key.debug.debugOptions", "key.debug.focusPause", "key.debug.dumpDynamicTextures", "key.debug.reloadResourcePacks",
            "key.debug.profiling", "key.debug.copyLocation", "key.debug.dumpVersion", "key.debug.profilingChart", "key.debug.fpsCharts",
            "key.debug.networkCharts", "key.debug.lightmapTexture", "key.debug.improvedTransparency",
        ) + (1..9).map { "key.hotbar.$it" }

        fun index(data: JsonObject): Int {
            val index = (data["index"] as? Number)?.toInt() ?: 0
            if (index < 0) throw ItemDefinitionParseException("Negative custom_model_data index: $index")
            return index
        }

        fun parse(data: JsonObject, validKeybind: (String) -> Boolean = { it in KEYBINDS }): ItemConditionProperty {
            val propStr = data["property"]?.toString() ?: throw ItemDefinitionParseException("Missing condition property")
            val prop = ResourceLocation.of(propStr)
            if (prop.namespace != "minecraft") throw ItemDefinitionParseException("Unknown condition property: $prop")
            return when (prop.path) {
                "custom_model_data" -> CustomModelData(index(data))

                "using_item" -> UsingItem
                "broken" -> Broken
                "damaged" -> Damaged
                "fishing_rod/cast" -> FishingRodCast
                "has_component" -> {
                    val comp = data["component"]?.toString() ?: throw ItemDefinitionParseException("Missing has_component.component")
                    val ignoreDefault = (data["ignore_default"] as? Boolean) ?: false
                    HasComponent(ResourceLocation.of(comp), ignoreDefault)
                }

                "bundle/has_selected_item" -> BundleHasSelectedItem
                "selected" -> Selected
                "carried" -> Carried
                "extended_view" -> ExtendedView
                "keybind_down" -> {
                    val keybind = data["keybind"]?.toString() ?: throw ItemDefinitionParseException("Missing keybind_down.keybind")
                    if (!validKeybind(keybind)) throw ItemDefinitionParseException("Unknown keybind: $keybind")
                    KeybindDown(keybind)
                }

                "view_entity" -> ViewEntity
                "component" -> {
                    val pred = data["predicate"]?.toString() ?: throw ItemDefinitionParseException("Missing component.predicate")
                    if ("value" !in data) throw ItemDefinitionParseException("Missing component.value")
                    ComponentPredicate(ResourceLocation.of(pred), data["value"])
                }

                else -> throw ItemDefinitionParseException("Unknown condition property: $prop")
            }
        }

        fun matchPartialPredicate(predicate: ResourceLocation, value: Any?, stack: ItemStack, registries: Registries?): Boolean {
            if (predicate.namespace != "minecraft") return false
            return when (predicate.path) {
                "damage" -> {
                    val map = value as? Map<*, *> ?: return false
                    val max = ItemStackComponents.maxDamage(stack) ?: return false
                    val dmg = ItemStackComponents.damage(stack) ?: return false
                    matchIntBounds(map["damage"], dmg) && matchIntBounds(map["durability"], max - dmg)
                }

                "enchantments", "stored_enchantments" -> {
                    val comp = if (predicate.path == "enchantments") ItemStackComponents.ENCHANTMENTS else minecraft("stored_enchantments")
                    val map = ItemStackComponents.get(stack, comp, registries) as? Map<*, *> ?: return false
                    val list = value as? List<*> ?: return false
                    list.all { entry ->
                        val e = entry as? Map<*, *> ?: return@all false
                        val levels = e["levels"]
                        val filter = e["enchantments"]
                        map.entries.any { (k, v) ->
                            val lvl = (v as? Number)?.toInt() ?: return@any false
                            matchIntBounds(levels, lvl) && matchIdOrList(filter, k, registries?.enchantment)
                        }
                    }
                }

                "firework_explosion" -> {
                    val exp = ItemStackComponents.get(stack, ItemStackComponents.FIREWORK_EXPLOSION, registries) as? Map<*, *> ?: return false
                    matchFireworkExplosion(value as? Map<*, *> ?: return false, exp)
                }

                "fireworks" -> {
                    val fw = ItemStackComponents.get(stack, minecraft("fireworks"), registries) as? Map<*, *> ?: return false
                    val map = value as? Map<*, *> ?: return false
                    val dur = (fw["flight_duration"] as? Number)?.toInt() ?: 0
                    if (!matchIntBounds(map["flight_duration"], dur)) return false
                    val explFilter = map["explosions"] as? Map<*, *> ?: return true
                    val explosions = fw["explosions"] as? List<*> ?: emptyList<Any?>()
                    matchCollection(explFilter, explosions) { p, elem ->
                        matchFireworkExplosion(p as? Map<*, *> ?: return@matchCollection false, elem as? Map<*, *> ?: return@matchCollection false)
                    }
                }

                "trim" -> {
                    val trim = ItemStackComponents.get(stack, ItemStackComponents.TRIM, registries) as? Map<*, *> ?: return false
                    val map = value as? Map<*, *> ?: return false
                    val matOk = map["material"] == null || matchTrimRef(map["material"], trim["material"], registries, minecraft("trim_material"))
                    val patOk = map["pattern"] == null || matchTrimRef(map["pattern"], trim["pattern"], registries, minecraft("trim_pattern"))
                    matOk && patOk
                }

                "custom_data" -> {
                    val data = ItemStackComponents.get(stack, minecraft("custom_data"), registries)
                    if (value is Map<*, *> && data is Map<*, *>) matchesSubset(value, data) else data == value
                }

                "potion_contents" -> {
                    val pc = ItemStackComponents.get(stack, ItemStackComponents.POTION_CONTENTS, registries) as? Map<*, *> ?: return false
                    val map = value as? Map<*, *> ?: return false
                    val potionFilter = map["potions"]
                    if (potionFilter != null) {
                        val potionId = pc["potion_id"] ?: pc["potion"] ?: return false
                        if (!matchIdOrList(potionFilter, potionId, registries?.registries?.get(minecraft("potion")))) return false
                    }
                    true
                }

                "writable_book_content" -> {
                    val book = ItemStackComponents.get(stack, minecraft("writable_book_content"), registries) as? Map<*, *> ?: return false
                    val map = value as? Map<*, *> ?: return false
                    val pagesFilter = map["pages"] as? Map<*, *> ?: return true
                    val pages = book["pages"] as? List<*> ?: emptyList<Any?>()
                    matchCollection(pagesFilter, pages) { p, elem ->
                        val raw = (elem as? Map<*, *>)?.get("raw") ?: elem
                        raw.toString() == p.toString()
                    }
                }

                "written_book_content" -> {
                    val book = ItemStackComponents.get(stack, minecraft("written_book_content"), registries) as? Map<*, *> ?: return false
                    val map = value as? Map<*, *> ?: return false
                    if (map["author"] != null && book["author"] != map["author"]) return false
                    if (map["resolved"] != null && book["resolved"] != map["resolved"]) return false
                    if (map["title"] != null) {
                        val title = (book["title"] as? Map<*, *>)?.get("raw") ?: book["title"]
                        if (title != map["title"]) return false
                    }
                    val gen = (book["generation"] as? Number)?.toInt() ?: 0
                    matchIntBounds(map["generation"], gen)
                }

                "jukebox_playable" -> {
                    val jp = ItemStackComponents.get(stack, minecraft("jukebox_playable"), registries) ?: return false
                    val map = value as? Map<*, *> ?: return false
                    val song = map["song"] ?: return true
                    matchTrimRef(song, jp, registries, minecraft("jukebox_song"))
                }

                "villager/variant" -> {
                    val variant = ItemStackComponents.get(stack, minecraft("villager/variant"), registries) ?: return false
                    matchIdOrList(value, variant, registries?.registries?.get(minecraft("villager_type")))
                }

                "container", "bundle_contents" -> {
                    val comp = if (predicate.path == "container") minecraft("container") else ItemStackComponents.BUNDLE_CONTENTS
                    val items = ItemStackComponents.get(stack, comp, registries) as? List<*> ?: return false
                    val map = value as? Map<*, *> ?: return false
                    val filter = map["items"] as? Map<*, *> ?: return true
                    matchCollection(filter, items) { _, _ -> true }
                }

                "attribute_modifiers" -> {
                    val mods = ItemStackComponents.get(stack, minecraft("attribute_modifiers"), registries) as? List<*> ?: return false
                    val map = value as? Map<*, *> ?: return false
                    val filter = map["modifiers"] as? Map<*, *> ?: return true
                    matchCollection(filter, mods) { _, _ -> true }
                }

                else -> ItemStackComponents.has(stack, predicate, false, registries)
            }
        }

        private fun matchFireworkExplosion(pred: Map<*, *>, exp: Map<*, *>): Boolean {
            if (pred["has_twinkle"] != null && exp["has_twinkle"] != pred["has_twinkle"]) return false
            if (pred["has_trail"] != null && exp["has_trail"] != pred["has_trail"]) return false
            if (pred["shape"] != null && exp["shape"]?.toString() != pred["shape"]?.toString()) return false
            return true
        }

        private fun matchCollection(pred: Map<*, *>, items: List<*>, matcher: (Any?, Any?) -> Boolean): Boolean {
            if (!matchIntBounds(pred["size"], items.size)) return false
            val contains = pred["contains"] as? List<*>
            if (contains != null && !contains.all { c -> items.any { matcher(c, it) } }) return false
            val counts = pred["count"] as? List<*>
            if (counts != null) {
                for (entry in counts) {
                    val e = entry as? Map<*, *> ?: return false
                    val n = items.count { matcher(e["test"], it) }
                    if (!matchIntBounds(e["count"], n)) return false
                }
            }
            return true
        }

        private fun matchIntBounds(bounds: Any?, value: Int): Boolean = when (bounds) {
            null -> true
            is Number -> value == bounds.toInt()
            is Map<*, *> -> {
                val min = (bounds["min"] as? Number)?.toInt()
                val max = (bounds["max"] as? Number)?.toInt()
                (min == null || value >= min) && (max == null || value <= max)
            }

            else -> false
        }

        private fun matchIdOrList(filter: Any?, actual: Any?, registry: Any?): Boolean {
            if (filter == null) return true
            val actualStr = resolveIdString(actual, registry)
            return when (filter) {
                is String -> actualStr == ResourceLocation.of(filter).toString()
                is List<*> -> filter.any { actualStr == ResourceLocation.of(it.toString()).toString() }
                else -> actual == filter
            }
        }

        private fun matchTrimRef(filter: Any?, actual: Any?, registries: Registries?, regKey: ResourceLocation): Boolean {
            val reg = registries?.registries?.get(regKey)
            return matchIdOrList(filter, actual, reg)
        }

        private fun resolveIdString(actual: Any?, registry: Any?): String? = when (actual) {
            is ResourceLocation -> actual.toString()
            is String -> ResourceLocation.of(actual).toString()
            is Codecs.IdOr<*> -> if (actual.id >= 0) lookupRegistryName(registry, actual.id) else null
            is Int -> lookupRegistryName(registry, actual)
            else -> actual?.toString()
        }

        private fun lookupRegistryName(registry: Any?, id: Int): String? {
            if (registry == null) return id.toString()
            val entry = when (registry) {
                is org.libreblock.data.registries.registries.registry.Registry<*> -> registry.getOrNull(id)
                else -> null
            }
            return (entry as? org.libreblock.data.registries.identified.Identified)?.identifier?.toString() ?: entry?.toString()
        }

        private fun matchesSubset(expected: Map<*, *>, actual: Map<*, *>): Boolean {
            for ((k, v) in expected) {
                val av = actual[k]
                if (v is Map<*, *>) {
                    if (av !is Map<*, *> || !matchesSubset(v, av)) return false
                } else if (av != v) return false
            }
            return true
        }
    }
}
