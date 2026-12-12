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

package org.libreblock.gui.rendering.entities.portrait

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.time.TimeUtil.now
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelEmitter
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.entities.feature.item.ItemFeature
import org.libreblock.gui.rendering.entities.model.code.EntityFlames
import org.libreblock.gui.rendering.entities.model.code.EntityLight
import org.libreblock.gui.rendering.entities.model.code.EntityModels
import org.libreblock.gui.rendering.entities.model.code.ModelDrawFeature
import org.libreblock.gui.rendering.entities.model.human.PlayerModel
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.entities.renderer.item.ItemCluster
import org.libreblock.gui.rendering.entities.renderer.living.player.AvatarRenderer
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerModelMeshBuilder
import org.libreblock.gui.rendering.entities.visibility.EntityVisibilityLevels
import org.libreblock.gui.rendering.glint.GlintTexture
import org.libreblock.gui.rendering.glint.ItemGlint
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.models.item.DisplayContext
import org.libreblock.gui.rendering.models.item.EntityItemOwner
import org.libreblock.gui.rendering.models.item.ItemStackDrawer
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import kotlin.math.PI

/**
 * A GUI entity portrait (inventory/containers, follow rule): a private renderer of [entity] extracts the live state each frame in the entity's
 * own space at full light (rendering/entity-light-shadows A13.2), without shadow, outline or name, and hands over its models, items and flame as quads.
 */
class EntityPortrait(private val entities: EntitiesRenderer, val entity: Entity) {
    private val renderer = entities.renderers.create(entity)

    /** The body yaw, head yaw (relative to the body) and head pitch in degrees. */
    data class Pose(val bodyYaw: Float, val headYaw: Float, val headPitch: Float)

    /**
     * A quad in the entity's own space (blocks, y up, origin at the feet); [normal] is set for single-sided lighting. A [pass] quad is the separate glint pass
     * of [glint] over the quad drawn before it at the same place, masked by its [texture].
     */
    class Quad(val positions: FloatArray, val uv: PackedUVArray, val texture: ShaderTexture, val color: Int, val glint: Int = 0, val normal: Vec3f? = null, val overlay: Int = OverlayTexture.NO_OVERLAY, val pass: Boolean = false)

    fun quads(pose: Pose): List<Quad> {
        val renderer = renderer ?: return emptyList()
        renderer.portrait = pose
        renderer.updateVisibility(EntityVisibilityLevels.VISIBLE)
        renderer.update(now())
        val quads = ArrayList<Quad>()
        for (feature in renderer.features) when (feature) {
            is ModelDrawFeature -> for (draw in feature.draws) if (draw.mode == ModelDrawFeature.Mode.DRAW) model(draw, quads)
            is PlayerModel -> player(feature, quads)
            is ItemFeature -> item(renderer, feature, quads)
        }
        if (EntityLight.flame(entity)) flame(renderer, quads)
        return quads
    }

    /**
     * A model draw with its inline glint, a trim with its own texture, and the separate glint pass of trimmed armor (rendering/item-glint-dye rule 7) as pass
     * quads masked by the first layer's texture, standing in for the equal depth test of the layers and trim drawn before it.
     */
    private fun model(draw: ModelDrawFeature.Draw, quads: MutableList<Quad>) {
        val pass = draw.glint and ItemGlint.OVERLAY != 0
        val textures = entities.context.textures.static
        val color = color(draw.tint, draw.alpha)
        for (quad in CodeModelEmitter.quads(EntityModels.definition(draw.name) ?: draw.definition, draw.matrix, draw.poses)) {
            val texture = draw.texture?.texture ?: textures[quad.texture]?.takeIf { it.state == TextureStates.LOADED } ?: continue
            quads += Quad(quad.positions, uv(texture, quad.uvs), texture, color, draw.glint, overlay = draw.overlay, pass = pass)
        }
    }

    /** The avatar body: the render parts of the frame's mask, the cape and player-textured elytra from the cape layer; lit by the white UI lightmap. */
    private fun player(model: PlayerModel, quads: MutableList<Quad>) {
        val frame = model.frame?.takeUnless { it.outline } ?: return
        val skin = (model.renderer as? AvatarRenderer<*>)?.skin ?: return
        for (quad in CodeModelEmitter.quads(model.definition, frame.matrix, frame.poses)) {
            val part = PlayerModelMeshBuilder.part(quad.part)
            if (!PlayerModelMeshBuilder.shown(part, frame.mask)) continue
            val texture = (if (PlayerModelMeshBuilder.cape(part)) frame.wings ?: skin.cape else skin.texture)?.takeIf { it.state == DynamicTextureState.LOADED } ?: continue
            quads += Quad(quad.positions, uv(texture, quad.uvs), texture, WHITE, overlay = frame.overlay)
        }
    }

    private fun item(renderer: EntityRenderer<*>, feature: ItemFeature, quads: MutableList<Quad>) {
        val stack = feature.stack ?: return
        val models = entities.context.models.item.models
        if (!models.loaded) return
        val state = models.resolve(stack, feature.display?.let { DisplayContext.fromPosition(it) } ?: DisplayContext.NONE, EntityItemOwner(entity), entity.id ?: 0)
        val matrix = MMat4f((feature.transform ?: renderer.matrix).unsafe)
        if (feature.lift) matrix.translateYAssign(ItemCluster.modelLift(state.bounds().minY))
        ItemStackDrawer.world(entities.context, state, stack, Vec3f.EMPTY, ItemCollector(matrix.unsafe, quads), shade = false)
    }

    /** rendering/entity-flames 4.1 and 13: θ = 180 degrees in the portrait's entity space, a living entity's box divided by its scale. */
    private fun flame(renderer: EntityRenderer<*>, quads: MutableList<Quad>) {
        val box = EntityFlames.box(entity)
        val scale = (entity as? LivingEntity)?.let { it.attributes[MinecraftAttributes.SCALE].toFloat() } ?: 1.0f
        val width = box.x / scale
        val height = EntityFlames.height(width, box.y / scale)
        val matrix = EntityFlames.matrix(MMat4f().apply { translateAssign(renderer.renderOffset) }.unsafe, PI.toFloat(), EntityFlames.scale(width), EntityFlames.depth(height))
        val normal = EntityFlames.normal(matrix)
        val sprites = EntityFlames.SPRITES.map { entities.context.textures.static[it.texture()]?.takeIf { sprite -> sprite.state == TextureStates.LOADED } ?: return }
        for (quad in EntityFlames.quads(EntityFlames.count(height))) {
            val sprite = sprites[quad.sprite]
            val vertices = EntityFlames.vertices(quad)
            val positions = FloatArray(12)
            val uv = PackedUVArray()
            for ((index, vertex) in vertices.withIndex()) {
                val point = EntityFlames.transform(matrix, vertex)
                positions[index * 3] = point.x; positions[index * 3 + 1] = point.y; positions[index * 3 + 2] = point.z
                uv[index] = sprite.transformUV(if (vertex.highU) 1.0f else 0.0f, if (vertex.highV) 1.0f else 0.0f)
            }
            quads += Quad(positions, uv, sprite, WHITE, normal = normal)
        }
    }

    /** Drops the private renderer. */
    fun unload() {
        val renderer = renderer ?: return
        entities.queue += { renderer.unload() }
    }

    private class ItemCollector(val matrix: Mat4f, val quads: MutableList<Quad>) : BlockVertexConsumer {
        override fun ensureSize(primitives: Int) = Unit

        override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) {
            val transformed = FloatArray(12)
            for (vertex in 0 until 4) {
                val point = CodeModelEmitter.transform(matrix, offset.x + positions[vertex * 3], offset.y + positions[vertex * 3 + 1], offset.z + positions[vertex * 3 + 2])
                transformed[vertex * 3] = point.x; transformed[vertex * 3 + 1] = point.y; transformed[vertex * 3 + 2] = point.z
            }
            val glint = texture as? GlintTexture
            quads += Quad(transformed, PackedUVArray(uv.raw.copyOf()), glint?.texture ?: texture, tint.rgb or ALPHA, glint?.mode ?: 0)
        }
    }

    private companion object {
        const val ALPHA = 0xFF shl 24
        const val WHITE = -1

        fun color(tint: RGBColor, alpha: Float) = ((alpha.coerceIn(0.0f, 1.0f) * 255.0f).toInt() shl 24) or (tint.rgb and 0xFFFFFF)

        fun uv(texture: ShaderTexture, uvs: FloatArray) = PackedUVArray().apply { for (vertex in 0 until 4) this[vertex] = texture.transformUV(uvs[vertex * 2], uvs[vertex * 2 + 1]) }
    }
}
