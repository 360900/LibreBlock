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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.glint.ItemGlint as Foil
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

object ItemGlint {
    val TEXTURE: ResourceLocation = minecraft("textures/misc/enchanted_glint_item.png")
    val CLOCK: ResourceLocation = minecraft("clock")
    val COMPASS: ResourceLocation = minecraft("compass")
    val RECOVERY_COMPASS: ResourceLocation = minecraft("recovery_compass")
    val SHIELD: ResourceLocation = minecraft("shield")
    val TRIDENT: ResourceLocation = minecraft("trident")

    const val DEFAULT_SPEED = 0.5f
    const val DEFAULT_STRENGTH = 0.75f

    const val SCALE_ITEM = 8.0f
    const val SCALE_ENTITY = 0.5f
    const val SCALE_ARMOR = 0.16f

    const val PERIOD_A = 110000L
    const val PERIOD_B = 30000L

    private const val ANGLE = (PI / 18.0)
    val COS_ANGLE = cos(ANGLE).toFloat()
    val SIN_ANGLE = sin(ANGLE).toFloat()

    private val NEAREST_ORDER = arrayOf(
        Directions.DOWN,
        Directions.UP,
        Directions.NORTH,
        Directions.SOUTH,
        Directions.WEST,
        Directions.EAST,
    )

    fun hasGlint(stack: ItemStack): Boolean {
        (ItemStackComponents.get(stack, ItemStackComponents.ENCHANTMENT_GLINT_OVERRIDE) as? Boolean)?.let { return it }
        if (stack.item.identifier == COMPASS && ItemStackComponents.has(stack, ItemStackComponents.LODESTONE_TRACKER)) return true
        if ((ItemStackComponents.get(stack, ItemStackComponents.ENCHANTMENTS) as? Map<*, *>)?.isNotEmpty() == true) return true
        return stack.enchanting.enchantments.isNotEmpty()
    }

    fun kindForModel(stack: ItemStack, compass: (ItemStack) -> Boolean): GlintKind {
        if (!hasGlint(stack)) return GlintKind.NONE
        return if (compass(stack) || stack.item.identifier == CLOCK) GlintKind.SPECIAL else GlintKind.STANDARD
    }

    fun kindForSpecial(stack: ItemStack, type: ResourceLocation, compass: (ItemStack) -> Boolean): GlintKind {
        if (type != SHIELD && type != TRIDENT) return GlintKind.NONE
        return if (hasGlint(stack)) GlintKind.STANDARD else GlintKind.NONE
    }

    data class Offset(val a: Float, val b: Float)

    fun offset(millis: Long, speed: Float = DEFAULT_SPEED): Offset {
        val t = (millis.toDouble() * speed.toDouble() * 8.0).toLong()
        val a = (t % PERIOD_A).toFloat() / PERIOD_A.toFloat()
        val b = (t % PERIOD_B).toFloat() / PERIOD_B.toFloat()
        return Offset(a, b)
    }

    fun transformUV(u: Float, v: Float, scale: Float, a: Float, b: Float): Vec2f {
        val su = u * scale
        val sv = v * scale
        val ru = su * COS_ANGLE - sv * SIN_ANGLE
        val rv = su * SIN_ANGLE + sv * COS_ANGLE
        return Vec2f(ru - a, rv + b)
    }

    fun decalScale(context: DisplayContext): Float = Foil.poseFactor(context.toPosition() ?: DisplayPositions.WORLD)

    fun nearestDirection(nx: Float, ny: Float, nz: Float): Directions {
        var best = Directions.DOWN
        var bestDot = Float.NEGATIVE_INFINITY
        for (dir in NEAREST_ORDER) {
            val v = dir.vector
            val dot = nx * v.x + ny * v.y + nz * v.z
            if (dot > bestDot) {
                bestDot = dot
                best = dir
            }
        }
        return best
    }

    fun specialDecalUV(x: Float, y: Float, z: Float, normal: Vec3f, context: DisplayContext): Vec2f {
        val ds = decalScale(context)
        var px = x / ds
        var py = y / ds
        var pz = z / ds
        // Rotate pi about Y: (x, y, z) -> (-x, y, -z)
        px = -px
        pz = -pz
        // Rotate -pi/2 about X: (x, y, z) -> (x, z, -y)
        run {
            val ny = pz
            val nz = -py
            py = ny
            pz = nz
        }
        when (nearestDirection(normal.x, normal.y, normal.z)) {
            Directions.DOWN -> {
                // pi about X: (x, -y, -z)
                py = -py
                pz = -pz
            }

            Directions.UP -> Unit

            Directions.NORTH -> {
                // pi about Z -> (-x, -y, z), then pi/2 about X -> (x, -z, y)
                px = -px
                py = -py
                val ny = -pz
                val nz = py
                py = ny
                pz = nz
            }

            Directions.SOUTH -> {
                // pi/2 about X: (x, -z, y)
                val ny = -pz
                val nz = py
                py = ny
                pz = nz
            }

            Directions.WEST -> {
                // pi/2 about Z -> (-y, x, z), then pi/2 about X -> (x, -z, y)
                val nx = -py
                val ny0 = px
                px = nx
                py = ny0
                val ny = -pz
                val nz = py
                py = ny
                pz = nz
            }

            Directions.EAST -> {
                // -pi/2 about Z -> (y, -x, z), then pi/2 about X -> (x, -z, y)
                val nx = py
                val ny0 = -px
                px = nx
                py = ny0
                val ny = -pz
                val nz = py
                py = ny
                pz = nz
            }
        }
        return Vec2f(-px / 128.0f, -py / 128.0f)
    }

    fun specialGlintUV(x: Float, y: Float, z: Float, normal: Vec3f, context: DisplayContext, a: Float, b: Float): Vec2f {
        val decal = specialDecalUV(x, y, z, normal, context)
        return transformUV(decal.x, decal.y, SCALE_ITEM, a, b)
    }
}
