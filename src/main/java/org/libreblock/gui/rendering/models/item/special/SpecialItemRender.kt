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

package org.libreblock.gui.rendering.models.item.special

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.text.formatting.color.RGBArray
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModels
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelEmitter
import org.libreblock.gui.rendering.chunk.entities.model.SpecialModel
import org.libreblock.gui.rendering.chunk.entities.renderer.skull.ProfileSkins
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.glint.GlintVertexConsumer.Companion.glint
import org.libreblock.gui.rendering.glint.ItemGlint
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.models.block.state.render.BlockGUIConsumer
import org.libreblock.gui.rendering.models.item.ItemRender
import org.libreblock.gui.rendering.models.item.ItemStackDrawer
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import org.libreblock.gui.rendering.models.raw.display.ModelDisplay
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.tags.TagManager

/** An item drawn by special models (item forms); placement comes from the base model's display and the definition's transformation. */
class SpecialItemRender(
    private val node: ItemDefinitionNode,
    private val display: Map<DisplayPositions, ModelDisplay>?,
    private val context: RenderContext,
    private val registries: Registries,
) : ItemRender {
    private val textures = context.textures.static

    override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) {
        for (special in node.resolve(stack)) {
            val model = SpecialItemModels.create(special.type, special.data, stack, registries)?.let { if (it is SpecialModel.PlayerHead) it.copy(skin = skin(stack)) else it } ?: continue
            val matrix = MMat4f().apply { translateAssign(offset); this *= special.transformation }
            if (model is SpecialModel.EndCube && consumer.addEndCube(matrix.unsafe, model.effect)) continue
            val glint = ItemGlint.specialMode(listOf(special.type), stack)
            if (ItemStackDrawer.shieldGlintPass(special.type, glint)) {
                model.emit(textures, matrix.unsafe, consumer)
                CodeModelEmitter.emit(textures, BlockEntityModels.SHIELD, matrix.unsafe, consumer.glint(glint), texture = SpecialModel.sprite("entity/shield/shield_base"), shade = false)
            } else {
                model.emit(textures, matrix.unsafe, consumer)
            }
        }
    }

    override fun render(gui: GUIRenderer, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, size: Vec2f, stack: ItemStack, tints: RGBArray?) {
        val display = getDisplay(DisplayPositions.GUI) ?: ModelDisplay.DEFAULT
        val sorted = DepthSortedConsumer(BlockGUIConsumer.VIEW_MATRIX * display.matrix)
        render(Vec3f.EMPTY, sorted, stack, tints)
        sorted.flush(BlockGUIConsumer(gui, offset, consumer, options, display, size))
    }

    override fun getDisplay(position: DisplayPositions) = display?.get(position)

    /** Only shields and tridents draw glint, at the entity scale; patterned shields add it like their separate glint pass. */
    override fun glint(stack: ItemStack, tags: TagManager?): Int = ItemGlint.specialMode(node.resolve(stack).map { it.type }, stack)

    private fun skin(stack: ItemStack) = stack.components[PROFILE]?.let { ProfileSkins.resolve(context, it) }?.takeIf { it.state == DynamicTextureState.LOADED }

    /** Draws quads back to front, as the GUI has no depth buffer. */
    private class DepthSortedConsumer(private val view: Mat4f) : BlockVertexConsumer {
        private val quads = ArrayList<Quad>()

        override fun ensureSize(primitives: Int) = Unit

        override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) {
            var depth = 0.0f
            for (vertex in 0 until 4) {
                depth += CodeModelEmitter.transform(view, positions[vertex * 3], positions[vertex * 3 + 1], positions[vertex * 3 + 2]).z
            }
            quads += Quad(positions.copyOf(), PackedUVArray(uv.raw.copyOf()), texture, light, tint, ao, depth)
        }

        fun flush(consumer: BlockVertexConsumer) {
            quads.sortBy { it.depth }
            for (quad in quads) {
                consumer.addQuad(Vec3f.EMPTY, quad.positions, quad.uv, quad.texture, quad.light, quad.tint, quad.ao)
            }
        }

        private class Quad(val positions: FloatArray, val uv: PackedUVArray, val texture: ShaderTexture, val light: Int, val tint: RGBColor, val ao: IntArray, val depth: Float)
    }

    private companion object {
        val PROFILE = ResourceLocation.of("minecraft:profile")
    }
}
