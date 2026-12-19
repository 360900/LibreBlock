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

package org.libreblock.gui.rendering.glint

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.TagManager
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Enchantment glint (rendering/item-glint-dye, rules 1 to 7): foil eligibility, glint modes, the UV transform and the compositing the shaders mirror. */
object ItemGlint {
    /** Vertex glint mode bits, stored in the free low bits of the texture id. */
    const val STANDARD = 1
    const val SPECIAL = 2
    const val ENTITY = 4
    const val OVERLAY = 8
    const val ARMOR = 16

    const val ITEM_SCALE = 8.0f
    const val ENTITY_SCALE = 0.5f
    const val ARMOR_SCALE = 0.16f
    const val SPECIAL_TEXTURE_SCALE = 0.0078125f
    const val ALPHA_CUTOUT = 0.1f
    val ROTATION = (Math.PI / 18.0).toFloat()

    val ITEM_TEXTURE = minecraft("misc/enchanted_glint_item")
    val ARMOR_TEXTURE = minecraft("misc/enchanted_glint_armor")
    val SHIELD_BASE = minecraft("entity/shield/shield_base")

    private val GLINT_OVERRIDE = minecraft("enchantment_glint_override")
    private val ENCHANTMENTS = minecraft("enchantments")
    private val LODESTONE_TRACKER = minecraft("lodestone_tracker")
    private val BANNER_PATTERNS = minecraft("banner_patterns")
    private val BASE_COLOR = minecraft("base_color")
    private val TRIM = minecraft("trim")
    private val COMPASS = minecraft("compass")
    private val CLOCK = minecraft("clock")
    private val COMPASSES = minecraft("compasses")
    private val GLINT_ITEMS = setOf(
        minecraft("enchanted_golden_apple"), minecraft("experience_bottle"), minecraft("written_book"), minecraft("nether_star"),
        minecraft("enchanted_book"), minecraft("debug_stick"), minecraft("end_crystal"),
    )

    fun hasFoil(stack: ItemStack): Boolean {
        val components = stack.components
        components.enchantmentGlintOverride?.let { return it }
        val item = stack.item.identifier
        if (item in GLINT_ITEMS && GLINT_OVERRIDE !in components.removed) return true
        if (stack.enchanting.enchantments.isNotEmpty() || (components[ENCHANTMENTS] as? Map<*, *>)?.isNotEmpty() == true) return true
        return item == COMPASS && LODESTONE_TRACKER in components.added
    }

    /** The glint mode of a cuboid item model: special foil for #compasses and the clock. */
    fun cuboidMode(item: Item, tags: TagManager?) = if (item.identifier == CLOCK || tags?.isIn(MinecraftTagTypes.ITEM, COMPASSES, item) == true) SPECIAL else STANDARD

    fun mode(stack: ItemStack, tags: TagManager?): Int = if (hasFoil(stack)) cuboidMode(stack.item, tags) else 0

    /** Special item glint mode: only shield and trident render glint, at entity scale; patterned shields use separate-pass overlay. */
    fun specialMode(types: Iterable<String>, stack: ItemStack): Int {
        if (!hasFoil(stack)) return 0
        val type = types.firstOrNull { it == "shield" || it == "trident" } ?: return 0
        val patterned = type == "shield" && ((stack.components[BANNER_PATTERNS] as? List<*>)?.isNotEmpty() == true || stack.components[BASE_COLOR] != null)
        return STANDARD or ENTITY or if (patterned) OVERLAY else 0
    }

    /** Equipment glint mode: untrimmed or baby uses inline glint on the first non-skipped layer; non-baby trimmed uses overlay. */
    fun equipmentMode(stack: ItemStack, baby: Boolean = false): Int {
        if (!hasFoil(stack)) return 0
        val trimmed = !baby && TRIM in stack.components.added
        return STANDARD or ARMOR or if (trimmed) OVERLAY else 0
    }

    fun thrownTridentMode(foil: Boolean): Int = if (foil) STANDARD or ENTITY else 0

    /** The display context factor of the special foil pose. */
    fun poseFactor(display: DisplayPositions) = when (display) {
        DisplayPositions.GUI -> 0.5f
        DisplayPositions.FIRST_PERSON_LEFT_HAND, DisplayPositions.FIRST_PERSON_RIGHT_HAND -> 0.75f
        else -> 1.0f
    }

    fun offsets(time: Long, speed: Double): Vec2f {
        val millis = (time.toDouble() * speed * 8.0).toLong()
        return Vec2f((millis % 110000L).toFloat() / 110000.0f, (millis % 30000L).toFloat() / 30000.0f)
    }

    /** The glint UV transform: scale, then rotate by +10 degrees, then translate by (-u_off, +v_off). */
    fun matrix(time: Long, speed: Double, scale: Float): Mat4f {
        val offsets = offsets(time, speed)
        val cos = cos(ROTATION)
        val sin = sin(ROTATION)
        val matrix = MMat4f()
        matrix[0, 0] = scale * cos; matrix[0, 1] = -scale * sin; matrix[0, 3] = -offsets.x
        matrix[1, 0] = scale * sin; matrix[1, 1] = scale * cos; matrix[1, 3] = offsets.y
        matrix[2, 2] = scale
        return matrix.unsafe
    }

    /**
     * The glint source UV of a texture as offset and scale of its layer UV (rules 5 and 6, rendering/items rule 37): the atlas UV of an
     * atlas sprite spanning ([u0], [v0]) to ([u1], [v1]) of its atlas, the texture's own UV otherwise (0 to 1); [end] is the layer UV of the texture's far corner.
     */
    fun source(u0: Float, v0: Float, u1: Float, v1: Float, end: Vec2f) = floatArrayOf(u0, v0, (u1 - u0) / end.x, (v1 - v0) / end.y)

    /**
     * Whether the glint of the shield layer sprite [sprite] takes its UV from the atlas rectangle of [SHIELD_BASE]: the patterned shield glint maps every layer of
     * the shield model into that sprite (rendering/block-entity-models 105), the unpatterned body keeps its own.
     */
    fun shieldLayer(sprite: ResourceLocation) = sprite.path.startsWith("entity/shield/") && sprite.path != "entity/shield/shield_base_nopattern"

    fun source(rect: FloatArray, u: Float, v: Float) = Vec2f(rect[0] + u * rect[2], rect[1] + v * rect[3])

    fun transform(matrix: Mat4f, u: Float, v: Float) = Vec2f(matrix[0, 0] * u + matrix[0, 1] * v + matrix[0, 3], matrix[1, 0] * u + matrix[1, 1] * v + matrix[1, 3])

    /** The nearest cardinal direction of a normal, tested down, up, north, south, west, east; ties keep the earlier one. */
    fun nearest(x: Float, y: Float, z: Float): Directions {
        var best = Directions.DOWN
        var dot = Float.NEGATIVE_INFINITY
        for (direction in Directions.VALUES) {
            val value = direction.vectorf.x * x + direction.vectorf.y * y + direction.vectorf.z * z
            if (value > dot) {
                dot = value; best = direction
            }
        }
        return best
    }

    /** The special foil UV of an unposed vertex before the glint matrix. */
    fun specialUV(x: Float, y: Float, z: Float, direction: Directions, factor: Float): Vec2f {
        val px = x / factor
        val py = y / factor
        val pz = z / factor
        val uv = when (direction) {
            Directions.DOWN -> Vec2f(px, -pz)
            Directions.UP -> Vec2f(px, pz)
            Directions.NORTH -> Vec2f(-px, -py)
            Directions.SOUTH -> Vec2f(px, -py)
            Directions.WEST -> Vec2f(-pz, -py)
            Directions.EAST -> Vec2f(pz, -py)
        }
        return Vec2f(uv.x * SPECIAL_TEXTURE_SCALE, uv.y * SPECIAL_TEXTURE_SCALE)
    }

    /** Inline glint on a lit surface (before fog): alpha floor and the squared additive glint. */
    fun inline(color: FloatArray, texel: FloatArray, strength: Float): FloatArray {
        val result = FloatArray(4)
        for (channel in 0 until 3) {
            val g = strength * texel[channel]
            result[channel] = color[channel] + g * g
        }
        result[3] = max(color[3], strength)
        return result
    }

    /** The separate glint pass blended onto [destination]: dst + src * src with src = (1 - fog) * strength * texel. */
    fun overlay(destination: FloatArray, texel: FloatArray, strength: Float, fog: Float): FloatArray {
        val fade = (1.0f - fog) * strength
        return FloatArray(3) { destination[it] + (fade * texel[it]) * (fade * texel[it]) }
    }
}
