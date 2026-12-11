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

package org.libreblock.data.entities.entities.properties

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.util.math.SineTable

/** Passenger and vehicle attachment points (entity/interpolation-tracking 36, 37 and Data and identifiers). */
object EntityAttachments {
    private const val RADIANS = 0.017453292f

    private class Baby(val passenger: List<Vec3f>? = null, val vehicle: Vec3f? = null, val scale: Float = 1.0f)

    private fun <T> MutableMap<ResourceLocation, T>.put(value: T, vararg types: String) = types.forEach { this[minecraft(it)] = value }

    private fun point(y: Float, z: Float = 0.0f) = listOf(Vec3f(0.0f, y, z))

    private val PASSENGER: Map<ResourceLocation, List<Vec3f>> = HashMap<ResourceLocation, List<Vec3f>>().apply {
        put(point(0.5125f), "cat")
        put(point(0.7f, -0.1f), "chicken")
        put(point(1.36875f), "cow", "mooshroom")
        put(point(1.1125f), "donkey", "goat")
        put(point(2.0125f), "drowned", "frostbite", "piglin", "piglin_brute", "zombie")
        put(point(2.350625f), "elder_guardian")
        put(point(3.0f), "ender_dragon")
        put(point(2.80625f), "enderman")
        put(point(0.2375f), "endermite", "silverfish")
        put(point(2.0f), "evoker", "illusioner", "pillager", "vindicator", "zombified_piglin")
        put(point(0.6375f, -0.25f), "fox")
        put(point(0.375f, -0.25f), "frog")
        put(point(4.0625f), "ghast")
        put(point(0.975f), "guardian")
        put(listOf(Vec3f(0.0f, 4.0f, 1.7f), Vec3f(-1.7f, 4.0f, 0.0f), Vec3f(0.0f, 4.0f, -1.7f), Vec3f(1.7f, 4.0f, 0.0f)), "happy_ghast")
        put(point(1.49375f), "hoglin", "zoglin")
        put(point(1.44375f), "horse")
        put(point(2.075f), "husk")
        put(point(1.37f, -0.3f), "llama", "trader_llama")
        put(point(0.1875f), "minecart", "chest_minecart", "command_block_minecart", "furnace_minecart", "hopper_minecart", "spawner_minecart", "tnt_minecart")
        put(point(1.2125f), "mule")
        put(point(1.1375f), "nautilus", "zombie_nautilus")
        put(point(0.6375f), "ocelot")
        put(point(0.4625f), "parrot")
        put(point(0.3375f), "phantom")
        put(point(0.86875f), "pig")
        put(point(2.2625f, -0.0625f), "ravager")
        put(point(1.2375f), "sheep")
        put(point(1.31875f), "skeleton_horse", "zombie_horse")
        put(point(2.09375f), "sniffer")
        put(point(0.765f), "spider")
        put(point(0.55625f, -0.25f), "turtle")
        put(point(0.7375f), "vex")
        put(point(3.15f), "warden")
        put(point(2.2625f), "witch")
        put(point(0.81875f, -0.0625f), "wolf")
        put(point(2.125f), "zombie_villager")
    }

    private val VEHICLE: Map<ResourceLocation, Vec3f> = HashMap<ResourceLocation, Vec3f>().apply {
        put(Vec3f(0.0f, -0.04f, 0.0f), "allay", "vex")
        put(Vec3f(0.0f, 0.7f, 0.0f), "bogged", "parched", "skeleton", "stray", "drowned", "frostbite", "piglin", "piglin_brute", "zombie", "husk", "zombie_villager", "zombified_piglin")
        put(Vec3f(0.0f, 0.6f, 0.0f), "evoker", "illusioner", "pillager", "vindicator")
        put(Vec3f(0.0f, -0.5f, 0.0f), "ghast", "happy_ghast")
        put(Vec3f(0.0f, 3.75f, 0.0f), "giant")
        put(Vec3f(0.0f, 0.125f, 0.0f), "phantom")
        put(Vec3f(0.0f, 0.875f, 0.0f), "wither_skeleton")
    }

    private val BABY: Map<ResourceLocation, Baby> = HashMap<ResourceLocation, Baby>().apply {
        put(Baby(point(0.1875f)), "axolotl")
        put(Baby(point(0.3125f)), "cat", "ocelot", "dolphin")
        put(Baby(point(0.375f)), "chicken", "fox")
        put(Baby(point(0.75f)), "cow", "mooshroom")
        put(Baby(point(1.53125f, -0.3125f), scale = 0.5f), "donkey")
        put(Baby(point(0.53125f)), "goat")
        put(Baby(PASSENGER[minecraft("happy_ghast")], VEHICLE[minecraft("happy_ghast")], 0.2375f), "happy_ghast")
        put(Baby(point(0.875f)), "hoglin", "zoglin")
        put(Baby(point(1.475f), scale = 0.7f), "horse")
        put(Baby(point(1.62f, -0.3f), scale = 0.5f), "llama", "trader_llama")
        put(Baby(point(1.63125f, -0.3125f), scale = 0.5f), "mule")
        put(Baby(point(0.5f)), "nautilus", "pig")
        put(Baby(point(0.5625f)), "panda", "sheep")
        put(Baby(point(0.625f)), "polar_bear")
        put(Baby(point(1.35f), scale = 0.7f), "skeleton_horse", "zombie_horse")
        put(Baby(point(0.65625f)), "strider")
        put(Baby(point(0.4f, -0.25f), scale = 0.3f), "turtle")
        put(Baby(point(0.4375f)), "wolf")
        put(Baby(vehicle = Vec3f(0.0f, 0.1875f, 0.0f)), "drowned", "frostbite", "husk", "piglin", "zombie", "zombified_piglin")
        put(Baby(vehicle = Vec3f(0.0f, 0.125f, 0.0f)), "zombie_villager")
    }

    private val AGE_SCALE: Map<ResourceLocation, Float> = HashMap<ResourceLocation, Float>().apply {
        put(0.6f, "armadillo", "camel", "camel_husk")
        put(0.65f, "dolphin")
        put(0.55f, "goat")
        put(0.2375f, "happy_ghast")
        put(0.3f, "turtle")
    }

    /** Baby age scale of entity/interpolation-tracking 37d. */
    fun ageScale(type: EntityType) = AGE_SCALE[type.identifier] ?: 0.5f

    private fun Vec3f.scale(first: Float, second: Float): Vec3d {
        val factor = first.toDouble() * second.toDouble()
        return Vec3d(x.toDouble() * factor, y.toDouble() * factor, z.toDouble() * factor)
    }

    /** Static passenger attachment of seat [index], scaled, before rotation. */
    fun passenger(type: EntityType, height: Float, index: Int, scale: Float, baby: Boolean): Vec3d {
        val override = if (baby) BABY[type.identifier] else null
        val points = when {
            override != null -> override.passenger
            baby && type.babySize != null -> null
            else -> PASSENGER[type.identifier]
        } ?: return Vec3d(0.0, height.toDouble(), 0.0)
        val age = override?.scale ?: if (baby) ageScale(type) else 1.0f
        return points[index.coerceIn(0, points.lastIndex)].scale(age, scale)
    }

    /** Static vehicle attachment, scaled, before rotation. */
    fun vehicle(type: EntityType, scale: Float, baby: Boolean): Vec3d {
        val override = if (baby) BABY[type.identifier] else null
        val point = when {
            override != null && (override.vehicle != null || override.passenger == null) -> override.vehicle
            baby && type.babySize != null -> null
            else -> VEHICLE[type.identifier]
        } ?: return Vec3d.EMPTY
        val age = override?.scale ?: if (baby) ageScale(type) else 1.0f
        return point.scale(age, scale)
    }

    /** Rotation of an attachment point around Y by -[yaw] with the table sine (entity/interpolation-tracking 36). */
    fun rotate(point: Vec3d, yaw: Float): Vec3d {
        val angle = (-yaw * RADIANS).toDouble()
        val sin = SineTable.sin(angle).toDouble()
        val cos = SineTable.cos(angle).toDouble()
        return Vec3d(point.x * cos + point.z * sin, point.y, point.z * cos - point.x * sin)
    }
}
