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
package org.libreblock.gui.rendering.entities.renderer.decoration

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.entities.LightningBolt
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.factory.RegisteredEntityModelFactory
import org.libreblock.gui.rendering.entities.feature.mesh.MeshedFeature
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextFeature
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.entities.renderer.decoration.SpriteEntityLogic.Lightning
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.shader.pack.PackShaderFamilies
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.MeshUtil.buffer
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.builder.MeshBuilder
import org.libreblock.gui.rendering.util.mesh.integrated.GenericColorMeshBuilder
import kotlin.time.Duration

/**
 * Behavior 84: the lightning bolt, untextured additive quads shaped by the client-side seed, which the bolt redraws on every re-flash.
 * This is the only drawing of the bolt; the sky only takes the flash counter (rendering/sky rules 6 and 56).
 */
class LightningBoltRenderer(renderer: EntitiesRenderer, entity: LightningBolt) : EntityRenderer<LightningBolt>(renderer, entity) {
    override val showsName get() = false
    override val cullingExempt get() = true
    private val bolt = BoltFeature(this).register()

    class BoltFeature(private val bolt: LightningBoltRenderer) : MeshedFeature<Mesh>(bolt) {
        private var seed: Long? = null
        private var offset: BlockPosition? = null
        override val layer get() = EntityLayer.Translucent
        override val priority get() = BillboardTextFeature.GEOMETRY_PRIORITY

        override fun update(delta: Duration) {
            super.update(delta)
            val offset = renderer.renderer.context.camera.offset.offset
            val seed = bolt.entity.flashes.seed
            if (mesh != null && offset == this.offset && seed == this.seed) return
            this.offset = offset
            this.seed = seed
            val origin = Vec3f(renderer.entity.renderInfo.position - offset)
            val quads = Lightning.quads(seed)
            val packed = COLOR.rgba.buffer()
            val mesh = object : MeshBuilder(renderer.renderer.context, GenericColorMeshBuilder.GenericColorMeshStruct, PrimitiveTypes.TRIANGLE, quads.size * 6) {}
            for (quad in quads) for (index in QUAD_TRIANGLES) {
                val vertex = quad[index]
                mesh.data.add(origin.x + vertex.x, origin.y + vertex.y, origin.z + vertex.z, packed)
            }
            this.mesh = mesh.bake()
        }

        override fun draw(mesh: Mesh) {
            val context = renderer.renderer.context
            context.system.set(SETTINGS)
            val offset = offset
            val seed = seed
            val effects = context.packEffects
            if (effects != null) {
                val quads = seed?.let(Lightning::quads)
                if (offset != null && quads != null && effects.lightning(quads, Vec3f(renderer.entity.renderInfo.position - offset), COLOR)) return
                if (quads != null) effects.skipWorld(quads.sumOf { it.size }, PackShaderFamilies.COLOR.stride)
            }
            val shader = renderer.renderer.features.lightning.shader
            shader.use()
            super.draw(mesh)
        }
    }

    companion object : RegisteredEntityModelFactory<LightningBolt> {
        /** Each quad lists bottom right, top right, top left, bottom left, which faces outwards. */
        val QUAD_TRIANGLES = intArrayOf(0, 1, 2, 2, 3, 0)

        private val COLOR = RGBAColor(Lightning.COLOUR[0], Lightning.COLOUR[1], Lightning.COLOUR[2], Lightning.COLOUR[3])

        /** Additive blending with source alpha on colour and alpha, back-face culling, normal depth test and write (rendering/sky rule 56 and its draw state table). */
        val SETTINGS = RenderSettings(blending = true, sourceRGB = BlendingFunctions.SOURCE_ALPHA, destinationRGB = BlendingFunctions.ONE, sourceAlpha = BlendingFunctions.SOURCE_ALPHA, destinationAlpha = BlendingFunctions.ONE)
        override val identifier = LightningBolt.identifier

        override fun create(renderer: EntitiesRenderer, entity: LightningBolt) = LightningBoltRenderer(renderer, entity)
    }
}
