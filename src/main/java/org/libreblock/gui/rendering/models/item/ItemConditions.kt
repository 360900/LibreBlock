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
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation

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

    /** The `minecraft:component` condition (spec other/gaps-8 statements 25 to 29); [presence] is the presence form of a component type id. */
    data class ComponentPredicate(val predicate: ResourceLocation, val value: Any?, val presence: Boolean) : ItemConditionProperty {
        private val decoded = ItemLevelCache<Any?>()

        override fun test(ctx: ItemResolveContext): Boolean {
            val current = valueFor(ctx)
            return ItemComponentPredicates.matches(predicate, current, presence, ctx.stack, ctx.registries, ctx.environment.tags)
        }

        private fun valueFor(ctx: ItemResolveContext): Any? {
            val level = ctx.level ?: return value
            return decoded.get(level, ctx.registries) {
                try {
                    ItemComponentPredicates.decode(predicate, value, presence, ctx.registries)
                } catch (_: Exception) {
                    value
                }
            }
        }
    }

    companion object {
        private val FISHING_ROD = minecraft("fishing_rod")

        /** What packs may name, also key.friends, which LibreBlock has no key for. */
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
                    ItemComponentPredicates.parse(ResourceLocation.of(pred), data["value"])
                }

                else -> throw ItemDefinitionParseException("Unknown condition property: $prop")
            }
        }
    }
}
