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

package org.libreblock.gui.rendering.sky.weather

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.data.registries.biomes.BiomePrecipitation
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.environment.Precipitation
import org.libreblock.data.world.environment.WeatherSheets
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPosition.Companion.clampY
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.fog.FogManager
import org.libreblock.gui.rendering.particle.ParticleLight
import org.libreblock.gui.rendering.renderer.renderer.AsyncRenderer
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.types.FogShader
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.shader.types.ViewProjectionShader
import org.libreblock.gui.rendering.shader.pack.world.PackParticles
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.MeshUtil.buffer
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.layer.LayerTransparency
import org.libreblock.gui.rendering.system.base.layer.RenderLayer
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.base.texture.TextureManager
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.builder.MeshBuilder
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.math.LegacyRandom
import kotlin.math.floor

/** Rain and snow sheets around the camera (rendering/sky, rules 48 to 51). */
class WeatherRenderer(
    val session: PlaySession,
    override val context: RenderContext,
) : WorldRenderer, AsyncRenderer {
    override val layers = LayerSettings()
    private val shader = context.system.shader.create(libreblock("sky/weather")) { WeatherShader(it) }
    private val profile = context.environment.profiles.rendering.overlay.weather
    private lateinit var rain: Texture
    private lateinit var snow: Texture
    private val random = LegacyRandom()

    private var mesh: Mesh? = null
    private var pending: MeshBuilder? = null
    private var empty = true

    /** The rain and snow sheets for the shaders of a resource pack */
    private var packRain: PackParticles.Sheets? = null
    private var packSnow: PackParticles.Sheets? = null

    override fun registerLayers() {
        layers.register(WeatherLayer, shader, this::draw, skip = { mesh == null || empty })
    }

    override fun init(latch: AbstractLatch) {
        rain = context.textures.static.create(minecraft("environment/rain").texture())
        snow = context.textures.static.create(minecraft("environment/snow").texture())
    }

    override fun postInit(latch: AbstractLatch) {
        shader.load()
        context.textures.static.use(shader)
    }

    override fun prepareDrawAsync() {
        val world = session.world
        val level = world.weather.rain
        if (level <= 0.0f || (!profile.rain && !profile.snow)) {
            pending = null
            empty = true
            return
        }
        val camera = context.camera.view.view.eyePosition
        val offset = context.camera.offset.offset
        val radius = profile.radius
        val cameraX = floor(camera.x).toInt()
        val cameraY = floor(camera.y).toInt()
        val cameraZ = floor(camera.z).toInt()
        val time = world.time.age
        val partial = world.environment.partial
        val lightmap = context.light.map.buffer
        val texel = { block: Int, sky: Int -> lightmap.color(sky, block) }
        val builder = WeatherMeshBuilder(context, (2 * radius + 1) * (2 * radius + 1) * 6)
        var count = 0
        val snowColumns = ArrayList<Column>()
        val rainColumns = ArrayList<Column>()
        for ((dx, dz) in WeatherSheets.columns(radius)) {
            val x = cameraX + dx
            val z = cameraZ + dz
            val height = Precipitation.height(world, x, z)
            val bottom = maxOf(cameraY - radius, height)
            val top = maxOf(cameraY + radius, height)
            if (bottom == top) continue
            val precipitation = Precipitation.at(world, x, cameraY, z) ?: continue
            val position = BlockPosition(x, maxOf(cameraY, height).clampY(), z)
            val light = light(world[position], world.getLight(position))
            val column = Column(dx, dz, bottom, top, light.block, light.sky)
            if (precipitation == BiomePrecipitation.RAIN) rainColumns += column else snowColumns += column
        }
        val pack = context.packParticles != null
        packRain = null
        packSnow = null
        fun add(columns: List<Column>, snowing: Boolean) {
            val texture = if (snowing) snow else rain
            val sheets = if (pack) PackParticles.Sheets(texture).also { if (snowing) packSnow = it else packRain = it } else null
            if (!texture.uploaded) return
            val max = texture.transformUV(Vec2f(1.0f, 1.0f))
            for ((dx, dz, bottom, top, block, sky) in columns) {
                val x = cameraX + dx
                val z = cameraZ + dz
                val (hx, hz) = WeatherSheets.halfWidths(dx, dz)
                if (hx.isNaN() || hz.isNaN()) continue
                val distanceX = x + 0.5 - camera.x
                val distanceZ = z + 0.5 - camera.z
                val alpha = WeatherSheets.alpha(if (snowing) WeatherSheets.SNOW_ALPHA else WeatherSheets.RAIN_ALPHA, distanceX * distanceX + distanceZ * distanceZ, radius, level)
                val color = if (snowing) WeatherSheets.light(WeatherSheets.snowLight(block), WeatherSheets.snowLight(sky), texel) else WeatherSheets.light(block, sky, texel)
                val (u, v) = if (snowing) WeatherSheets.snowOffset(x, z, time, partial, random) else 0.0f to WeatherSheets.rainOffset(x, z, time, partial, WeatherSheets.rainSpeed(x, z, random))
                val (topV, bottomV) = WeatherSheets.v(bottom, top, v)
                val cx = (x + 0.5 - offset.x).toFloat()
                val cz = (z + 0.5 - offset.z).toFloat()
                val low = (bottom - offset.y).toFloat()
                val high = (top - offset.y).toFloat()
                for (index in QUAD) {
                    val right = index == 1 || index == 2
                    val upper = index < 2
                    builder.add(if (right) cx + hx else cx - hx, if (upper) high else low, if (right) cz + hz else cz - hz, if (right) u + 1.0f else u, if (upper) topV else bottomV, texture, max, color, alpha)
                }
                if (sheets != null) for (index in 0 until 4) {
                    val right = index == 1 || index == 2
                    val upper = index < 2
                    sheets.add(
                        if (right) cx + hx else cx - hx, if (upper) high else low, if (right) cz + hz else cz - hz, if (right) u + 1.0f else u, if (upper) topV else bottomV,
                        alpha, if (snowing) WeatherSheets.snowLight(block) else block, if (snowing) WeatherSheets.snowLight(sky) else sky,
                    )
                }
                count++
            }
        }
        if (profile.rain) add(rainColumns, false)
        if (profile.snow) add(snowColumns, true)
        if (count == 0) {
            builder.drop()
            pending = null
            empty = true
            return
        }
        pending = builder
    }

    private data class Column(val dx: Int, val dz: Int, val bottom: Int, val top: Int, val block: Int, val sky: Int)

    override fun unload() {
        mesh?.unload()
        mesh = null
        pending?.drop()
        pending = null
    }

    override fun postPrepareDraw() {
        val pending = this.pending
        this.pending = null
        if (pending == null) {
            if (empty) mesh?.unload()?.also { mesh = null }
            return
        }
        mesh?.unload()
        mesh = pending.bake().apply { load() }
        empty = false
    }

    private fun draw() {
        if (packRain != null || packSnow != null) if (context.packParticles?.draw(packRain, packSnow) == true) return
        mesh?.draw()
    }

    private class WeatherMeshBuilder(context: RenderContext, vertices: Int) : MeshBuilder(context, WeatherMeshStruct, PrimitiveTypes.TRIANGLE, vertices / 3 + 1) {
        fun add(x: Float, y: Float, z: Float, u: Float, v: Float, texture: ShaderTexture, max: Vec2f, color: FloatArray, alpha: Float) {
            data.add(x, y, z, u, v, texture.shaderId.buffer())
            data.add(max.x, max.y, color[0], color[1], color[2], alpha)
        }
    }

    private data class WeatherMeshStruct(val position: Vec3f, val uv: Vec2f, val texture: ShaderTexture, val max: Vec2f, val color: Vec3f, val alpha: Float) {
        companion object : MeshStruct(WeatherMeshStruct::class)
    }

    private class WeatherShader(native: NativeShader) : Shader(native), TextureShader, ViewProjectionShader, FogShader {
        override var textures: TextureManager by textureManager()
        override var viewProjectionMatrix: Mat4f by viewProjectionMatrix()
        override var cameraPosition: Vec3f by cameraPosition()
        override var fog: FogManager by fog()
    }

    private object WeatherLayer : RenderLayer {
        override val settings = RenderSettings(blending = true, faceCulling = false, depthMask = false, sourceRGB = BlendingFunctions.SOURCE_ALPHA, destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA, sourceAlpha = BlendingFunctions.ONE, destinationAlpha = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA)
        override val priority get() = 2600
        override val transparency get() = LayerTransparency.TRANSLUCENT
        override val oitPhase get() = RenderLayer.OitPhase.WEATHER
    }

    companion object : RendererBuilder<WeatherRenderer> {
        private val QUAD = intArrayOf(0, 1, 2, 2, 3, 0)

        override fun build(context: RenderContext) = WeatherRenderer(context.requireSession(), context)

        /** Light of a weather column sampled over [state] with engine light [light]: block light raised to the emission, both levels 15 when [state] renders emissive. */
        fun light(state: BlockState?, light: LightLevel): LightLevel {
            if (ParticleLight.emissive(state)) return LightLevel.MAX
            return light.with(block = maxOf(light.block, state?.luminance ?: 0))
        }
    }
}
