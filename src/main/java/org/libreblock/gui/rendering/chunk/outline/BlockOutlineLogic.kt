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

package org.libreblock.gui.rendering.chunk.outline

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.aabb.AABBList
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.protocol.protocol.buffers.codec.Codecs

/** Pure rules of rendering/block-breaking-outline, section "Block selection outline". */
object BlockOutlineLogic {
    const val STANDARD_COLOR = 0x66000000
    const val UNDERLAY_COLOR = 0xFF000000.toInt()
    const val UNDERLAY_WIDTH = 7.0f
    const val OVERLAY_COLOR = 0xFF57FFE1.toInt()
    const val LAYERING = 1.0f - 1.0f / 4096.0f
    const val SHRINK = 1.0f - 1.0f / 256.0f
    val PORTALS = setOf(minecraft("nether_portal"), minecraft("end_portal"), minecraft("end_gateway"))
    val MENU_BLOCKS = setOf(
        minecraft("crafting_table"), minecraft("anvil"), minecraft("chipped_anvil"), minecraft("damaged_anvil"),
        minecraft("cartography_table"), minecraft("grindstone"), minecraft("loom"), minecraft("smithing_table"), minecraft("stonecutter"),
    )
    private val AIR = setOf(minecraft("air"), minecraft("cave_air"), minecraft("void_air"))

    fun lineWidth(framebufferWidth: Int) = maxOf(2.5f, framebufferWidth / 1920.0f * 2.5f)

    fun air(block: ResourceLocation) = block in AIR

    fun spectatorInteractable(block: ResourceLocation, menu: Boolean) = menu || block in MENU_BLOCKS || block in PORTALS

    /** The restricted-build gate: [interactable] is asked in spectator mode, [predicates] in any other mode without the build ability. */
    fun allowed(canBuild: Boolean, spectator: Boolean, interactable: () -> Boolean, predicates: () -> Boolean) = when {
        canBuild -> true
        spectator -> interactable()
        else -> predicates()
    }

    /** Whether one `can_break` or `can_place_on` block predicate accepts a block of registry [id] with string [properties]; [tag] tests tag membership. */
    fun predicate(predicate: Map<*, *>, id: Int, tag: (ResourceLocation) -> Boolean, properties: Map<String, String>): Boolean {
        val blocks = predicate["blocks"] as Codecs.IdSet?
        if (blocks != null && !(blocks.ids?.contains(id) ?: tag(ResourceLocation.of(blocks.tag!!)))) return false
        for (property in predicate["state"] as List<*>? ?: emptyList<Any>()) {
            property as Map<*, *>
            val value = properties[property["name"]] ?: return false
            if (property["exact"] == true) {
                if (value != property["value"]) return false
                continue
            }
            val min = property["min"] as String?
            val max = property["max"] as String?
            val number = value.toIntOrNull()
            if (number == null) {
                if ((min != null && min != value) || (max != null && max != value)) return false
                continue
            }
            if (min != null && number < (min.toIntOrNull() ?: return false)) return false
            if (max != null && number > (max.toIntOrNull() ?: return false)) return false
        }
        return predicate["nbt"] == null && (predicate["components"] as List<*>?).isNullOrEmpty() && (predicate["predicates"] as List<*>?).isNullOrEmpty()
    }

    /** Whether a `can_break` or `can_place_on` component value (a list of predicates) accepts the block. */
    fun predicates(value: Any?, id: Int, tag: (ResourceLocation) -> Boolean, properties: Map<String, String>) =
        (value as? List<*>)?.any { it is Map<*, *> && predicate(it, id, tag, properties) } == true

    enum class Phase { SOLID, SHAPE_OUTLINES, AFTER_TRANSLUCENT }

    data class Pass(val color: Int, val width: Float, val phase: Phase, val opaque: Boolean, val depthBias: Boolean)

    fun passes(highContrast: Boolean, translucent: Boolean, width: Float): List<Pass> = when {
        highContrast -> listOf(Pass(UNDERLAY_COLOR, UNDERLAY_WIDTH, Phase.SOLID, true, false), Pass(OVERLAY_COLOR, width, Phase.SOLID, true, true))
        else -> listOf(Pass(STANDARD_COLOR, width, if (translucent) Phase.AFTER_TRANSLUCENT else Phase.SHAPE_OUTLINES, false, false))
    }

    data class Edge(val x1: Double, val y1: Double, val z1: Double, val x2: Double, val y2: Double, val z2: Double)

    /** Merged outline edges of a voxel grid with sorted coordinates [xs], [ys], [zs] (cell counts are one less) and occupancy [full]. */
    fun edges(xs: DoubleArray, ys: DoubleArray, zs: DoubleArray, full: (Int, Int, Int) -> Boolean): List<Edge> {
        val nx = xs.size - 1
        val ny = ys.size - 1
        val nz = zs.size - 1
        val edges = ArrayList<Edge>()
        fun filled(x: Int, y: Int, z: Int) = x in 0 until nx && y in 0 until ny && z in 0 until nz && full(x, y, z)
        fun pass(na: Int, nb: Int, nc: Int, map: (Int, Int, Int) -> IntArray) {
            for (a in 0..na) for (b in 0..nb) {
                var start = -1
                for (c in 0..nc) {
                    var count = 0
                    var parity = 0
                    for (da in 0..1) for (db in 0..1) {
                        val cell = map(a + da - 1, b + db - 1, c)
                        if (!filled(cell[0], cell[1], cell[2])) continue
                        count++
                        parity = parity xor (da xor db)
                    }
                    val edge = count == 1 || count == 3 || (count == 2 && parity == 0)
                    if (edge) {
                        if (start < 0) start = c
                        continue
                    }
                    if (start < 0) continue
                    val from = map(a, b, start)
                    val to = map(a, b, c)
                    edges += Edge(xs[from[0]], ys[from[1]], zs[from[2]], xs[to[0]], ys[to[1]], zs[to[2]])
                    start = -1
                }
            }
        }
        pass(nx, ny, nz) { a, b, c -> intArrayOf(a, b, c) }
        pass(nz, nx, ny) { a, b, c -> intArrayOf(b, c, a) }
        pass(ny, nz, nx) { a, b, c -> intArrayOf(c, a, b) }
        return edges
    }

    /** Merged outline edges of a shape, voxelized on the distinct box bounds of each axis. */
    fun edges(shape: Shape): List<Edge> {
        val boxes = when (shape) {
            is AABB -> listOf(shape)
            is AABBList -> shape.aabbs.toList()
            else -> return emptyList()
        }
        if (boxes.isEmpty()) return emptyList()
        val xs = boxes.flatMap { listOf(it.min.x, it.max.x) }.distinct().sorted().toDoubleArray()
        val ys = boxes.flatMap { listOf(it.min.y, it.max.y) }.distinct().sorted().toDoubleArray()
        val zs = boxes.flatMap { listOf(it.min.z, it.max.z) }.distinct().sorted().toDoubleArray()
        return edges(xs, ys, zs) { x, y, z ->
            boxes.any { it.min.x <= xs[x] && it.max.x >= xs[x + 1] && it.min.y <= ys[y] && it.max.y >= ys[y + 1] && it.min.z <= zs[z] && it.max.z >= zs[z + 1] }
        }
    }
}
