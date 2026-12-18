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

package org.libreblock.data.registries.effects.attributes

import org.libreblock.data.registries.MinecraftDefaults
import org.libreblock.data.registries.identified.Namespaces.minecraft

object MinecraftAttributes : MinecraftDefaults<AttributeType>() {
    val AIR_DRAG_MODIFIER = AttributeType(minecraft("air_drag_modifier"), 1.0, 0.0, 2048.0).register()
    val ARMOR = AttributeType(minecraft("armor"), 0.0, 0.0, 30.0).register()
    val ARMOR_TOUGHNESS = AttributeType(minecraft("armor_toughness"), 0.0, 0.0, 20.0).register()
    val ATTACK_DAMAGE = AttributeType(minecraft("attack_damage"), 2.0, 0.0, 2048.0).register()
    val ATTACK_KNOCKBACK = AttributeType(minecraft("attack_knockback"), 0.0, 0.0, 5.0).register()
    val ATTACK_SPEED = AttributeType(minecraft("attack_speed"), 4.0, 0.0, 1024.0).register()
    val BELOW_NAME_DISTANCE = AttributeType(minecraft("below_name_distance"), 10.0, 0.0, 512.0).register()
    val BLOCK_BREAK_SPEED = AttributeType(minecraft("block_break_speed"), 1.0, 0.0, 1024.0).register()
    val BLOCK_INTERACTION_RANGE = AttributeType(minecraft("block_interaction_range"), 4.5, 0.0, 64.0).register()
    val BOUNCINESS = AttributeType(minecraft("bounciness"), 0.0, 0.0, 1.0).register()
    val BURNING_TIME = AttributeType(minecraft("burning_time"), 1.0, 0.0, 1024.0).register()
    val CAMERA_DISTANCE = AttributeType(minecraft("camera_distance"), 4.0, 0.0, 32.0).register()
    val ENTITY_INTERACTION_RANGE = AttributeType(minecraft("entity_interaction_range"), 3.0, 0.0, 64.0).register()
    val EXPLOSION_KNOCKBACK_RESISTANCE = AttributeType(minecraft("explosion_knockback_resistance"), 0.0, 0.0, 1.0).register()
    val FALL_DAMAGE_MULTIPLIER = AttributeType(minecraft("fall_damage_multiplier"), 1.0, 0.0, 100.0).register()
    val FLYING_SPEED = AttributeType(minecraft("flying_speed"), 0.4, 0.0, 1024.0).register()
    val FOLLOW_RANGE = AttributeType(minecraft("follow_range"), 32.0, 0.0, 2048.0).register()
    val FRICTION_MODIFIER = AttributeType(minecraft("friction_modifier"), 1.0, 0.0, 2048.0).register()
    val GRAVITY = AttributeType(minecraft("gravity"), 0.08, -1.0, 1.0).register()
    val HORSE_JUMP_STRENGTH = AttributeType(minecraft("jump_strength"), 0.42f.toDouble(), 0.0, 32.0).register()
    val KNOCKBACK_RESISTANCE = AttributeType(minecraft("knockback_resistance"), 0.0, -2.0, 1.0).register()
    val LUCK = AttributeType(minecraft("luck"), 0.0, -1024.0, 1024.0).register()
    val MAX_ABSORPTION = AttributeType(minecraft("max_absorption"), 0.0, 0.0, 2048.0).register()
    val MAX_HEALTH = AttributeType(minecraft("max_health"), 20.0, 1.0, 1024.0).register()
    val MINING_EFFICIENCY = AttributeType(minecraft("mining_efficiency"), 0.0, 0.0, 1024.0).register()
    val MOVEMENT_EFFICIENCY = AttributeType(minecraft("movement_efficiency"), 0.0, 0.0, 1.0).register()
    val MOVEMENT_SPEED = AttributeType(minecraft("movement_speed"), 0.7, 0.0, 1024.0).register()
    val NAME_TAG_DISTANCE = AttributeType(minecraft("name_tag_distance"), 64.0, 0.0, 512.0).register()
    val OXYGEN_BONUS = AttributeType(minecraft("oxygen_bonus"), 0.0, 0.0, 1024.0).register()
    val SAFE_FALL_DISTANCE = AttributeType(minecraft("safe_fall_distance"), 3.0, -1024.0, 1024.0).register()
    val SCALE = AttributeType(minecraft("scale"), 1.0, 0.0625, 16.0).register()
    val SNEAKING_SPEED = AttributeType(minecraft("sneaking_speed"), 0.3, 0.0, 1.0).register()
    val ZOMBIE_SPAWN_REINFORCEMENTS = AttributeType(minecraft("spawn_reinforcements"), 0.0, 0.0, 1.0).register()
    val STEP_HEIGHT = AttributeType(minecraft("step_height"), 0.6, 0.0, 10.0).register()
    val SUBMERGED_MINING_SPEED = AttributeType(minecraft("submerged_mining_speed"), 0.2, 0.0, 20.0).register()
    val SWEEPING_DAMAGE_RATIO = AttributeType(minecraft("sweeping_damage_ratio"), 0.0, 0.0, 1.0).register()
    val TEMPT_RANGE = AttributeType(minecraft("tempt_range"), 10.0, 0.0, 2048.0).register()
    val WATER_MOVEMENT_EFFICIENCY = AttributeType(minecraft("water_movement_efficiency"), 0.0, 0.0, 1.0).register()
    val WAYPOINT_RECEIVE_RANGE = AttributeType(minecraft("waypoint_receive_range"), 0.0, 0.0, 60000000.0).register()
    val WAYPOINT_TRANSMIT_RANGE = AttributeType(minecraft("waypoint_transmit_range"), 0.0, 0.0, 60000000.0).register()
}
