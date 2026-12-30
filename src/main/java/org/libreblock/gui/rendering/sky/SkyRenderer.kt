/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.sky

import de.bixilon.kmath.mat.mat3.f.Mat3f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.environment.EnvColor
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.data.world.environment.SkyBox
import org.libreblock.data.world.time.MoonPhases
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.fog.FogType
import org.libreblock.gui.rendering.events.CameraMatrixChangeEvent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.shader.AbstractShader
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.IntegratedBufferTypes
import org.libreblock.gui.rendering.system.base.MeshUtil.buffer
import org.libreblock.gui.rendering.system.base.PolygonModes
import org.libreblock.gui.rendering.system.base.RenderingCapabilities
import org.libreblock.gui.rendering.system.base.buffer.frame.Framebuffer
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.texture.TextureModes
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.layer.OpaqueLayer
import org.libreblock.gui.rendering.system.base.layer.RenderLayer
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.builder.MeshBuilder
import org.libreblock.gui.rendering.util.mesh.integrated.PositionOnlyMeshStruct
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.session.play.PlaySession

/** Draws the sky box of the dimension type: dome, sunrise fan, sun, moon, stars, occluder, end sky and end flash (rendering/sky, rules 7 to 16). */
class SkyRenderer(
    val session: PlaySession,
    override val context: RenderContext,
) : WorldRenderer {
    override val layers = LayerSettings()
    private val environment = session.world.environment
    private val sessionCamera = environment.camera
    private val shader = context.system.shader.create(libreblock("sky/environment")) { SkyShader(it) }
    private val occluderShader = context.system.shader.create(libreblock("sky/occluder")) { OccluderShader(it) }
    private val blitShader = BlitShader(context.system.shader.create(vertex = libreblock("sky/blit.vsh"), fragment = libreblock("sky/blit.fsh")))
    private var target: Framebuffer? = null
    private val fogShaders = HashSet<AbstractShader>()
    private var blitSky = false
    private var solidTextPrepared = false
    var matrix = Mat4f()
        private set
    private var projection = Mat4f()

    private lateinit var white: ShaderTexture
    private lateinit var sun: Texture
    private lateinit var moon: List<Pair<Texture, Array<Vec2f>>>
    private lateinit var endSky: Texture
    private lateinit var endFlash: Texture

    private lateinit var dome: Mesh
    private lateinit var fan: Mesh
    private lateinit var sunMesh: Mesh
    private lateinit var moonMeshes: List<Mesh>
    private lateinit var stars: Mesh
    private lateinit var endMesh: Mesh
    private lateinit var flashMesh: Mesh
    private lateinit var screen: Mesh
    private var meshes: List<Mesh> = emptyList()
    private var revision = -1

    /** The session ticks on until it is released, also after a failed attach: its environment reads its own camera again. */
    override fun unload() {
        environment.camera = sessionCamera
        deleteTarget()
        for (mesh in meshes) mesh.dispose()
        meshes = emptyList()
    }

    private fun texture(path: ResourceLocation) = context.textures.static.create(path.texture())

    private fun celestial(name: String) = context.textures.static.sprite(TextureAtlasType.CELESTIALS, minecraft(name))

    private fun loadTextures() {
        white = context.textures.whiteTexture.texture
        val celestials = minecraft("environment/celestial/sun").texture() in context.environment.assets
        sun = if (celestials) celestial("sun") else texture(minecraft("environment/sun"))
        endSky = texture(minecraft("environment/end_sky"))
        endFlash = celestial("end_flash")
        val modern = minecraft("environment/celestial/moon/full_moon").texture() in context.environment.assets
        moon = if (modern) MOON_PHASES.map { celestial("moon/$it") to SkyGeometry.MOON_UV } else {
            val sheet = texture(minecraft("environment/moon_phases"))
            LEGACY_MOON.map { (column, row) -> sheet to SkyGeometry.MOON_UV.map { Vec2f((column + it.x) / 4.0f, (row + it.y) / 2.0f) }.toTypedArray() }
        }
    }

    override fun init(latch: AbstractLatch) {
        environment.camera = { context.cameraOrNull?.view?.view?.eyePosition }
        environment.winScreen = { context.renderer[GUIRenderer]?.gui?.winScreen == true }
        loadTextures()
    }

    /** A resource reload: reads its textures again and rebuilds the meshes. */
    fun reload() {
        loadTextures()
        if (::dome.isInitialized) buildMeshes()
    }

    private fun builder(vertices: Int) = SkyMeshBuilder(context, vertices)

    private fun SkyMeshBuilder.fan(points: List<Vec3f>, alphas: (Int) -> Float = { 1.0f }) {
        for (index in 1 until points.size - 1) {
            add(points[0], alpha = alphas(0))
            add(points[index], alpha = alphas(index))
            add(points[index + 1], alpha = alphas(index + 1))
        }
    }

    private fun SkyMeshBuilder.quad(corners: List<Vec3f>, uv: Array<Vec2f>, texture: Texture?, color: Float = 1.0f) {
        for (index in intArrayOf(0, 1, 2, 2, 3, 0)) {
            val coordinates = texture?.transformUV(uv[index]) ?: Vec2f(0.0f, 0.0f)
            add(corners[index], coordinates, texture ?: white, color)
        }
    }

    override fun postInit(latch: AbstractLatch) {
        shader.load()
        occluderShader.load()
        blitShader.load()
        buildMeshes()

        context.events.listen<CameraMatrixChangeEvent> {
            projection = SkyGeometry.depthRange(it.projectionMatrix, NEAR, FAR, context.system.zeroToOneDepth)
            matrix = projection * Mat4f(Mat3f(it.viewMatrix))
        }
    }

    /** The meshes hold texture layers and uv extents, which a static texture reload can change. */
    private fun buildMeshes() {
        for (mesh in meshes) mesh.dispose()
        dome = builder(8 * 3).apply { fan(SkyGeometry.DOME) }.bake()
        fan = builder(16 * 3).apply { fan(SkyGeometry.sunriseFanLocal()) { if (it == 0) 1.0f else 0.0f } }.bake()
        sunMesh = builder(6).apply { quad(SkyGeometry.CORNERS.map { Vec3f(it.x * SkyGeometry.SUN_SIZE, SkyGeometry.CELESTIAL_HEIGHT, it.y * SkyGeometry.SUN_SIZE) }, SkyGeometry.CORNER_UV, sun) }.bake()
        moonMeshes = moon.map { (texture, uv) -> builder(6).apply { quad(SkyGeometry.CORNERS.map { Vec3f(it.x * SkyGeometry.MOON_SIZE, SkyGeometry.CELESTIAL_HEIGHT, it.y * SkyGeometry.MOON_SIZE) }, uv, texture) }.bake() }
        stars = builder(SkyGeometry.STARS.size * 6).apply { for (star in SkyGeometry.STARS) quad(star, SkyGeometry.CORNER_UV, null) }.bake()
        endMesh = builder(36).apply {
            for (face in SkyGeometry.END_FACES) for (index in intArrayOf(0, 1, 2, 2, 3, 0)) add(face[index], endSky.transformUV(SkyGeometry.END_UV[index]), endSky)
        }.bake()
        flashMesh = builder(6).apply { quad(SkyGeometry.CORNERS.map { Vec3f(it.x * SkyGeometry.END_FLASH_SIZE, SkyGeometry.CELESTIAL_HEIGHT, it.y * SkyGeometry.END_FLASH_SIZE) }, SkyGeometry.CORNER_UV, endFlash) }.bake()
        screen = object : MeshBuilder(context, PositionOnlyMeshStruct, PrimitiveTypes.TRIANGLE, 3) {}.apply {
            val far = if (context.system.zeroToOneDepth) 0.0f else -1.0f
            data.add(-1.0f, -1.0f, far); data.add(3.0f, -1.0f, far); data.add(-1.0f, 3.0f, far)
        }.bake()
        meshes = listOf(dome, fan, sunMesh, stars, endMesh, flashMesh, screen) + moonMeshes
        for (mesh in meshes) mesh.load()
        revision = context.textures.static.revision
    }

    private fun blend(source: BlendingFunctions, destination: BlendingFunctions, sourceAlpha: BlendingFunctions, destinationAlpha: BlendingFunctions) {
        context.system.enable(RenderingCapabilities.BLENDING)
        context.system.setBlendFunction(source, destination, sourceAlpha, destinationAlpha)
    }

    private fun overlay() = blend(BlendingFunctions.SOURCE_ALPHA, BlendingFunctions.ONE, BlendingFunctions.ONE, BlendingFunctions.ZERO)
    private fun translucent() = blend(BlendingFunctions.SOURCE_ALPHA, BlendingFunctions.ONE_MINUS_SOURCE_ALPHA, BlendingFunctions.ONE, BlendingFunctions.ONE_MINUS_SOURCE_ALPHA)

    private fun draw(mesh: Mesh, model: Mat4f = IDENTITY, tint: EnvColor = EnvColor.WHITE, flags: Int = 0, texture: ShaderTexture = white) {
        val id = texture.shaderId
        shader.use()
        shader.texture = ShaderTextureIds.array(id)
        shader.matrix = matrix
        shader.model = model
        shader.tint = Vec4f(tint.r, tint.g, tint.b, tint.a)
        shader.flags = flags
        if (flags and FLAG_FOG != 0) {
            val fog = context.camera.fog.state
            shader.fogColor = fog.uniformColor
            shader.skyEnd = fog.uniformSkyEnd
        }
        mesh.draw()
    }

    private fun screen(color: EnvColor, angles: Vec2f) {
        occluderShader.use()
        occluderShader.color = Vec4f(color.r, color.g, color.b, 1.0f)
        occluderShader.matrix = matrix
        occluderShader.angles = angles
        screen.draw()
    }

    override fun registerLayers() {
        layers.register(BackgroundLayer, null, ::begin)
        layers.register(BlitLayer, blitShader, ::blit, skip = { !blitSky })
    }

    /** rendering/shaders-core 8, rendering/sky 7: clear both destinations even when the sky is suppressed. */
    private fun begin() {
        if (revision != context.textures.static.revision) buildMeshes()
        val system = context.system
        val world = context.framebuffer.world
        val fog = context.camera.fog.state
        val color = RGBColor(fog.color.rgb()).rgba()
        val visible = !fog.skipSky && session.world.dimension.environment.skybox != SkyBox.NONE
        val improved = context.environment.profiles.rendering.fog.improved
        val target = if (improved) target(system.viewport) else null // The bound world viewport includes the world resolution scale.
        blitSky = target != null && visible
        solidTextPrepared = false
        system.polygonMode = PolygonModes.FILL
        if (target != null) {
            system.framebuffer = target
            system.clearColor = color
            system.clear(IntegratedBufferTypes.COLOR_BUFFER)
            if (visible) drawSky()
            target.bindTexture()
        }
        system.reset(clearColor = color)
        world.clear()
        if (target == null && visible) drawSky()
        system.reset()
        system.polygonMode = world.polygonMode
    }

    /** The uTextures unit of the sky target, which the blit and improved terrain fog read, or -1 */
    val fogUnit: Int get() = target?.textureUnit ?: -1

    /** The sky target of [size]: its colour is a texture array on its own unit of uTextures, null when no unit is free, so the sky is drawn into the world framebuffer as without improved fog */
    private fun target(size: Vec2i): Framebuffer? {
        target?.let { if (it.size == size) return it }
        replaceTarget(size)
        return target
    }

    private fun deleteTarget() = replaceTarget(null)

    /**
     * Deletes the sky target and makes one of [size], usually on the same unit: then its samplers stay as they are, the fog only writes them when it changes.
     * On another unit they follow it; without one they go back to unit 0, as for any unit no texture array holds.
     */
    private fun replaceTarget(size: Vec2i?) {
        val unit = fogUnit
        val previous = target
        target = null
        previous?.delete()
        if (size != null && context.system.textureUnits.available) target = context.system.createFramebuffer(size, 1.0f, texture = TextureModes.ARRAY).also { it.init() }
        if (unit < 0 || unit == fogUnit) return
        val shaders = fogShaders.toList()
        fogShaders.clear()
        for (shader in shaders) {
            if (shader !in context.system.shader) continue
            shader.use()
            if ("SINGLE_TEXTURE" !in shader.native.defines) shader.native.setTexture("uTextures[$unit]", 0)
            fog(shader)
        }
    }

    /** Points the in-use [shader]'s uFogSky and its sampler at the sky target, which improved terrain fog reads */
    fun fog(shader: AbstractShader) {
        val unit = fogUnit
        shader.native.setUInt("uFogSky", unit)
        if (unit < 0) return
        val sampler = if ("SINGLE_TEXTURE" in shader.native.defines) "uFogSkyImage" else "uTextures[$unit]"
        shader.native.setTexture(sampler, unit)
        fogShaders += shader
    }

    /** Blits the sky without depth once per frame, so solid text blends its glyph edges over the sky rather than the fog clear colour. */
    internal fun prepareSolidText() {
        if (!blitSky || solidTextPrepared) return
        context.system.reset(depthMask = false)
        blitShader.use()
        blit()
        solidTextPrepared = true
    }

    /** At reversed depth zero only untouched pixels pass, regardless of solid crumbling alpha (rendering/shaders-core 42). */
    private fun blit() {
        context.system.polygonMode = PolygonModes.FILL
        val target = target!!
        target.bindTexture()
        blitShader.texture = target.textureUnit
        screen.draw()
        context.system.polygonMode = context.framebuffer.world.polygonMode
    }

    private fun drawSky() {
        val fog = context.camera.fog.state
        val partial = environment.partial
        val pack = context.packSky
        context.system.reset(depthTest = false, depthMask = false, faceCulling = true)
        val skybox = session.world.dimension.environment.skybox

        if (skybox == SkyBox.END) {
            translucent()
            if (pack?.end(projection, endSky) != true) draw(endMesh, tint = END_SKY, texture = endSky)
            val intensity = environment.endFlash.intensity(partial)
            if (intensity > 0.00001f) {
                overlay()
                val model = SkyGeometry.endFlashModel(environment.endFlash.xAngle, environment.endFlash.yAngle)
                val color = EnvColor(intensity, intensity, intensity, intensity)
                if (pack?.celestial(projection, model, color, SkyGeometry.END_FLASH_SIZE, endFlash, SkyGeometry.CORNER_UV) != true) draw(flashMesh, model, color, texture = endFlash)
            }
            return
        }

        context.system.disable(RenderingCapabilities.BLENDING)
        val sky = environment[EnvironmentAttributes.SKY_COLOR, partial].copy(a = 1.0f)
        if (pack?.disc(projection, sky) != true) draw(dome, tint = sky, flags = FLAG_FOG)

        val sunAngle = environment[EnvironmentAttributes.SUN_ANGLE, partial]
        val sunrise = environment[EnvironmentAttributes.SUNRISE_SUNSET_COLOR, partial]
        if (sunrise.a > 0.001f) {
            translucent()
            val model = SkyGeometry.sunriseFanModel(sunrise.a, sunAngle)
            if (pack?.sunrise(projection, model, sunrise) != true) draw(fan, model, sunrise, FLAG_DISCARD_CLEAR)
        }

        overlay()
        val bodies = SkyGeometry.celestialColor(session.world.weather.rain)
        val sunModel = SkyGeometry.celestialModel(sunAngle)
        if (pack?.celestial(projection, sunModel, bodies, SkyGeometry.SUN_SIZE, sun, SkyGeometry.CORNER_UV) != true) draw(sunMesh, sunModel, bodies, texture = sun)
        val phase = environment[EnvironmentAttributes.MOON_PHASE, partial]
        val moonModel = SkyGeometry.celestialModel(environment[EnvironmentAttributes.MOON_ANGLE, partial])
        val (moonTexture, moonUV) = moon[phase.ordinal]
        if (pack?.celestial(projection, moonModel, bodies, SkyGeometry.MOON_SIZE, moonTexture, moonUV, phase.ordinal) != true) draw(moonMeshes[phase.ordinal], moonModel, bodies, texture = moonTexture)
        val brightness = environment[EnvironmentAttributes.STAR_BRIGHTNESS, partial]
        if (brightness > 0.0f) {
            val model = SkyGeometry.celestialModel(environment[EnvironmentAttributes.STAR_ANGLE, partial])
            val color = EnvColor(brightness, brightness, brightness, brightness)
            if (pack?.stars(projection, model, color) != true) draw(stars, model, color)
        }

        if (environment[EnvironmentAttributes.HAS_SKY_OCCLUDER, partial]) {
            translucent()
            val eye = session.player.renderInfo.eyePosition.y < session.world.dimension.minY
            val angles = SkyGeometry.occluder(eye, fog.type == FogType.WATER)
            if (pack?.occluder(projection, fog.color, angles) != true) screen(fog.color, angles)
        }
    }

    internal object BackgroundLayer : RenderLayer {
        override val settings = RenderSettings.DEFAULT
        override val priority get() = OpaqueLayer.priority - 1
    }

    /** After solid cracks and high-contrast outlines, before the first translucent feature (shape outlines at 1500). */
    internal object BlitLayer : RenderLayer {
        override val settings = RenderSettings.DEFAULT
        override val priority get() = 1450
    }

    private class SkyShader(native: NativeShader) : Shader(native) {
        var texture by uniform("uImage", 0, NativeShader::setTexture)
        var matrix by uniform("uMatrix", Mat4f())
        var model by uniform("uModel", Mat4f())
        var tint by uniform("uTint", Vec4f(1.0f))
        var fogColor by uniform("uFogColor", Vec4f(0.0f))
        var skyEnd by uniform("uSkyEnd", 512.0f)
        var flags by uniform("uFlags", 0, NativeShader::setUInt)
    }

    class BlitShader(native: NativeShader) : Shader(native) {
        var texture by uniform("uSky", 0, NativeShader::setTexture)
    }

    private class OccluderShader(native: NativeShader) : Shader(native) {
        var matrix by uniform("uMatrix", Mat4f())
        var color by uniform("uColor", Vec4f(0.0f))
        var angles by uniform("uAngles", Vec2f(0.0f, 0.0f))
    }

    private class SkyMeshBuilder(context: RenderContext, vertices: Int) : MeshBuilder(context, SkyMeshStruct, PrimitiveTypes.TRIANGLE, vertices / 3 + 1) {
        private val white = context.textures.whiteTexture.texture

        fun add(position: Vec3f, uv: Vec2f = Vec2f(0.0f, 0.0f), texture: ShaderTexture = white, color: Float = 1.0f, alpha: Float = 1.0f) {
            data.add(position.x, position.y, position.z, uv.x, uv.y, texture.shaderId.buffer(), color, color, color, alpha)
        }
    }

    private data class SkyMeshStruct(val position: Vec3f, val uv: Vec2f, val texture: ShaderTexture, val color: Vec3f, val alpha: Float) {
        companion object : MeshStruct(SkyMeshStruct::class)
    }

    companion object : RendererBuilder<SkyRenderer> {
        private const val NEAR = 0.05f
        private const val FAR = 4096.0f
        private const val FLAG_FOG = 0x01
        private const val FLAG_DISCARD_CLEAR = 0x02
        private val IDENTITY = Mat4f()
        private val END_SKY = EnvColor.rgb(0x282828)
        private val MOON_PHASES = listOf("full_moon", "waning_gibbous", "third_quarter", "waning_crescent", "new_moon", "waxing_crescent", "first_quarter", "waxing_gibbous")
        private val LEGACY_MOON = listOf(0 to 0, 3 to 1, 2 to 1, 1 to 1, 0 to 1, 3 to 0, 2 to 0, 1 to 0)

        init {
            check(MOON_PHASES.size == MoonPhases.entries.size)
        }

        override fun build(context: RenderContext): SkyRenderer {
            return SkyRenderer(context.requireSession(), context)
        }
    }
}
