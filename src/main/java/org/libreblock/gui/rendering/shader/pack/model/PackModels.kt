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

package org.libreblock.gui.rendering.shader.pack.model

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.glint.GlintManager
import org.libreblock.gui.rendering.glint.ItemGlint
import org.libreblock.gui.rendering.light.CardinalLights
import org.libreblock.gui.rendering.shader.pack.*
import org.libreblock.gui.rendering.shader.pack.PackShaderFamilies.staged
import org.libreblock.gui.rendering.skeletal.SkeletalBatch
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.skeletal.instance.TransformInstance
import org.libreblock.gui.rendering.skeletal.mesh.SkeletalMeshUtil
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.base.texture.shader.TextureSurface
import org.libreblock.gui.rendering.util.mesh.Mesh
import kotlin.math.sqrt

/**
 * Draws entity and block entity models, items and the separate glint with the shaders of a resource pack. It exists while the selected packs supply a file of one of these pairs;
 * the others are the client's own ones then, so that everything is at the same depth. The render state is set by whoever draws.
 */
class PackModels(private val context: RenderContext, private val backend: PackShaderBackend, private val frame: PackFrame, private val programs: (PackShaderVariant) -> PackProgram?) {
    private val matrices = FloatArray(MAX_TRANSFORMS * Mat4f.LENGTH)
    private val entities = Pool(PackShaderFamilies.ENTITY.stride)
    private val glints = Pool(PackShaderFamilies.TEXTURE.stride)
    private val items = Pool(PackShaderFamilies.SPECIAL.stride)
    private val draws = ArrayList<Draw>()
    private val runs = ArrayList<Run>()

    /** Lists of vertices for the draws until the next [begin] */
    private class Pool(val stride: Int) {
        private val lists = ArrayList<PackVertices>()
        private var used = 0

        fun next(): PackVertices {
            if (used == lists.size) lists += PackVertices(stride)
            return lists[used++].apply { clear() }
        }

        fun clear() {
            used = 0
        }
    }

    /** Vertices that share everything; without a [program] it can not be drawn. [settings] is null for the render state that is set. */
    private class Draw(
        val program: PackProgram?, val vertices: PackVertices, val texture: PackSampled?, val others: Map<String, PackSampled>, val matrix: Mat4f?, val hand: Mat4f?,
        val lights: CardinalLights, val settings: RenderSettings?,
    )

    /** [quads] quads of [draw] from [start] on, in the [order] if there is one */
    private class Run(val draw: Int, val order: IntArray?, val start: Int, var quads: Int)

    /** Forgets what was added: everything until [flush] is drawn together or not at all */
    fun begin() {
        entities.clear()
        glints.clear()
        items.clear()
        draws.clear()
        runs.clear()
    }

    private fun add(draw: Draw) {
        runs += Run(draws.size, null, 0, draw.vertices.quads)
        draws += draw
    }

    /** Draws what was added since [begin]; false if something is missing for a part of it or the first draw fails, nothing is drawn then. Its vertices count for the ids of the next ones in both cases: something else draws them. */
    fun flush(): Boolean {
        if (runs.isEmpty()) return true
        backend.batch = if (draws.first().hand != null) PackBatch.HAND else PackBatch.WORLD
        frame.lightmap()
        if (draws.any { it.program == null || !backend.ready(it.program, it.texture, it.others) }) {
            for (draw in draws) backend.skip(draw.vertices.quads * 4, draw.vertices.stride)
            return false
        }
        val system = context.system
        val before = system.settings
        val parts = backend.upload(draws.map { it.vertices })
        var current: Draw? = null
        var settings = before
        fun set(next: RenderSettings) {
            if (next == settings) return
            system.set(next)
            settings = next
        }
        try {
            return runs.drawn { run ->
                val draw = draws[run.draw]
                if (draw !== current) {
                    current = draw
                    frame.world(draw.hand, draw.matrix)
                    frame.fog()
                    frame.lights(draw.lights)
                    set(draw.settings ?: before)
                }
                backend.draw(draw.program!!, draw.texture, parts[run.draw], run.order, run.start, run.quads, draw.others)
            }
        } finally {
            set(before)
        }
    }

    /** How a model is drawn, as in [SkeletalInstance.draw] */
    class Style(
        val blending: Boolean = false,
        val glint: Int = 0,
        val texture: SkeletalInstance.TextureOverride? = null,
        val decal: Boolean = false,
        val dissolve: SkeletalInstance.TextureOverride? = null,
        val swirl: Vec2f? = null,
        val scroll: Vec2f? = null,
        val eyes: Boolean = false,
        val emissive: Boolean = false,
        val culled: Boolean = false,
        val pattern: Boolean = false,
        val solid: Boolean = false,
    )

    /** Whether the improved transparency pass is drawn */
    val staged get() = backend.stage != 0

    private fun lights() = context.session?.world?.dimension?.let { CardinalLights.of(it) } ?: CardinalLights.LEVEL

    private fun program(variants: List<PackShaderVariant>): PackProgram? = variants.getOrNull(backend.stage)?.let(programs)

    private fun glintTexture(armor: Boolean): PackTexture? {
        val static = context.textures.static
        val texture = static[if (armor) GlintManager.ARMOR_TEXTURE else GlintManager.ITEM_TEXTURE]?.takeIf { it.uploaded } ?: return null
        val end = texture.transformUV(Vec2f(1.0f, 1.0f))
        return PackTexture(texture.shaderId or ShaderTextureIds.LINEAR, width = end.x, height = end.y, repeat = true)
    }

    private fun others(glint: PackTexture?): Map<String, PackSampled> = if (glint == null) emptyMap() else mapOf(GLINT_SAMPLER to glint)

    private fun glintMatrix(glint: Int): Mat4f {
        val scale = if (glint and ItemGlint.ARMOR != 0) ItemGlint.ARMOR_SCALE else if (glint and ItemGlint.ENTITY != 0) ItemGlint.ENTITY_SCALE else ItemGlint.ITEM_SCALE
        return ItemGlint.matrix(System.nanoTime() / 1_000_000L, context.profile.glint.speed.toDouble(), scale)
    }

    fun draw(instance: SkeletalInstance, light: Int, tint: RGBAColor, overlay: Int, style: Style): Boolean {
        val model = instance.model.mesh as? ModelVertices ?: return false
        return draw(model, style) { add ->
            instance.transform.pack(matrices, 0)
            add(light, tint, overlay)
        }
    }

    private fun style(material: SkeletalBatch.Material) = Style(
        material.blending, material.glint, material.texture?.let { SkeletalInstance.TextureOverride(it, material.scale!!, material.offset!!) }, material.decal,
        eyes = material.eyes, emissive = material.emissive, culled = material.culled, pattern = material.pattern, solid = material.solid,
    )

    fun draw(material: SkeletalBatch.Material, instances: List<SkeletalBatch.Instance>): Boolean {
        val model = material.mesh as? ModelVertices ?: return false
        return draw(model, style(material)) { add ->
            for (instance in instances) {
                instance.instance.transform.pack(matrices, 0)
                add(SkeletalInstance.effectiveLight(instance.light, material.eyes, material.emissive), tint(instance.tint, instance.alpha), if (material.eyes) OverlayTexture.NO_OVERLAY else instance.overlay)
            }
        }
    }

    /** Draws what [SkeletalBatch.Material.pack] made of block entities, which have no overlay */
    fun drawPacked(material: SkeletalBatch.Material, packed: List<FloatArray>): Boolean {
        val model = material.mesh as? ModelVertices ?: return false
        return draw(model, style(material)) { add ->
            for (data in packed) {
                System.arraycopy(data, Mat4f.LENGTH, matrices, 0, data.size - Mat4f.LENGTH)
                add(data[8].toInt(), RGBAColor(channel(data[0]), channel(data[1]), channel(data[2]), channel(data[3])), OverlayTexture.NO_OVERLAY)
            }
        }
    }

    private inline fun draw(model: ModelVertices, style: Style, pose: ((Int, RGBAColor, Int) -> Unit) -> Unit): Boolean {
        val data = model.vertices ?: return false
        val separate = style.glint and ItemGlint.OVERLAY != 0
        val program = program(if (separate) GLINT else variant(style))
        begin()
        val glint = if (style.glint != 0) glintTexture(style.glint and ItemGlint.ARMOR != 0) else null
        val origin = context.camera.matrix.position
        var start = 0
        val quads = data.size / (4 * model.floats)
        while (start < quads) {
            // the quads up to the next other texture
            val texture = style.texture?.texture ?: model.texture(start)
            var end = start + 1
            if (style.texture != null) end = quads else while (end < quads && model.texture(end) === texture) end++
            val place = texture?.let(PackPlace::of) ?: PackPlace.layer(0)
            val vertices = (if (separate) glints else entities).next()
            pose { light, tint, overlay ->
                for (quad in start until end) if (separate) glint(vertices, model, data, quad, place, style.texture, origin) else entity(vertices, model, data, quad, place, style.texture, origin, light, tint, overlay)
            }
            val matrix = if (style.glint != 0) glintMatrix(style.glint) else (style.swirl ?: style.scroll)?.let(place::scroll)
            val others = HashMap<String, PackSampled>(2)
            if (glint != null && !separate) others[GLINT_SAMPLER] = glint
            if (style.dissolve != null) others["DissolveMaskSampler"] = PackPlace.of(style.dissolve.texture).texture
            add(Draw(program, vertices, if (separate) glint else place.texture.takeIf { texture != null }, others, matrix, null, lights(), null))
            start = end
        }
        return flush()
    }

    /** Writes the position of the [vertex] of [data] in its pose, relative to [origin] */
    private fun position(vertices: PackVertices, data: FloatArray, vertex: Int, matrix: Int, origin: Vec3f) {
        val m = matrices
        val x = data[vertex]
        val y = data[vertex + 1]
        val z = data[vertex + 2]
        vertices.add(
            m[matrix] * x + m[matrix + 4] * y + m[matrix + 8] * z + m[matrix + 12] - origin.x,
            m[matrix + 1] * x + m[matrix + 5] * y + m[matrix + 9] * z + m[matrix + 13] - origin.y,
            m[matrix + 2] * x + m[matrix + 6] * y + m[matrix + 10] * z + m[matrix + 14] - origin.z,
        )
    }

    private fun normal(vertices: PackVertices, normal: Int, matrix: Int) {
        val m = matrices
        val x = SkeletalMeshUtil.decodeNormal(normal)
        val y = SkeletalMeshUtil.decodeNormal(normal shr 8)
        val z = SkeletalMeshUtil.decodeNormal(normal shr 4)
        val nx = m[matrix] * x + m[matrix + 4] * y + m[matrix + 8] * z
        val ny = m[matrix + 1] * x + m[matrix + 5] * y + m[matrix + 9] * z
        val nz = m[matrix + 2] * x + m[matrix + 6] * y + m[matrix + 10] * z
        val length = sqrt(nx * nx + ny * ny + nz * nz)
        vertices.add(if (length == 0.0f) 0 else PackVertices.normal(nx / length, ny / length, nz / length))
    }

    private fun entity(vertices: PackVertices, model: ModelVertices, data: FloatArray, quad: Int, place: PackPlace, override: SkeletalInstance.TextureOverride?, origin: Vec3f, light: Int, tint: RGBAColor, overlay: Int) {
        vertices.ensure(1)
        for (vertex in quad * 4 * model.floats until (quad + 1) * 4 * model.floats step model.floats) {
            val transform = data[vertex + 5].toRawBits()
            val matrix = ((transform shr 12) and 0x7F) * Mat4f.LENGTH
            position(vertices, data, vertex, matrix, origin)
            vertices.add(PackVertices.color(tint.rgba))
            uv(vertices, data, vertex, place, override)
            vertices.add(overlay)
            vertices.add(uv2(light))
            normal(vertices, transform, matrix)
        }
    }

    private fun glint(vertices: PackVertices, model: ModelVertices, data: FloatArray, quad: Int, place: PackPlace, override: SkeletalInstance.TextureOverride?, origin: Vec3f) {
        vertices.ensure(1)
        for (vertex in quad * 4 * model.floats until (quad + 1) * 4 * model.floats step model.floats) {
            position(vertices, data, vertex, ((data[vertex + 5].toRawBits() shr 12) and 0x7F) * Mat4f.LENGTH, origin)
            uv(vertices, data, vertex, place, override)
        }
    }

    private fun uv(vertices: PackVertices, data: FloatArray, vertex: Int, place: PackPlace, override: SkeletalInstance.TextureOverride?) {
        var u = data[vertex + 3]
        var v = data[vertex + 4]
        if (override != null) {
            u = u * override.scale.x + override.offset.x
            v = v * override.scale.y + override.offset.y
        }
        vertices.add(place.u(u))
        vertices.add(place.v(v))
    }

    /** The kinds of quads of a player: its body, the extra ears, the cape and the elytra */
    enum class PlayerPart { BODY, EARS, CAPE, WINGS }

    /**
     * Adds the quads of a player [mesh] that [part] picks by their render part, with the layer [texture] and the render state [settings]; [hand] is as in [PackFrame.world], and [matrix] the only transform then.
     * They are drawn by [flush]; false if the vertices of the mesh are not known.
     */
    fun player(
        mesh: Mesh, transform: TransformInstance?, matrix: Mat4f?, texture: Int, light: Int, tint: RGBAColor, overlay: Int, kind: PlayerPart, ghost: Boolean,
        settings: RenderSettings, glint: Int = 0, hand: Mat4f? = null, part: (Int) -> Boolean,
    ): Boolean {
        val model = mesh as? ModelVertices ?: return false
        val data = model.vertices ?: return false
        val variants = when (kind) {
            PlayerPart.BODY -> if (ghost) TRANSLUCENT_CULL else TRANSLUCENT
            PlayerPart.EARS, PlayerPart.CAPE -> if (ghost) TRANSLUCENT_CULL else if (staged) TRANSLUCENT else SOLID
            PlayerPart.WINGS -> if (staged) TRANSLUCENT else if (glint != 0) ARMOR_GLINT else ARMOR
        }
        if (transform != null) transform.pack(matrices, 0) else System.arraycopy(matrix!!._0.array, 0, matrices, 0, Mat4f.LENGTH)
        val origin = if (hand != null) Vec3f.EMPTY else context.camera.matrix.position
        val place = PackPlace.layer(texture)
        val vertices = entities.next()
        for (quad in 0 until data.size / (4 * model.floats)) {
            if (part((data[quad * 4 * model.floats + 5].toRawBits() shr 19) and 0xFF)) entity(vertices, model, data, quad, place, null, origin, light, tint, overlay)
        }
        if (vertices.quads == 0) return true
        val others = if (variants === ARMOR_GLINT) others(glintTexture(true)) else emptyMap()
        add(Draw(program(variants), vertices, place.texture, others, if (variants === ARMOR_GLINT) glintMatrix(glint) else null, hand, lights(), settings))
        return true
    }

    /** Draws an item [mesh] at [matrix] in the [order] of its quads, lit by [light] and what its quads emit; [hand] is as in [PackFrame.world] */
    fun item(mesh: Mesh, matrix: Mat4f, light: Int, blending: Boolean, culled: Boolean, order: IntArray?, hand: Mat4f? = null, lights: CardinalLights? = null): Boolean {
        val vertices = mesh.item
        if (vertices == null) {
            skip(mesh, hand != null)
            return false
        }
        System.arraycopy(matrix._0.array, 0, matrices, 0, Mat4f.LENGTH)
        val origin = if (hand != null) Vec3f.EMPTY else context.camera.matrix.position
        begin()
        val settings = context.system.settings
        quads(vertices, order, origin, light, blending, culled, hand, lights ?: lights(), settings)
        vertices.overlay?.let { quads(it, null, origin, light, blending, culled, hand, lights ?: lights(), PackItemVertices.OVERLAY) }
        return flush()
    }

    /** Counts an item [mesh] that something else draws, in the [hand] or in the world: the ids of the next ones go on behind it */
    fun skip(mesh: Mesh, hand: Boolean) {
        backend.batch = if (hand) PackBatch.HAND else PackBatch.WORLD
        val vertices = mesh.item ?: return backend.skip(mesh.buffer.vertices / (if (mesh.buffer.primitive == PrimitiveTypes.QUAD) 4 else 6) * 4, PackShaderFamilies.ENTITY.stride)
        for (part in listOfNotNull(vertices, vertices.overlay)) for (index in 0 until part.quads) backend.skip(4, pool(part.quad(index)).stride)
    }

    private fun pool(quad: PackItemVertices.Quad) = if (quad.glint and ItemGlint.OVERLAY != 0) glints else if (quad.special) items else entities

    /** What the quads of an item that are drawn together have in common */
    private data class Kind(val texture: PackSampled, val glint: Int, val model: Boolean, val surface: TextureSurface)

    /** Adds the quads in the order of the mesh, which their ids follow: only neighbours of the same kind are in one draw. The runs draw them in [order]. */
    private fun quads(vertices: PackItemVertices, order: IntArray?, origin: Vec3f, light: Int, blending: Boolean, culled: Boolean, hand: Mat4f?, lights: CardinalLights, settings: RenderSettings) {
        val first = draws.size
        var last: Kind? = null
        val draw = IntArray(vertices.quads)
        val place = IntArray(vertices.quads)
        for (index in 0 until vertices.quads) {
            val quad = vertices.quad(index)
            val kind = Kind(quad.place.texture, quad.glint, quad.model, quad.surface)
            if (kind != last) draws += itemDraw(quad, blending, culled, hand, lights, settings)
            last = kind
            val target = draws.size - 1
            val list = draws[target].vertices
            draw[index] = target
            place[index] = list.quads
            if (quad.glint and ItemGlint.OVERLAY != 0) {
                list.ensure(1)
                val shield = vertices.shield ?: quad.place
                for (vertex in quad.start until quad.start + 4 * PackItemVertices.FLOATS step PackItemVertices.FLOATS) {
                    position(list, vertices.data, vertex, 0, origin)
                    list.add(shield.u(vertices.data[vertex + 3]))
                    list.add(shield.v(vertices.data[vertex + 4]))
                }
            } else {
                item(vertices.data, quad, list, origin, light)
            }
        }
        if (order == null) {
            for (index in first until draws.size) runs += Run(index, null, 0, draws[index].vertices.quads)
            return
        }
        val sorted = IntArray(vertices.quads) { place[order[it]] }
        for (index in 0 until vertices.quads) {
            val target = draw[order[index]]
            val run = runs.lastOrNull()
            if (index > 0 && run!!.draw == target) run.quads++ else runs += Run(target, sorted, index, 1)
        }
    }

    /** The draw of quads like [quad], without vertices yet */
    private fun itemDraw(quad: PackItemVertices.Quad, blending: Boolean, culled: Boolean, hand: Mat4f?, lights: CardinalLights, settings: RenderSettings): Draw {
        val glint = quad.glint
        val separate = glint and ItemGlint.OVERLAY != 0
        val variants = when {
            separate -> GLINT
            quad.model && staged -> if (culled) TRANSLUCENT_CULL else TRANSLUCENT
            quad.model -> variant(Style(blending, glint, culled = culled, pattern = quad.surface == TextureSurface.BLENDED, solid = glint != 0 || quad.surface == TextureSurface.OPAQUE))
            else -> (if (blending) ITEM_TRANSLUCENT else ITEM_CUTOUT)[if (glint == 0) 0 else if (quad.special) 2 else 1]
        }
        val texture = if (glint != 0) glintTexture(glint and ItemGlint.ARMOR != 0) else null
        val others = if (!separate && !(quad.model && staged)) others(texture) else emptyMap()
        val opaque = blending && !staged && quad.model && quad.surface == TextureSurface.OPAQUE
        val list = pool(quad).next()
        return Draw(program(variants), list, if (separate) texture else quad.place.texture, others, if (glint != 0) glintMatrix(glint) else null, hand, lights, if (opaque) settings.copy(blending = false) else settings)
    }

    private fun item(data: FloatArray, quad: PackItemVertices.Quad, target: PackVertices, origin: Vec3f, light: Int) {
        target.ensure(1)
        val lit = uv2(maxOf(light and 0x0F, quad.emission) or (maxOf((light shr 4) and 0x0F, quad.emission) shl 4))
        val m = matrices
        val x = m[0] * quad.normal.x + m[4] * quad.normal.y + m[8] * quad.normal.z
        val y = m[1] * quad.normal.x + m[5] * quad.normal.y + m[9] * quad.normal.z
        val z = m[2] * quad.normal.x + m[6] * quad.normal.y + m[10] * quad.normal.z
        val length = sqrt(x * x + y * y + z * z)
        val normal = if (length == 0.0f) 0 else PackVertices.normal(x / length, y / length, z / length)
        for (vertex in quad.start until quad.start + 4 * PackItemVertices.FLOATS step PackItemVertices.FLOATS) {
            position(target, data, vertex, 0, origin)
            target.add(PackVertices.color(data[vertex + PackItemVertices.COLOR].toRawBits()))
            target.add(quad.place.u(data[vertex + 3]))
            target.add(quad.place.v(data[vertex + 4]))
            target.add(OverlayTexture.NO_OVERLAY)
            target.add(lit)
            if (quad.special) {
                target.add(data[vertex + PackItemVertices.GLINT])
                target.add(data[vertex + PackItemVertices.GLINT + 1])
            }
            target.add(normal)
        }
    }

    companion object {
        private const val MAX_TRANSFORMS = 128
        private const val GLINT_SAMPLER = "GlintSampler"
        private fun entity(name: String) = PackShaderFamilies.ENTITIES.staged("entity_$name")
        private fun item(name: String) = listOf("", "_glint", "_glint_special").map { PackShaderFamilies.ITEMS.staged("item_$name$it") }

        private val SOLID = entity("solid")
        private val SOLID_GLINT = entity("solid_glint")
        private val CUTOUT = entity("cutout")
        private val CUTOUT_CULL = entity("cutout_cull")
        private val DISSOLVE = entity("cutout_dissolve")
        private val ARMOR = entity("armor_cutout_no_cull")
        private val ARMOR_GLINT = entity("armor_cutout_no_cull_glint")
        private val DECAL = entity("armor_decal_cutout_no_cull")
        private val PATTERN = entity("banner_pattern")
        private val TRANSLUCENT = entity("translucent")
        private val TRANSLUCENT_CULL = entity("translucent_cull")
        private val EMISSIVE = entity("translucent_emissive")
        private val WIND = entity("breeze_wind")
        private val EYES = entity("eyes")
        private val SWIRL = entity("energy_swirl")
        private val GLINT = PackShaderFamilies.GLINT.staged("glint")
        private val ITEM_CUTOUT = item("cutout")
        private val ITEM_TRANSLUCENT = item("translucent")

        /** The variant for [style] and those of the improved transparency pass */
        fun variant(style: Style): List<PackShaderVariant> = when {
            style.swirl != null -> SWIRL
            style.scroll != null -> WIND
            style.eyes -> EYES
            style.dissolve != null -> DISSOLVE
            style.pattern -> PATTERN
            style.glint != 0 -> if (style.solid) SOLID_GLINT else ARMOR_GLINT
            style.solid -> SOLID
            style.decal && !style.blending -> DECAL
            style.emissive -> EMISSIVE
            style.blending -> if (style.culled) TRANSLUCENT_CULL else TRANSLUCENT
            else -> if (style.culled) CUTOUT_CULL else CUTOUT
        }

        fun tint(tint: RGBColor, alpha: Float) = tint.rgba().let { RGBAColor(it.red, it.green, it.blue, (it.alpha * alpha + 0.5f).toInt().coerceIn(0, 0xFF)) }

        private fun channel(value: Float) = (value * 255.0f + 0.5f).toInt().coerceIn(0, 0xFF)

        /** The packed index of a [LightLevel] as `UV2` */
        private fun uv2(light: Int) = ((light and 0x0F) shl 4) or (((light shr 4) and 0x0F) shl 20)
    }
}
