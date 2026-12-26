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

package org.libreblock.gui.rendering.chunk.entities.model

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BatchedBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.BlockEntitySkeletalBatch
import org.libreblock.gui.rendering.chunk.entities.PackedInstance
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance

/** Draws a code-built model through the skeletal pipeline. */
abstract class CodeModelRenderer<E : BlockEntity>(
    override val entity: E,
    protected val context: RenderContext,
    val position: BlockPosition,
    protected val definition: BlockEntityModel,
    model: BakedSkeletalModel,
    private val culled: Boolean = false,
    private val solid: Boolean = false,
) : BatchedBlockEntityRenderer {
    protected val instance: SkeletalInstance = model.createInstance(context)
    private val material = BlockEntitySkeletalBatch.material(instance, culled = culled, solid = solid)
    private val packed = PackedInstance()
    protected var light = LightLevel.MAX
    protected val partial get() = BlockEntityRenderSystem.of(context).partial

    override fun update(light: LightLevel) {
        this.light = light
    }

    override fun load() {
        if (instance.state == org.libreblock.gui.rendering.skeletal.baked.SkeletalModelStates.PREPARING) instance.load()
    }

    override fun unload() {
        if (instance.state == org.libreblock.gui.rendering.skeletal.baked.SkeletalModelStates.LOADED) instance.unload()
    }

    override fun drop() {
        if (instance.state == org.libreblock.gui.rendering.skeletal.baked.SkeletalModelStates.PREPARING) instance.drop()
    }

    override fun draw() {
        instance.matrix.clearAssign()
        buildMatrix(instance.matrix)
        instance.updateModel(definition, partPoses())
        val tint = tint()
        if (!context.skeletal.blockEntityBatch.submit(material, instance, packed, light, tint)) {
            instance.draw(light, tint, culled = culled, solid = solid)
        }
    }

    override fun crumbling(): List<BlockEntityRenderer.Crumbling> {
        val matrix = MMat4f().apply { buildMatrix(this) }
        return listOf(BlockEntityRenderer.Crumbling(definition, BlockEntityRenderer.Crumbling.blockSpace(matrix, cameraPosition()), partPoses(), texture()))
    }

    /** The texture file replacing the model's own textures, if the baked model samples another one. */
    protected open fun texture(): ResourceLocation? = null

    protected open fun buildMatrix(matrix: MMat4f) {
        matrix.translateAssign(cameraPosition())
    }

    protected open fun tint(): RGBColor = ChatColors.WHITE.rgb()

    /** Per-part overrides keyed by part path, relative to the block origin. */
    protected open fun partPoses(): Map<String, PartPose> = emptyMap()

    protected fun cameraPosition(): Vec3f {
        val camera = context.camera.offset.offset
        return Vec3f(position.x - camera.x, position.y - camera.y, position.z - camera.z)
    }

    /** Part overrides; [translation] is in model pixels. */
    data class PartPose(
        val rotation: Vec3f? = null,
        val scale: Vec3f? = null,
        val translation: Vec3f? = null,
    )
}
