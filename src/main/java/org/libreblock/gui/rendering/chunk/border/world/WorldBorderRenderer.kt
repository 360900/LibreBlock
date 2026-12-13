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

package org.libreblock.gui.rendering.chunk.border.world

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec4.f.Vec4f
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.time.TimeUtil.now
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.border.world.mesh.WorldBorderMeshBuilder
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.layer.LayerTransparency
import org.libreblock.gui.rendering.system.base.layer.RenderLayer
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.protocol.network.session.play.tick.TickTimer

class WorldBorderRenderer(
    override val context: RenderContext,
) : WorldRenderer {
    override val layers = LayerSettings()
    private val shader = context.system.shader.create(libreblock("world/border")) { WorldBorderShader(it) }
    private val session = context.requireSession()
    private val border = session.world.border
    private lateinit var texture: Texture
    private var geometry: WorldBorderWall.Geometry? = null
    private var meshes: Array<Mesh>? = null

    @Volatile
    private var tick = now()

    private val partial: Float get() = ((now() - tick) / TickTimer.GAME.interval).toFloat().coerceIn(0.0f, 1.0f)

    override fun registerLayers() {
        layers.register(WorldBorderLayer, shader, this::draw)
    }

    override fun init(latch: AbstractLatch) {
        texture = context.textures.static.create(TEXTURE)
        session.ticker += { tick = now() }
    }

    override fun postInit(latch: AbstractLatch) {
        shader.load()
        context.textures.static.use(shader)
    }

    private fun rebuild(camera: Vec3d, range: Double, partial: Float): Array<Mesh> {
        meshes?.forEach { it.unload() }
        val far = maxOf(4.0 * range, CLOUD_RANGE * ChunkSize.SECTION_WIDTH_X.toDouble()).toFloat()
        val geometry = WorldBorderWall.Geometry(border, camera, range, far, partial)
        val meshes = Array(4) { WorldBorderMeshBuilder(context, geometry, it).bake().apply { load() } }
        this.geometry = geometry
        this.meshes = meshes
        return meshes
    }

    private fun draw() {
        if (texture.state != TextureStates.LOADED) return
        val camera = context.camera.view.view.eyePosition
        val range = session.world.view.viewDistance * ChunkSize.SECTION_WIDTH_X.toDouble()
        val partial = this.partial
        val alpha = WorldBorderWall.alpha(border, camera.x, camera.z, range, partial)
        if (alpha <= 0.0f) return

        val geometry = this.geometry
        val meshes = if (geometry == null || !geometry.isValid(border, camera, partial)) rebuild(camera, range, partial) else this.meshes!!

        val tint = WorldBorderWall.tint(border.state)
        shader.tint = Vec4f((tint shr 16 and 0xFF) / 255.0f, (tint shr 8 and 0xFF) / 255.0f, (tint and 0xFF) / 255.0f, alpha)
        shader.offset = this.geometry!!.offset(context.camera.offset.offset.let { Vec3d(it.x, it.y, it.z) })
        shader.textureOffset = WorldBorderWall.scroll(System.nanoTime() / 1_000_000L)
        shader.texture = texture.shaderId
        shader.uvEnd = texture.renderData.transformUV(Vec2f(1.0f, 1.0f))
        shader.textureSize = Vec2f(texture.size.x.toFloat(), texture.size.y.toFloat())
        shader.maxLevel = minOf(WorldBorderWall.MAX_MIP_LEVEL, texture.mipmaps, 31 - minOf(texture.size.x, texture.size.y).countLeadingZeroBits())

        for (side in WorldBorderWall.sides(border, camera.x, camera.z, range, partial)) {
            meshes[side].draw()
        }
    }

    override fun unload() {
        meshes?.forEach { it.unload() }
        meshes = null
        geometry = null
    }

    object WorldBorderLayer : RenderLayer {
        override val settings = RenderSettings(
            blending = true,
            sourceRGB = BlendingFunctions.SOURCE_ALPHA,
            destinationRGB = BlendingFunctions.ONE,
            sourceAlpha = BlendingFunctions.ZERO,
            destinationAlpha = BlendingFunctions.ONE, // the world target's alpha is its coverage over the sky (PostBlend.OVER)
            faceCulling = false,
        )
        override val priority get() = 3000
        override val transparency get() = LayerTransparency.TRANSLUCENT
    }

    companion object : RendererBuilder<WorldBorderRenderer> {
        const val CLOUD_RANGE = 128

        private val TEXTURE = minecraft("misc/forcefield").texture()

        override fun build(context: RenderContext) = WorldBorderRenderer(context)
    }
}
