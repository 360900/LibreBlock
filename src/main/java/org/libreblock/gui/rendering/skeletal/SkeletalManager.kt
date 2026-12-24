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

package org.libreblock.gui.rendering.skeletal

import de.bixilon.kmath.mat.mat4.f.Mat4f
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.skeletal.shader.LightmapSkeletalShader
import org.libreblock.gui.rendering.skeletal.shader.OutlineSkeletalShader
import org.libreblock.gui.rendering.skeletal.shader.SkeletalShader
import org.libreblock.gui.rendering.skeletal.shader.WaterMaskShader
import org.lwjgl.system.MemoryUtil.memAllocFloat

class SkeletalManager(
    val context: RenderContext,
) {
    val buffer = context.system.createFloatUniformBuffer(memAllocFloat(MAX_TRANSFORMS * Mat4f.LENGTH)).apply { init() } // a join can be undone after any step
    val shader = context.system.shader.create(libreblock("skeletal/normal")) { SkeletalShader(it, buffer) }
    val lightmapShader = context.system.shader.create(libreblock("skeletal/lightmap")) { LightmapSkeletalShader(it, buffer) }
    val outlineShader = context.system.shader.create(libreblock("skeletal/outline")) { OutlineSkeletalShader(it, buffer) }
    val waterMaskShader = context.system.shader.create(libreblock("skeletal/normal")) { WaterMaskShader(it, buffer) }

    /** [lightmapShader] for the energy swirl, an additive surface of the improved transparency pass */
    val swirlShader = context.system.shader.create(libreblock("skeletal/lightmap")) { LightmapSkeletalShader(it, buffer) }.also { it.native.defines["OIT_ADDITIVE"] = "" }

    fun postInit() {
        shader.load()
        lightmapShader.load()
        outlineShader.load()
        waterMaskShader.load()
        swirlShader.load()
    }

    fun upload(instance: SkeletalInstance) {
        val count = instance.model.transformCount
        if (count == 0) return
        instance.transform.pack(buffer.data)
        buffer.upload(0, count * Mat4f.LENGTH - 1) // inclusive last float
    }

    fun unload() {
        buffer.unload()
    }

    companion object {
        const val MAX_TRANSFORMS = 64
    }
}
