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

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.registries.blocks.properties.ChestTypes
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.RenderConstants
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelRenderer.PartPose
import org.libreblock.gui.rendering.chunk.entities.renderer.end.EndCubeRenderer
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.glint.GlintVertexConsumer.Companion.glint
import org.libreblock.gui.rendering.glint.ItemGlint
import org.libreblock.gui.rendering.light.ao.AmbientOcclusionUtil
import org.libreblock.gui.rendering.system.base.texture.array.StaticTextureArray
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.shader.TextureSurface
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import kotlin.math.PI

/** The two end cube render types and their portal layer counts. */
enum class EndCubeEffect(val id: String, val gateway: Boolean, val layers: Int) {
    PORTAL("portal", false, EndCubeRenderer.PORTAL_LAYERS),
    GATEWAY("gateway", true, EndCubeRenderer.GATEWAY_LAYERS);

    companion object {
        fun parse(id: String?): EndCubeEffect? = entries.firstOrNull { it.id == id }
    }
}

/** One submission of a special model that uses its own render type instead of block quads. */
data class EndCubePass(val effect: EndCubeEffect, val matrix: Mat4f)

/** A code-built special model with its data, drawn in block space without a block entity (item forms and block-state forms). */
sealed interface SpecialModel {
    val culled get() = true

    /** Whether the render type is translucent, so the model draws with the translucent blocks and items. */
    val translucent get() = false

    /** Whether the model draws with blending: translucent ones, and the banner and shield patterns, which still draw with the solid models. */
    val blended get() = translucent

    /** The models this special model submits, in draw order. */
    fun submissions(): List<Submission>

    /** Emits the quads in their own winding with [glint] mode bits; [shade] bakes the axis shade of [CodeModelEmitter.shade] into the tint. */
    fun emit(textures: StaticTextureArray, matrix: Mat4f, consumer: BlockVertexConsumer, shade: Boolean = true, glint: Int = 0) {
        val target = consumer.glint(glint)
        for (submission in submissions()) {
            val atlas = submission.atlas
            if (atlas == null) {
                CodeModelEmitter.emit(textures, submission.model, matrix, target, submission.tint, submission.poses, submission.texture, shade, submission.surface)
            } else {
                val file = submission.texture!!
                val id = ResourceLocation(file.namespace, file.path.removePrefix("textures/").removeSuffix(".png"))
                val sprite = textures.spriteOrMissing(atlas, id) ?: continue
                CodeModelEmitter.emit(submission.model, matrix, target, sprite, submission.tint, submission.poses, shade, submission.surface)
            }
        }
    }

    /** One submitted model; [texture] is the complete texture file replacing the model's own, if any. */
    data class Submission(val model: BlockEntityModel, val texture: ResourceLocation? = null, val tint: RGBColor = CodeModelEmitter.WHITE, val poses: PoseMap = emptyMap(), val atlas: TextureAtlasType? = null, val surface: TextureSurface = TextureSurface.DEFAULT)

    /** Chest; the lid and lock angle is minus half pi times [openness], unsmoothed. */
    data class Chest(val type: ChestTypes, val sprite: String, val openness: Float = 0.0f) : SpecialModel {
        override fun submissions() = listOf(Submission(BlockEntityRenderLogic.chestModel(type), sprite(sprite), poses = mapOf("lid" to PartPose(rotation = Vec3f(-PI.toFloat() / 2 * openness, 0.0f, 0.0f)))))
    }

    data class Shulker(val sprite: String, val openness: Float = 0.0f) : SpecialModel {
        override val culled get() = false
        override fun submissions() = listOf(Submission(BlockEntityModels.SHULKER, sprite(sprite), poses = mapOf("lid" to PartPose(rotation = Vec3f(0.0f, Math.toRadians(270.0 * openness).toFloat(), 0.0f), translation = Vec3f(0.0f, -8.0f * openness, 0.0f)))))
    }

    /** Mob head of [kind] (or kind player with the default skin); [texture] is a complete texture file override. */
    data class Head(val kind: String, val texture: ResourceLocation? = null, val animation: Float = 0.0f) : SpecialModel {
        override val culled get() = false
        override fun submissions(): List<Submission> {
            val model = when (kind) {
                "dragon" -> BlockEntityModels.DRAGON_HEAD
                "piglin" -> BlockEntityModels.PIGLIN_HEAD
                "zombie", "player" -> BlockEntityModels.HUMANOID_HEAD
                else -> BlockEntityModels.SKULL
            }
            val poses = when (kind) {
                "dragon" -> mapOf("head.jaw" to PartPose(rotation = Vec3f(BlockEntityRenderLogic.dragonJaw(animation), 0.0f, 0.0f)))
                "piglin" -> mapOf(
                    "head.left_ear" to PartPose(rotation = Vec3f(0.0f, 0.0f, BlockEntityRenderLogic.piglinLeftEar(animation))),
                    "head.right_ear" to PartPose(rotation = Vec3f(0.0f, 0.0f, BlockEntityRenderLogic.piglinRightEar(animation))),
                )

                else -> emptyMap()
            }
            return listOf(Submission(model, texture ?: ResourceLocation.of(BlockEntityRenderLogic.skullTexture(kind)), poses = poses))
        }
    }

    /** Humanoid head with a player skin texture file, always translucent. */
    data class PlayerHead(val texture: ResourceLocation, val skin: ShaderTexture? = null) : SpecialModel {
        override val culled get() = false
        override val translucent get() = true
        override fun submissions() = listOf(Submission(BlockEntityModels.HUMANOID_HEAD, texture))

        override fun emit(textures: StaticTextureArray, matrix: Mat4f, consumer: BlockVertexConsumer, shade: Boolean, glint: Int) {
            if (skin == null) return super.emit(textures, matrix, consumer, shade, glint)
            CodeModelEmitter.emit(BlockEntityModels.HUMANOID_HEAD, matrix, consumer.glint(glint), skin, shade = shade)
        }
    }

    /** Banner body and flag, then the base layer at order 1 and up to 16 pattern layers. */
    data class Banner(val wall: Boolean, val color: DyeColors, val layers: List<Pair<String, DyeColors>> = emptyList()) : SpecialModel {
        override val blended get() = true

        override fun submissions(): List<Submission> {
            val flag = if (wall) BlockEntityModels.BANNER_FLAG_WALL else BlockEntityModels.BANNER_FLAG_STANDING
            val poses = mapOf("flag" to PartPose(rotation = Vec3f(BlockEntityRenderLogic.bannerFlagXRotation(0.0f), 0.0f, 0.0f)))
            val submissions = mutableListOf(
                Submission(if (wall) BlockEntityModels.BANNER_WALL else BlockEntityModels.BANNER_STANDING, surface = TextureSurface.OPAQUE),
                Submission(flag, poses = poses, surface = TextureSurface.OPAQUE),
                Submission(flag, sprite("entity/banner/base"), tint(color), poses, TextureAtlasType.BANNER_PATTERNS, TextureSurface.BLENDED),
            )
            for ((pattern, dye) in layers.take(16)) {
                submissions += Submission(flag, BlockEntityRenderLogic.bannerPatternSprite(pattern).texture(), tint(dye), poses, TextureAtlasType.BANNER_PATTERNS, TextureSurface.BLENDED)
            }
            return submissions
        }
    }

    data object Bell : SpecialModel {
        override fun submissions() = listOf(Submission(BlockEntityModels.BELL))
    }

    data class Book(val openness: Float, val flip1: Float, val flip2: Float) : SpecialModel {
        override fun submissions() = listOf(Submission(BlockEntityModels.BOOK, poses = BlockEntityRenderLogic.bookPoses(openness, flip1, flip2)))
    }

    data object Conduit : SpecialModel {
        override fun submissions() = listOf(Submission(BlockEntityModels.CONDUIT_SHELL))
    }

    /** Decorated pot; [sides] are the pattern asset ids of back, left, right and front, null for blank. */
    data class Pot(val sides: List<String?> = listOf(null, null, null, null)) : SpecialModel {
        override fun submissions(): List<Submission> {
            val submissions = mutableListOf(Submission(BlockEntityModels.POT_BASE))
            for ((index, model) in listOf(BlockEntityModels.POT_BACK, BlockEntityModels.POT_LEFT, BlockEntityModels.POT_RIGHT, BlockEntityModels.POT_FRONT).withIndex()) {
                val pattern = sides.getOrNull(index)
                submissions += Submission(model, pattern?.let { BlockEntityRenderLogic.potPatternSprite(it).texture() })
            }
            return submissions
        }

        /** A pattern without a sprite draws the missing texture. */
        override fun emit(textures: StaticTextureArray, matrix: Mat4f, consumer: BlockVertexConsumer, shade: Boolean, glint: Int) {
            val target = consumer.glint(glint)
            for (submission in submissions()) {
                val texture = submission.texture?.let { if (textures[it] == null) RenderConstants.DEBUG_TEXTURE_RESOURCE_LOCATION else it }
                CodeModelEmitter.emit(textures, submission.model, matrix, target, texture = texture, shade = shade)
            }
        }
    }

    /** Copper golem statue of [pose] with a complete texture file. */
    data class Golem(val pose: String, val texture: ResourceLocation) : SpecialModel {
        override val culled get() = false
        override fun submissions() = listOf(Submission(BlockEntityModels.copperGolem(pose, "entity/copper_golem/copper_golem"), texture))
    }

    /** Shield: the untinted body, then for a base color or patterns the base layer at order 1 and the pattern layers. */
    data class Shield(val base: DyeColors?, val layers: List<Pair<String, DyeColors>> = emptyList()) : SpecialModel {
        private val patterned get() = base != null || layers.isNotEmpty()
        override val blended get() = patterned

        override fun submissions(): List<Submission> {
            val submissions = mutableListOf(Submission(BlockEntityModels.SHIELD, sprite(if (patterned) "entity/shield/shield_base" else "entity/shield/shield_base_nopattern"), surface = TextureSurface.OPAQUE))
            if (!patterned) return submissions
            submissions += Submission(BlockEntityModels.SHIELD, sprite("entity/shield/base"), tint(base ?: DyeColors.WHITE), atlas = TextureAtlasType.SHIELD_PATTERNS, surface = TextureSurface.BLENDED)
            for ((pattern, dye) in layers.take(16)) {
                submissions += Submission(BlockEntityModels.SHIELD, BlockEntityRenderLogic.bannerPatternSprite(pattern, "entity/shield/").texture(), tint(dye), atlas = TextureAtlasType.SHIELD_PATTERNS, surface = TextureSurface.BLENDED)
            }
            return submissions
        }

        /** Patterned shields draw all base layers without glint, then one separate additive glint pass of the whole shield. */
        override fun emit(textures: StaticTextureArray, matrix: Mat4f, consumer: BlockVertexConsumer, shade: Boolean, glint: Int) {
            if (glint and ItemGlint.OVERLAY == 0) return super.emit(textures, matrix, consumer, shade, glint)
            super.emit(textures, matrix, consumer, shade, 0)
            CodeModelEmitter.emit(
                textures,
                BlockEntityModels.SHIELD,
                matrix,
                consumer.glint(glint or ItemGlint.OVERLAY),
                tint = CodeModelEmitter.WHITE,
                texture = sprite("entity/shield/shield_base"),
                shade = false,
            )
        }
    }

    /** Trident: the entity trident model, untinted (rendering/items, special model `minecraft:trident`). */
    data object Trident : SpecialModel {
        override fun submissions() = listOf(Submission(BlockEntityModels.TRIDENT))
    }

    /** End cube item: the unit cube with the end portal or end gateway render type, or its texture-quad fallback for quads-only targets such as GUI slots. */
    data class EndCube(val effect: EndCubeEffect) : SpecialModel {
        override fun submissions() = emptyList<Submission>()

        override fun emit(textures: StaticTextureArray, matrix: Mat4f, consumer: BlockVertexConsumer, shade: Boolean, glint: Int) {
            val texture = textures[END_PORTAL] ?: return
            emitFaces(matrix, consumer.glint(glint), texture)
        }

        private fun emitFaces(matrix: Mat4f, consumer: BlockVertexConsumer, texture: ShaderTexture) {
            val uv = PackedUVArray()
            for (positions in BlockEntityRenderLogic.END_CUBE_FACES.values) {
                val transformed = FloatArray(12)
                for (vertex in 0 until 4) {
                    val point = CodeModelEmitter.transform(matrix, positions[vertex * 3], positions[vertex * 3 + 1], positions[vertex * 3 + 2])
                    transformed[vertex * 3] = point.x; transformed[vertex * 3 + 1] = point.y; transformed[vertex * 3 + 2] = point.z
                }
                consumer.addQuad(Vec3f.EMPTY, transformed, uv, texture, LightLevel.MAX_LEVEL, CodeModelEmitter.WHITE, AmbientOcclusionUtil.EMPTY)
            }
        }
    }

    companion object {
        val END_PORTAL = EndCubeRenderer.PORTAL
        val END_SKY = EndCubeRenderer.SKY

        /** The texture file of a sprite path, keeping its namespace. */
        fun sprite(path: String): ResourceLocation = ResourceLocation.of(path).texture()

        private fun tint(color: DyeColors): RGBColor = BlockEntityRenderLogic.rgb(BlockEntityRenderLogic.dyeTint(color))

        /** All texture files special models may sample besides the registered block entity models. */
        val TEXTURES: List<ResourceLocation> = buildList {
            add(sprite("entity/shield/shield_base"))
            add(sprite("entity/shield/shield_base_nopattern"))
            add(sprite("entity/shield/base"))
            add(sprite("entity/trident/trident"))
            for (pattern in BlockEntityModelRegistry.BANNER_PATTERNS) add(sprite("entity/shield/$pattern"))
            add(ResourceLocation.of(BlockEntityRenderLogic.skullTexture("player")))
        }
    }
}
