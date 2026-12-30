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

package org.libreblock.gui.rendering.shader.pack

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.environment.EnvColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.CameraUtil
import org.libreblock.gui.rendering.camera.arm.HandFog
import org.libreblock.gui.rendering.light.CardinalLights
import org.lwjgl.BufferUtils
import java.nio.ByteBuffer

/** What all shaders of resource packs read in a frame: its camera, fog, time and light. Everything is made at its first use. */
class PackFrame(private val context: RenderContext, private val backend: PackShaderBackend) {
    private var globals: ByteBuffer? = null
    private var fog: ByteBuffer? = null
    private var projection: ByteBuffer? = null
    private var view: ByteBuffer? = null
    private var rotation: Mat4f? = null
    private var lighted = false
    private val lights = HashMap<CardinalLights, ByteBuffer>()
    private val lightmap = BufferUtils.createByteBuffer(LightLevel.LEVELS * LightLevel.LEVELS * 4)
    private var lit: ByteArray? = null

    /** The pixels of the lightmap as the shader of a resource pack wrote them, null while the client's own is used */
    var light: ByteBuffer? = null

    /** The number of the frame */
    var index = 0
        private set

    fun reset() {
        globals = null
        fog = null
        projection = null
        view = null
        rotation = null
        lighted = false
    }

    fun globals() {
        val session = context.session != null && context.cameraOrNull != null
        backend.set(PackBlock.GLOBALS, globals ?: context.framebuffer.post.globals(session).also { globals = it })
    }

    private fun rotation() = rotation ?: HandFog.rotation(context.camera.matrix.viewMatrix).also { rotation = it }

    /**
     * The camera of the world, or with [hand], the view and projection of the first-person pass. Positions are blocks from the camera on world axes in both.
     * [textures] is the texture matrix. Returns where the camera is.
     */
    fun world(hand: Mat4f? = null, textures: Mat4f? = null): Vec3f {
        globals()
        backend.batch = if (hand != null) PackBatch.HAND else PackBatch.WORLD
        val rotation = rotation()
        backend.set(
            PackBlock.PROJECTION,
            if (hand != null) PackShaderBlocks.projection(hand * rotation.transpose()) else projection ?: PackShaderBlocks.projection(context.camera.matrix.projectionMatrix).also { projection = it },
        )
        backend.set(PackBlock.TRANSFORMS, if (textures != null) PackShaderBlocks.transforms(rotation, textures) else view ?: PackShaderBlocks.transforms(rotation).also { view = it })
        return if (hand != null) Vec3f.EMPTY else context.camera.matrix.position
    }

    /** The camera of the sky with its own [projection]; [model] turns the vertices before it, [color] is the colour of all of them */
    fun sky(projection: Mat4f, model: Mat4f, color: EnvColor) {
        globals()
        backend.set(PackBlock.PROJECTION, PackShaderBlocks.projection(projection))
        backend.set(PackBlock.TRANSFORMS, PackShaderBlocks.transforms(rotation() * model, color = color))
    }

    /** The camera of the world for the world border at [offset] from it, moved over by [textures] and in [color] */
    fun border(textures: Mat4f, color: EnvColor, offset: (camera: Vec3f) -> Vec3f) {
        backend.set(PackBlock.TRANSFORMS, PackShaderBlocks.transforms(rotation(), textures, color, offset(world())))
    }

    /** The camera of the world for what is drawn [bias] steps before other things */
    fun layered(bias: Float): Vec3f = world().also {
        backend.set(PackBlock.TRANSFORMS, PackShaderBlocks.transforms(CameraUtil.layering(bias) * rotation()))
    }

    /** The [projection] of effects before the eyes */
    fun screen(projection: Mat4f) {
        globals()
        backend.batch = PackBatch.SCREEN
        backend.set(PackBlock.PROJECTION, PackShaderBlocks.projection(projection))
        backend.set(PackBlock.TRANSFORMS, PackShaderBlocks.transforms(Mat4f()))
    }

    /** The camera for terrain, whose sections are at whole blocks; [size] is that of the block atlas */
    fun terrain(size: Vec2i) {
        world()
        backend.set(PackBlock.TERRAIN, PackShaderBlocks.terrain(rotation(), size))
    }

    /** The backend released its textures: the lightmap is uploaded again before the next draw */
    fun released() {
        lit = null
        lighted = false
    }

    /** A new frame */
    fun next() {
        backend.frame()
        reset()
        index++
    }

    fun fog() = backend.set(PackBlock.FOG, fog ?: PackShaderBlocks.fog(context.camera.fog.state).also { fog = it })

    fun lights(lights: CardinalLights) = backend.set(PackBlock.LIGHTING, this.lights.getOrPut(lights) { PackShaderBlocks.lighting(lights) })

    fun lightmap() {
        if (lighted) return
        lighted = true
        light?.let {
            lit = null
            return backend.lightmap(it.duplicate())
        }
        val source = context.light.map.buffer.buffer.data
        val pixels = ByteArray(LightLevel.LEVELS * LightLevel.LEVELS * 4) { if (it % 4 == 3) -1 else channel(source.get(it)) }
        if (lit?.contentEquals(pixels) == true) return
        lit = pixels
        backend.lightmap(lightmap.clear().put(pixels).flip())
    }

    companion object {
        /** [light] as a byte; it is not a number before the first light is there */
        fun channel(light: Float) = (light.coerceIn(0.0f, 1.0f) * 255.0f + 0.5f).toInt().toByte()

        /** The `UV2` of [light] */
        fun light(light: LightLevel) = (light.block shl 4) or (light.sky shl 20)
    }
}
