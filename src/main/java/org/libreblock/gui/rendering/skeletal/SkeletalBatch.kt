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

package org.libreblock.gui.rendering.skeletal

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.light.CardinalLights
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance.Companion.model
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance.Companion.swirl
import org.libreblock.gui.rendering.skeletal.mesh.TextureTrackingMesh
import org.libreblock.gui.rendering.skeletal.shader.AbstractLightmapSkeletalShader
import org.libreblock.gui.rendering.skeletal.shader.InstancedSkeletalShader
import org.libreblock.gui.rendering.skeletal.shader.WaterMaskShader
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.lwjgl.system.MemoryUtil.memAllocFloat

/** Draws models that share their mesh and render state as instances, instead of one upload and draw each. */
class SkeletalBatch(private val context: RenderContext) {
    private val buffer = context.system.createFloatUniformBuffer(memAllocFloat(MATRICES * Mat4f.LENGTH)).apply { init() }
    val shader = context.system.shader.create(libreblock("skeletal/lightmap")) { InstancedSkeletalShader(it, buffer) }
    private val single = if (context.system.softwareRasterizer) context.system.shader.create(libreblock("skeletal/lightmap")) { InstancedSkeletalShader(it, buffer, single = true) } else null
    private val waterMaskShader = context.system.shader.create(libreblock("skeletal/normal")) { WaterMaskShader(it, buffer) }

    fun load() {
        shader.load()
        single?.load()
        waterMaskShader.load()
    }

    /** What all instances of a draw have in common, as in [SkeletalInstance.draw]. */
    data class Material(
        val mesh: Mesh,
        val transforms: Int,
        val blending: Boolean,
        val glint: Int,
        val texture: ShaderTexture?,
        val scale: Vec2f?,
        val offset: Vec2f?,
        val decal: Boolean,
        val eyes: Boolean,
        val emissive: Boolean,
        val culled: Boolean,
        val pattern: Boolean = false,
        val solid: Boolean = false,
    ) {
        constructor(instance: SkeletalInstance, blending: Boolean, glint: Int, texture: SkeletalInstance.TextureOverride?, decal: Boolean, eyes: Boolean, emissive: Boolean, culled: Boolean, pattern: Boolean = false, solid: Boolean = false) :
            this(instance.model.mesh, maxOf(instance.model.transformCount, 1), blending, glint, texture?.texture, texture?.scale, texture?.offset, decal, eyes, emissive, culled, pattern, solid)

        /** The matrices of a posed [instance], written into [previous] if that fits: the values in the columns of the first (tint, overlay, light), its transforms behind it. */
        fun pack(instance: SkeletalInstance, light: LightLevel, tint: RGBColor, alpha: Float, overlay: Int, previous: FloatArray?): FloatArray {
            val size = (transforms + 1) * Mat4f.LENGTH
            val data = previous?.takeIf { it.size == size } ?: FloatArray(size)
            val tint = tint.rgba()
            data[0] = tint.redf; data[1] = tint.greenf; data[2] = tint.bluef; data[3] = tint.alphaf * alpha
            val color = OverlayTexture.color(if (eyes) OverlayTexture.NO_OVERLAY else overlay)
            data[4] = color.redf; data[5] = color.greenf; data[6] = color.bluef; data[7] = color.alphaf
            data[8] = (SkeletalInstance.effectiveLight(light, eyes, emissive) and 0xFF).toFloat()
            instance.transform.pack(data, 1)
            return data
        }
    }

    /** One posed model with the values that differ between the instances. */
    class Instance(val instance: SkeletalInstance, val light: LightLevel, val tint: RGBColor, val alpha: Float, val overlay: Int, val data: FloatArray)

    fun draw(material: Material, instances: List<Instance>) {
        state(material)
        if (context.packModels?.draw(material, instances) == true) return
        val size = prepare(material)
        draw(material.mesh, size, instances) { instance, start -> buffer.data.put(start * Mat4f.LENGTH, instance.data, 0, size * Mat4f.LENGTH) }
    }

    /** Draws already packed instances, reused across frames. */
    fun drawPacked(material: Material, packed: List<FloatArray>) {
        state(material)
        if (context.packModels?.drawPacked(material, packed) == true) return
        val size = prepare(material)
        draw(material.mesh, size, packed) { data, start -> buffer.data.put(start * Mat4f.LENGTH, data, 0, size * Mat4f.LENGTH) }
    }

    private fun state(material: Material) =
        context.system.model(material.blending, material.glint, material.decal, material.eyes, material.emissive, material.culled, pattern = material.pattern, solid = material.solid)

    private fun prepare(material: Material): Int {
        val texture = material.texture?.shaderId
        val unit = if (single == null || material.glint != 0) -1 else texture?.let(ShaderTextureIds::array) ?: (material.mesh as? TextureTrackingMesh)?.textureUnit() ?: -1
        val shader = if (unit < 0) shader else single!!
        shader.use()
        if (unit >= 0) shader.native.setTexture("uImage", unit)
        shader.glint = material.glint
        shader.texture = texture ?: AbstractLightmapSkeletalShader.NO_TEXTURE
        if (material.texture != null) {
            shader.textureScale = material.scale!!
            shader.textureOffset = material.offset!!
        }
        shader.perFaceLight = !(material.pattern || material.solid) && !material.culled
        shader.cutout = if (material.pattern || material.solid) 0.0f else AbstractLightmapSkeletalShader.CUTOUT
        shader.swirl(null, material.eyes)
        context.session?.world?.dimension?.let { shader.lights = CardinalLights.of(it) }

        val size = material.transforms + 1
        shader.instanceSize = size
        return size
    }

    private inline fun <T> draw(mesh: Mesh, size: Int, instances: List<T>, write: (T, Int) -> Unit) {
        val capacity = MATRICES / size
        var start = 0
        while (start < instances.size) {
            val count = minOf(capacity, instances.size - start)
            for (index in 0 until count) write(instances[start + index], index * size)
            buffer.stream(count * size * Mat4f.LENGTH)
            mesh.drawInstanced(count)
            start += count
        }
    }

    /** The depth of [models], added up in the water mask in any order. */
    fun drawWaterMask(models: List<SkeletalInstance>) {
        context.system.reset(faceCulling = true, blending = true, depthTest = false, depthMask = false, sourceRGB = BlendingFunctions.ONE, destinationRGB = BlendingFunctions.ONE, sourceAlpha = BlendingFunctions.ONE, destinationAlpha = BlendingFunctions.ONE)
        val shader = waterMaskShader
        shader.use()
        for ((model, instances) in models.groupBy { it.model }) {
            val size = maxOf(model.transformCount, 1) + 1
            shader.instanceSize = size
            draw(model.mesh, size, instances) { instance, start -> instance.transform.pack(buffer.data, start + 1) }
        }
    }

    fun unload() {
        buffer.unload()
    }

    companion object {
        /** 16 KiB, the size of a uniform block that every driver supports. */
        const val MATRICES = 256
    }
}
