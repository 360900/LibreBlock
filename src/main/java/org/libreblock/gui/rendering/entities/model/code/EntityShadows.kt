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

package org.libreblock.gui.rendering.entities.model.code

import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.Mob
import org.libreblock.data.entities.entities.animal.water.PufferFish
import org.libreblock.data.entities.entities.display.DisplayEntity
import org.libreblock.data.entities.entities.monster.Slime
import org.libreblock.data.entities.entities.properties.EntityAttachments
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.MAX_SHADOW
import kotlin.math.min

/** Behavior 4 and the renderer shadow radius constants: the shadow radius of every entity type. */
object EntityShadows {
    private fun radii(radius: Float, vararg types: String) = types.map { minecraft(it) to radius }

    /** Renderer radii of living entities, before the living scale and, for mobs, the age scale. */
    val LIVING: Map<ResourceLocation, Float> = listOf(
        radii(0.4f, "allay", "armadillo", "bee", "cat", "ocelot", "fox"),
        radii(0.0f, "armor_stand", "shulker"),
        radii(0.5f, "axolotl", "blaze", "bogged", "breeze", "copper_golem", "creeper", "drowned", "husk", "zombie", "zombie_villager", "frostbite", "enderman",
            "evoker", "illusioner", "pillager", "vindicator", "guardian", "piglin", "piglin_brute", "zombified_piglin", "skeleton", "stray", "wither_skeleton",
            "parched", "snow_golem", "strider", "villager", "wandering_trader", "witch", "wolf", "player", "mannequin"),
        radii(0.25f, "bat"),
        radii(0.7f, "camel", "camel_husk", "cow", "mooshroom", "dolphin", "glow_squid", "squid", "goat", "hoglin", "zoglin", "iron_golem", "llama", "trader_llama",
            "nautilus", "zombie_nautilus", "pig", "sheep", "turtle"),
        radii(0.56f, "cave_spider"),
        radii(0.3f, "chicken", "cod", "endermite", "frog", "parrot", "rabbit", "silverfish", "vex"),
        radii(0.6f, "creaking"),
        radii(0.75f, "donkey", "horse", "mule", "skeleton_horse", "zombie_horse", "phantom"),
        radii(1.2f, "elder_guardian"),
        radii(1.5f, "ghast"),
        radii(3.0f, "giant"),
        radii(2.0f, "happy_ghast"),
        radii(0.9f, "panda", "polar_bear", "warden"),
        radii(1.1f, "ravager", "sniffer"),
        radii(0.4f, "salmon"),
        radii(0.8f, "spider"),
        radii(0.14f, "tadpole"),
        radii(0.15f, "tropical_fish"),
        radii(1.0f, "wither"),
    ).flatten().toMap()

    /** Final radii of the other entities, which no scale factor changes (the ender dragon's renderer is not a living-entity renderer). */
    val FINAL: Map<ResourceLocation, Float> = listOf(
        radii(0.5f, "ender_dragon", "end_crystal", "falling_block", "tnt"),
        radii(0.8f, "oak_boat", "spruce_boat", "birch_boat", "jungle_boat", "acacia_boat", "cherry_boat", "dark_oak_boat", "pale_oak_boat", "mangrove_boat", "poplar_boat",
            "oak_chest_boat", "spruce_chest_boat", "birch_chest_boat", "jungle_chest_boat", "acacia_chest_boat", "cherry_chest_boat", "dark_oak_chest_boat",
            "pale_oak_chest_boat", "mangrove_chest_boat", "poplar_chest_boat", "bamboo_raft", "bamboo_chest_raft"),
        radii(0.7f, "minecart", "chest_minecart", "furnace_minecart", "hopper_minecart", "spawner_minecart", "command_block_minecart", "tnt_minecart"),
        radii(0.15f, "item", "experience_orb"),
    ).flatten().toMap()

    /** Extra factor of a baby: strider and villager 0.5, turtle 0.83. */
    fun babyFactor(type: ResourceLocation) = when (type.path) {
        "strider", "villager" -> 0.5f
        "turtle" -> 0.83f
        else -> 1.0f
    }

    /** The radius of a living entity of [type]: renderer radius × living scale × age scale (mobs only), clamped to 32, then the baby factor. */
    fun living(type: ResourceLocation, livingScale: Float, ageScale: Float, baby: Boolean, mob: Boolean = true): Float {
        val radius = min((LIVING[type] ?: 0.0f) * livingScale * if (mob) ageScale else 1.0f, MAX_SHADOW)
        return if (baby) radius * babyFactor(type) else radius
    }

    /** The shadow radius of [entity]; display entities use their interpolated radius (behavior 86) and are not handled here. */
    fun radius(entity: Entity): Float {
        val type = entity.type.identifier
        return when (entity) {
            is PufferFish -> EntityRenderLogic.pufferfishShadowRadius(entity.puffState)
            is Slime -> EntityRenderLogic.cubeShadowRadius(entity.size)
            is DisplayEntity -> 0.0f
            is LivingEntity -> if (type.path == "ender_dragon") FINAL[type]!! else living(type, entity.attributes[MinecraftAttributes.SCALE].toFloat(), if (entity.isBabyForSize) EntityAttachments.ageScale(entity.type) else 1.0f, entity.isBabyForSize, entity is Mob)
            else -> FINAL[type] ?: 0.0f
        }
    }
}
