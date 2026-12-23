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
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.time.TimeUtil.now
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelEmitter
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.entities.feature.item.ItemFeature
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextFeature
import org.libreblock.gui.rendering.entities.feature.text.NameTagLogic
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
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.models.item.DisplayContext
import org.libreblock.gui.rendering.models.item.EntityItemOwner
import org.libreblock.gui.rendering.models.item.ItemStackDrawer
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.system.base.texture.TextureSampler
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.shader.TextureSurface
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.base.texture.texture.VisibleTexels
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.util.DepthTree
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import kotlin.math.PI

/**
 * A GUI entity portrait (inventory/containers, follow rule): a private renderer of [entity] extracts the live state each frame in the entity's
 * own space at full light (rendering/entity-light-shadows A13.2), without shadow or outline, and hands over its models, items and flame as quads.
 */
class EntityPortrait(private val entities: EntitiesRenderer, val entity: Entity) {
    private val renderer = entities.renderers.create(entity)

    /** The remembered face order of [GuiPortrait.draw]. */
    val tree = DepthTree()

    /** The body yaw, head yaw (relative to the body) and head pitch in degrees. */
    data class Pose(val bodyYaw: Float, val headYaw: Float, val headPitch: Float)

    /**
     * A quad in the entity's own space (blocks, y up, origin at the feet); [normal] is set for single-sided lighting. A [pass] quad is the separate glint pass
     * of [glint] over the quad drawn before it at the same place, masked by its [texture]. A quad of a closed [box] is its face number [face].
     */
    class Quad(val positions: FloatArray, val uv: PackedUVArray, val texture: ShaderTexture, val color: Int, val glint: Int = 0, val normal: Vec3f? = null, val overlay: Int = OverlayTexture.NO_OVERLAY, val pass: Boolean = false, val text: Text? = null, val glintUV: FloatArray? = null, val box: PortraitBox? = null, val face: Int = 0)

    /** A name tag quad, unshaded; a [seeThrough] quad is drawn after every other quad, in order (other/gaps-14 statement 20.4). */
    enum class Text(val seeThrough: Boolean) { DEPTH_TESTED(false), SEE_THROUGH(true) }

    /** The quads of [pose]; with the follow rule's mouse [tilt] (degrees about X) the world entity's name tag and score line come with them (other/gaps-14 statement 20). */
    fun quads(pose: Pose, tilt: Float? = null): List<Quad> {
        val renderer = renderer ?: return emptyList()
        if (entities.context.cameraOrNull == null) return emptyList()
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
        if (tilt != null) tags(renderer, tilt, quads)
        return quads
    }

    /** Statement 20: the texts of the portrait's own state under the normal name rules; score line first (statement 10). */
    private fun tags(renderer: EntityRenderer<*>, tilt: Float, quads: MutableList<Quad>) {
        val name = renderer.name.takeIf { it.isVisible() && it.text != null } ?: return
        val discrete = name.discrete
        val seeThrough = ArrayList<Quad>()
        name.below?.takeIf { it.isVisible() && it.text != null }?.let { tag(renderer, it, tilt, discrete, quads, seeThrough) }
        tag(renderer, name, tilt, discrete, quads, seeThrough)
        quads += seeThrough
    }

    /**
     * Statements 20.1 to 20.3: full bright and unfogged; pass 1 (or the discrete pass) depth tested with the model, pass 2 after it. The text is turned by the inverse
     * of [tilt] and a half turn about Y, so it faces the screen upright while its position follows the tilted model.
     */
    private fun tag(renderer: EntityRenderer<*>, feature: BillboardTextFeature, tilt: Float, discrete: Boolean, quads: MutableList<Quad>, seeThrough: MutableList<Quad>) {
        val text = feature.text ?: return
        val chat = entities.session.profiles.gui.chat
        val opacity = NameTagLogic.opacity(chat.backgroundForChatOnly, chat.textBackgroundOpacity)
        val render = renderer.renderOffset
        val y = render.y + NameTagLogic.height(renderer.nameAttachment, feature.offset)
        val penY = NameTagLogic.penY(renderer.nameTagEars || entity.renderer?.nameTagEars == true)
        fun pass(alpha: Int, background: Int, kind: Text, target: MutableList<Quad>) {
            val collector = TextCollector(entities.context.textures.whiteTexture.texture)
            val width = BillboardTextFeature.render(entities.context.font, text, alpha, background, collector)
            val matrix = MMat4f().apply {
                translateAssign(Vec3f(render.x, y, render.z))
                with(GuiPortrait) { rotateX(-tilt); rotateY(180.0f) }
                scaleAssign(Vec3f(NameTagLogic.SCALE, -NameTagLogic.SCALE, NameTagLogic.SCALE))
                translateAssign(Vec3f(NameTagLogic.penX(width), penY, 0.0f))
            }.unsafe
            collector.emit(matrix, kind, target)
        }
        if (discrete) return pass(NameTagLogic.textAlpha(opacity), NameTagLogic.background(opacity), Text.DEPTH_TESTED, quads)
        pass(0xFF, 0, Text.DEPTH_TESTED, quads)
        pass(NameTagLogic.textAlpha(opacity), NameTagLogic.background(opacity), Text.SEE_THROUGH, seeThrough)
    }

    /** Collects text quads in text units, the background with the [white] texture. */
    private class TextCollector(val white: ShaderTexture) : CharVertexConsumer {
        private class Raw(val points: FloatArray, val uv: PackedUVArray, val texture: ShaderTexture, val color: Int)

        private val raw = ArrayList<Raw>()

        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) {
            raw += Raw(floatArrayOf(start.x, start.y, start.x, end.y, end.x, end.y, end.x, start.y), PackedUVArray(), white, tint.argb)
        }

        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) {
            val uv = PackedUVArray()
            uv[0] = PackedUV(uvStart.x, uvStart.y); uv[1] = PackedUV(uvStart.x, uvEnd.y); uv[2] = PackedUV(uvEnd.x, uvEnd.y); uv[3] = PackedUV(uvEnd.x, uvStart.y)
            raw += Raw(floatArrayOf(start.x + topShift, start.y, start.x + bottomShift, end.y, end.x + bottomShift, end.y, end.x + topShift, start.y), uv, texture, tint.argb)
        }

        fun emit(matrix: Mat4f, kind: Text, target: MutableList<Quad>) {
            for (quad in raw) {
                val positions = FloatArray(12)
                for (vertex in 0 until 4) {
                    val point = CodeModelEmitter.transform(matrix, quad.points[vertex * 2], quad.points[vertex * 2 + 1], 0.0f)
                    positions[vertex * 3] = point.x; positions[vertex * 3 + 1] = point.y; positions[vertex * 3 + 2] = point.z
                }
                target += Quad(positions, quad.uv, quad.texture, quad.color, text = kind)
            }
        }
    }

    /**
     * A model draw with its inline glint, a trim with its own texture, and the separate glint pass of trimmed armor (rendering/item-glint-dye rule 7) as pass
     * quads masked by the first layer's texture, standing in for the equal depth test of the layers and trim drawn before it.
     */
    private fun model(draw: ModelDrawFeature.Draw, quads: MutableList<Quad>) {
        val pass = draw.glint and ItemGlint.OVERLAY != 0
        val textures = entities.context.textures.static
        val color = color(draw.tint, draw.alpha)
        val boxes = Boxes(quads)
        for (quad in CodeModelEmitter.quads(EntityModels.definition(draw.name) ?: draw.definition, draw.matrix, draw.poses)) {
            val layer = textures[quad.texture]?.takeIf { it.state == TextureStates.LOADED }
            val texture = draw.texture?.texture ?: layer ?: continue
            val uv = draw.texture?.let { override -> layer?.let { uv(it, override, quad.uvs) } } ?: uv(texture, quad.uvs)
            boxes.add(quad.cube, Quad(quad.positions, uv, texture, color, draw.glint, overlay = draw.overlay, pass = pass))
        }
        boxes.flush()
    }

    /** The avatar body: the render parts of the frame's mask, the cape and player-textured elytra from the cape layer; lit by the white UI lightmap. */
    private fun player(model: PlayerModel, quads: MutableList<Quad>) {
        val frame = model.frame ?: return
        val skin = (model.renderer as? AvatarRenderer<*>)?.skin ?: return
        val passes = frame.passes
        val boxes = Boxes(quads)
        for (quad in CodeModelEmitter.quads(model.definition, frame.matrix, frame.poses)) {
            val part = PlayerModelMeshBuilder.part(quad.part)
            if (passes.none { PlayerModelMeshBuilder.shown(part, it.mask) && (!it.wings || part == PlayerModelMeshBuilder.WINGS) }) continue
            val texture = (if (PlayerModelMeshBuilder.cape(part)) frame.wings ?: skin.cape else skin.texture)?.takeIf { it.state == DynamicTextureState.LOADED } ?: continue
            boxes.add(quad.cube, Quad(quad.positions, uv(texture, quad.uvs), texture, WHITE, overlay = frame.overlay))
        }
        boxes.flush()
    }

    private fun item(renderer: EntityRenderer<*>, feature: ItemFeature, quads: MutableList<Quad>) {
        val stack = feature.stack ?: return
        val models = entities.context.models.item.models
        if (!models.loaded) return
        val display = feature.display?.let(DisplayContext::fromPosition) ?: DisplayContext.NONE
        val state = models.resolve(stack, display, EntityItemOwner(entity), ItemFeature.seed(entity.id, entity is LivingEntity, display))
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

    /** Hands the quads of each cube to [target], with the box they form and without the blank ones. */
    private class Boxes(val target: MutableList<Quad>) {
        private val quads = ArrayList<Quad>(PortraitBox.FACES)
        private var cube = -1

        fun add(cube: Int, quad: Quad) {
            if (cube != this.cube) flush()
            this.cube = cube
            quads += quad
        }

        fun flush() {
            val box = if (quads.size != PortraitBox.FACES || quads[0].pass) null else {
                PortraitBox.of(quads.map { it.positions }, BooleanArray(PortraitBox.FACES) { opaque(quads[it]) })
            }
            for ((face, quad) in quads.withIndex()) {
                if (blank(quad.texture, quad.uv)) continue
                target += if (box == null) quad else Quad(quad.positions, quad.uv, quad.texture, quad.color, quad.glint, overlay = quad.overlay, box = box, face = face)
            }
            quads.clear()
        }
    }

    private class ItemCollector(val matrix: Mat4f, val quads: MutableList<Quad>) : BlockVertexConsumer {
        override fun ensureSize(primitives: Int) = Unit

        override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) =
            addQuad(offset, positions, uv, texture, light, tint.rgba(), ao, 0, null)

        override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBAColor, ao: IntArray, emission: Int, glintUV: FloatArray?) {
            val transformed = FloatArray(12)
            for (vertex in 0 until 4) {
                val point = CodeModelEmitter.transform(matrix, offset.x + positions[vertex * 3], offset.y + positions[vertex * 3 + 1], offset.z + positions[vertex * 3 + 2])
                transformed[vertex * 3] = point.x; transformed[vertex * 3 + 1] = point.y; transformed[vertex * 3 + 2] = point.z
            }
            val glint = texture as? GlintTexture
            quads += Quad(transformed, PackedUVArray(uv.raw.copyOf()), glint?.texture ?: texture, tint.argb, glint?.mode ?: 0, glintUV = glintUV)
        }
    }

    internal companion object {
        private const val WHITE = -1

        /** Whether a face with [uv] in [texture] shows only fully transparent texels: it draws nothing, but would cut the faces around it. */
        fun blank(texture: ShaderTexture, uv: PackedUVArray) = !texture.solid && texels(texture, uv) { u0, v0, u1, v1 -> blank(u0, v0, u1, v1) }

        /** Whether nothing shows through [quad]. */
        fun opaque(quad: Quad) = quad.color ushr 24 == 0xFF && (quad.texture.solid || texels(quad.texture, quad.uv) { u0, v0, u1, v1 -> opaque(u0, v0, u1, v1) })

        /** Drawn without its alpha. */
        private val ShaderTexture.solid get() = this is TextureSurface.Texture && surface == TextureSurface.OPAQUE

        /** The [check] of the part of [drawn] spanned by [uv], false where its texels are not known. */
        private inline fun texels(drawn: ShaderTexture, uv: PackedUVArray, check: VisibleTexels.(Float, Float, Float, Float) -> Boolean): Boolean {
            val texture = (drawn as? TextureSurface.Texture)?.texture ?: drawn
            val visible: VisibleTexels?
            val sampler: TextureSampler
            when (texture) {
                is Texture -> { visible = texture.visible; sampler = texture.sampler }
                is DynamicTexture -> { visible = texture.visible; sampler = texture.sampler }
                else -> return false
            }
            if (visible == null || sampler.linear) return false // linear filtering blends in the texels around the face
            val width = texture.transformU(1.0f)
            val height = texture.transformV(1.0f)
            var u0 = Float.POSITIVE_INFINITY; var u1 = Float.NEGATIVE_INFINITY
            var v0 = Float.POSITIVE_INFINITY; var v1 = Float.NEGATIVE_INFINITY
            for (vertex in 0 until 4) {
                val u = uv[vertex].u / width
                val v = uv[vertex].v / height
                u0 = minOf(u0, u); u1 = maxOf(u1, u)
                v0 = minOf(v0, v); v1 = maxOf(v1, v)
            }
            return visible.check(u0, v0, u1, v1)
        }

        private fun color(tint: RGBColor, alpha: Float) = ((alpha.coerceIn(0.0f, 1.0f) * 255.0f).toInt() shl 24) or (tint.rgb and 0xFFFFFF)

        private fun uv(texture: ShaderTexture, uvs: FloatArray) = PackedUVArray().apply { for (vertex in 0 until 4) this[vertex] = texture.transformUV(uvs[vertex * 2], uvs[vertex * 2 + 1]) }

        /** The uv of the mesh's own [layer] mapped into the texture of [override]. */
        private fun uv(layer: ShaderTexture, override: SkeletalInstance.TextureOverride, uvs: FloatArray) = PackedUVArray().apply {
            for (vertex in 0 until 4) {
                val own = layer.transformUV(Vec2f(uvs[vertex * 2], uvs[vertex * 2 + 1]))
                this[vertex] = PackedUV(own.x * override.scale.x + override.offset.x, own.y * override.scale.y + override.offset.y)
            }
        }
    }
}
