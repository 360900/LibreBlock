/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.simple

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPosition.Companion.clampX
import org.libreblock.data.world.positions.BlockPosition.Companion.clampY
import org.libreblock.data.world.positions.BlockPosition.Companion.clampZ
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.framebuffer.world.overlay.OverlayFactory
import org.libreblock.gui.rendering.framebuffer.world.overlay.OverlayManager.Companion.OVERLAY_Z
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.shader.pack.PackShaderFamilies
import org.libreblock.gui.rendering.shader.pack.model.PackPlace
import org.libreblock.gui.rendering.shader.pack.world.PackEffects
import org.libreblock.gui.rendering.system.base.MeshUtil.quadVertices
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.integrated.SimpleTextureMeshBuilder
import kotlin.math.floor

class WaterOverlay(context: RenderContext) : SimpleOverlay(context) {
    private val player get() = context.requireSession().player
    override val texture: Texture = context.textures.static.create(TEXTURE)
    override val render: Boolean
        get() = context.camera.view.view.renderOverlays && player.gamemode != Gamemodes.SPECTATOR && (context.requireSession().camera.entity as? LivingEntity)?.isSleeping != true && player.physics.submersion.eye is WaterFluid
    override var color: RGBAColor = super.color
    override val uvStart: Vec2f get() = Vec2f(u + SPAN, v)
    override val uvEnd: Vec2f get() = Vec2f(u, v + SPAN)

    private var u = 0.0f
    private var v = 0.0f
    private var projection = Mat4f()

    override fun createMesh(): Mesh {
        val mesh = SimpleTextureMeshBuilder(context)
        for (column in HudSpec.repeatCells(uvStart.x, uvEnd.x)) for (row in HudSpec.repeatCells(uvStart.y, uvEnd.y)) {
            val left = column[0] * 2.0f - 1.0f
            val right = column[1] * 2.0f - 1.0f
            val top = 1.0f - row[0] * 2.0f
            val bottom = 1.0f - row[1] * 2.0f
            vertex(mesh, left, bottom, column[2], row[3])
            vertex(mesh, left, top, column[2], row[2])
            vertex(mesh, right, top, column[3], row[2])
            vertex(mesh, right, bottom, column[3], row[3])
            mesh.addIndexQuad()
        }
        return mesh.bake()
    }

    private fun vertex(mesh: SimpleTextureMeshBuilder, x: Float, y: Float, u: Float, v: Float) {
        val corner = HudSpec.waterCorner(projection, x, y)
        mesh.addVertex(corner.x, corner.y, OVERLAY_Z, texture, texture.transformUV(Vec2f(u, v)), color)
    }

    override fun drawPack(mesh: Mesh): Boolean {
        val effects = context.packEffects ?: return false
        if (effects.screen(projection, PackPlace.repeated(texture), PackEffects.SCREEN, floatArrayOf(uvStart.x, uvEnd.y, uvEnd.x, uvEnd.y, uvEnd.x, uvStart.y, uvStart.x, uvStart.y), color)) return true
        effects.skipScreen(mesh.buffer.quadVertices(), PackShaderFamilies.TEXTURE_COLOR.stride)
        return false
    }

    override fun draw() {
        val physics = player.physics
        val position = physics.position
        val eye = BlockPosition(floor(position.x).toInt().clampX(), floor(physics.eyeY).toInt().clampY(), floor(position.z).toInt().clampZ())
        val brightness = context.requireSession().world.getBrightness(eye)
        val color = HudSpec.waterColor(brightness).let { RGBAColor(it ushr 16 and 0xFF, it ushr 8 and 0xFF, it and 0xFF, it ushr 24 and 0xFF) }
        val rotation = physics.rotation
        val u = HudSpec.waterU(rotation.yaw)
        val v = HudSpec.waterV(rotation.pitch)
        val projection = context.camera.matrix.perspective(context.camera.matrix.handFov, Vec2f(context.window.size))
        if (this.color != color || this.u != u || this.v != v || this.projection != projection) {
            this.color = color
            this.u = u
            this.v = v
            this.projection = projection
            invalid = true
        }

        super.draw()
    }


    companion object : OverlayFactory<WaterOverlay> {
        private const val SPAN = 4.0f
        private val TEXTURE = minecraft("misc/underwater").texture()

        override fun build(context: RenderContext): WaterOverlay {
            return WaterOverlay(context)
        }
    }
}
