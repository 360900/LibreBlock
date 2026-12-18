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
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct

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
    override fun collect(drawer: EntityDrawer) {
        ropes = emptyList()
        lights = emptyList()
        placements = emptyList()
        val entity = renderer.entity
        val holder = entity.attachment.leashHolder
        if (holder == null) {
            mesh = null
            return
        }
        val partial = entity.renderInfo.partial(renderer.renderer.time)
        val holderPartial = holder.renderInfo.partial(renderer.renderer.time)
        val context = renderer.renderer.context
        val firstPerson = holder === entity.session.player && holder === entity.session.camera.entity && context.camera.view.view is FirstPersonView
        val pairs = Leash.ropes(entity, holder, partial, holderPartial, firstPerson)
        val startLight = EntityLight.leash(entity, partial, entity.session.world::getLight)
        val endLight = EntityLight.leash(holder, holderPartial, holder.session.world::getLight)
        ropes = pairs
        lights = pairs.map { startLight to endLight }
        val offset = context.camera.offset.offset
        placements = renderer.copyOffsets.map { copy ->
            pairs.map { pair ->
                val start = pair.first + Vec3d(copy.x.toDouble(), copy.y.toDouble(), copy.z.toDouble())
                Vec3f((start.x - offset.x).toFloat(), (start.y - offset.y).toFloat(), (start.z - offset.z).toFloat()) to
                    Vec3f((pair.second.x - offset.x).toFloat(), (pair.second.y - offset.y).toFloat(), (pair.second.z - offset.z).toFloat())
            }
        }
        // The rope width, colour and shape are not specified: keep the pipeline ready but submit no geometry.
        mesh = null
    }
    override fun draw(mesh: Mesh) {
        renderer.renderer.context.system.set(SETTINGS)
        renderer.renderer.features.leash.shader.use()
        super.draw(mesh)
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
