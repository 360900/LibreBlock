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

package org.libreblock.gui.rendering.entities.feature.leash

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import org.libreblock.data.entities.leash.Leash
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.camera.fog.FogManager
import org.libreblock.gui.rendering.camera.view.person.FirstPersonView
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.feature.mesh.MeshedFeature
import org.libreblock.gui.rendering.entities.feature.register.FeatureRegister
import org.libreblock.gui.rendering.entities.model.code.EntityLight
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.light.LightmapBuffer
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.types.FogShader
import org.libreblock.gui.rendering.shader.types.LightShader
import org.libreblock.gui.rendering.shader.types.ViewProjectionShader
import org.libreblock.gui.rendering.shader.pack.PackFrame
import org.libreblock.gui.rendering.shader.pack.PackShaderFamilies
import org.libreblock.gui.rendering.shader.pack.PackVertices
import org.libreblock.gui.rendering.system.base.MeshUtil.buffer
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.builder.MeshBuilder
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import kotlin.math.hypot

/** The leash shader and its unbounded solid render type. */
class LeashRegister(private val renderer: EntitiesRenderer) : FeatureRegister {
    val shader = renderer.context.system.shader.create(libreblock("entities/leash"), ::LeashShader)
    override fun postInit() {
        shader.load()
    }
    class LeashShader(native: NativeShader) : Shader(native), ViewProjectionShader, LightShader, FogShader {
        override var viewProjectionMatrix: Mat4f by viewProjectionMatrix()
        override var cameraPosition: Vec3f by cameraPosition()
        override var fog: FogManager by fog()
        override val lightmap: LightmapBuffer by lightmap()
        var colorModulator by uniform("uColorModulator", Vec4f(1.0f, 1.0f, 1.0f, 1.0f))
    }
}
/** The one or four leashes of an entity, drawn in the solid pass before the name tag. */
class LeashFeature(renderer: EntityRenderer<*>) : MeshedFeature<Mesh>(renderer) {
    var ropes: List<Pair<Vec3d, Vec3d>> = emptyList()
        private set
    var lights: List<Pair<LightLevel, LightLevel>> = emptyList()
        private set
    var placements: List<List<Pair<Vec3f, Vec3f>>> = emptyList()
        private set
    /** The vertices for the shaders of a resource pack */
    private var pack: PackVertices? = null

    override fun compute() {
        pack = null
        ropes = emptyList()
        lights = emptyList()
        placements = emptyList()
        val entity = renderer.entity
        val holder = entity.attachment.leashHolder
        if (holder == null) {
            mesh = null
            return
        }
        val partial = entity.renderInfo.partial()
        val holderPartial = holder.renderInfo.partial()
        val context = renderer.renderer.context
        val firstPerson = holder === entity.session.player && holder === entity.session.camera.entity && context.camera.view.view is FirstPersonView
        val pairs = Leash.ropes(entity, holder, partial, holderPartial, firstPerson)
        val startLight = EntityLight.leash(entity, partial, entity.session.world::getLight)
        val endLight = EntityLight.leash(holder, holderPartial, holder.session.world::getLight)
        ropes = pairs
        lights = pairs.map { startLight to endLight }
        val offset = context.camera.offset.offset
        val copies = renderer.copyOffsets
        val renderShift = (renderer.positionOverride ?: entity.renderInfo.position) - Leash.position(entity, partial) + Vec3d(renderer.renderOffset)
        val builder = object : MeshBuilder(context, LeashMeshStruct, PrimitiveTypes.TRIANGLE_STRIP, copies.size * pairs.size * LeashMesh.VERTICES) {}
        val pack = if (context.packEffects != null) PackVertices(PackShaderFamilies.COLOR_LIGHT.stride, copies.size * pairs.size * LeashMesh.VERTICES / 4) else null
        placements = copies.map { copy ->
            pairs.map { (start, end) ->
                val shift = renderShift + Vec3d(copy)
                val origin = Vec3f(start + shift - offset)
                LeashMesh.vertices(start, end, pairs.size == 4, startLight, endLight) { point, color, light ->
                    builder.data.add(origin.x + point.x, origin.y + point.y, origin.z + point.z, color.rgba.buffer(), light.index.buffer())
                    pack?.add(origin.x + point.x, origin.y + point.y, origin.z + point.z)
                    pack?.add(PackVertices.color(color.rgba))
                    pack?.add(PackFrame.light(light))
                }
                origin to Vec3f(end + shift - offset)
            }
        }
        this.pack = pack
        mesh = if (builder._data == null) null else builder.bake()
    }

    override fun collect(drawer: EntityDrawer) {
        if (mesh != null && renderer.showsLeash) super.collect(drawer)
    }

    override fun draw(mesh: Mesh) {
        renderer.renderer.context.system.set(SETTINGS)
        val effects = renderer.renderer.context.packEffects
        if (effects != null) {
            val packed = pack
            if (packed != null && effects.leash(packed, LeashMesh.VERTICES)) return
            effects.skipWorld(mesh.buffer.vertices, PackShaderFamilies.COLOR_LIGHT.stride)
        }
        renderer.renderer.features.leash.shader.use()
        for (first in 0 until mesh.buffer.vertices step LeashMesh.VERTICES) {
            mesh.buffer.draw(first, LeashMesh.VERTICES)
        }
    }
    data class LeashMeshStruct(
        val position: Vec3f,
        val color: RGBAColor,
        val light: Float,
    ) {
        companion object : MeshStruct(LeashMeshStruct::class)
    }
    private companion object {
        val SETTINGS = RenderSettings(faceCulling = false)
    }
}

internal object LeashMesh {
    private const val SEGMENTS = 24
    private const val WIDTH = 0.05f
    const val VERTICES = (SEGMENTS + 1) * 4
    private val LIGHT = RGBAColor(127, 102, 76)
    private val DARK = RGBAColor(89, 71, 53)

    fun vertices(start: Vec3d, end: Vec3d, taut: Boolean, startLight: LightLevel, endLight: LightLevel, emit: (Vec3f, RGBAColor, LightLevel) -> Unit) {
        val (dx, dy, dz) = Vec3f(end - start)
        if (dx == 0.0f && dz == 0.0f) return
        val h = (WIDTH / 2.0f) / hypot(dx.toDouble(), dz.toDouble())
        val sideX = (dz * h).toFloat()
        val sideZ = (dx * h).toFloat()
        for (pass in 0..1) {
            for (i in 0..SEGMENTS) {
                val k = if (pass == 0) i else SEGMENTS - i
                val t = k.toFloat() / SEGMENTS
                val x = dx * t
                val z = dz * t
                val remaining = 1.0f - t
                val y = when {
                    taut -> dy * t
                    dy > 0.0f -> dy * (t * t)
                    else -> dy - dy * (remaining * remaining)
                }
                val color = if (k % 2 == pass) DARK else LIGHT
                val light = LightLevel(
                    (startLight.block + t * (endLight.block - startLight.block)).toInt(),
                    (startLight.sky + t * (endLight.sky - startLight.sky)).toInt(),
                )
                emit(Vec3f(x - sideX, y + (1 - pass) * WIDTH, z + sideZ), color, light)
                emit(Vec3f(x + sideX, y + pass * WIDTH, z - sideZ), color, light)
            }
        }
    }
}
