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

package org.libreblock.gui.rendering.entities.renderer.living.aquatic

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.entities.entities.animal.water.AbstractFish
import org.libreblock.data.entities.entities.animal.water.Cod
import org.libreblock.data.entities.entities.animal.water.PufferFish
import org.libreblock.data.entities.entities.animal.water.Salmon
import org.libreblock.data.entities.entities.animal.water.TropicalFish
import org.libreblock.data.entities.entities.animal.water.TropicalFish.TropicalFishVariants
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Factory
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.PoseCache
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Behavior 119: fish part animations and render transforms. */
object FishAnimation {
    private const val HALF_PI = (PI / 2.0).toFloat()

    enum class Kind { COD, SALMON, TROPICAL, PUFFERFISH }

    /** Cod and tropical fish tails: yaw −A × 0.45 sine(0.6 age), A 1 in water and 1.5 out. */
    fun tail(pose: ModelPose, part: String, age: Float, inWater: Boolean) {
        pose[part].yaw = -(if (inWater) 1.0f else 1.5f) * 0.45f * sin(0.6f * age)
    }

    /** Salmon back body yaw −A × 0.25 sine(B × 0.6 age), A,B = 1,1 in water and 1.3,1.7 out. */
    fun salmon(pose: ModelPose, age: Float, inWater: Boolean) {
        val amplitude = if (inWater) 1.0f else 1.3f
        val angle = if (inWater) 1.0f else 1.7f
        pose["body_back"].yaw = -amplitude * 0.25f * sin(angle * 0.6f * age)
    }

    /** Pufferfish side fins: right roll −0.2 + 0.4 sine(0.2 age), left 0.2 − 0.4 sine(0.2 age). */
    fun pufferfish(pose: ModelPose, small: Boolean, age: Float) {
        val wave = 0.4f * sin(0.2f * age)
        pose[if (small) "right_fin" else "right_blue_fin"].roll = -0.2f + wave
        pose[if (small) "left_fin" else "left_blue_fin"].roll = 0.2f - wave
    }

    /** The extra Y turn after the rotation chain, in degrees. */
    fun turn(kind: Kind, age: Float, inWater: Boolean) = when (kind) {
        Kind.SALMON -> (if (inWater) 1.0f else 1.3f) * 4.3f * sin((if (inWater) 1.0f else 1.7f) * 0.6f * age)
        Kind.PUFFERFISH -> 0.0f
        else -> 4.3f * sin(0.6f * age)
    }

    /** The out-of-water translation before the 90 degree Z turn, in blocks. */
    fun landOffset(kind: Kind) = when (kind) {
        Kind.COD -> Vec3f(0.1f, 0.1f, -0.1f)
        Kind.SALMON, Kind.TROPICAL -> Vec3f(0.2f, 0.1f, 0.0f)
        Kind.PUFFERFISH -> null
    }

    /** The pufferfish bob before the rotation chain, in blocks. */
    fun pufferfishLift(age: Float) = cos(0.05f * age) * 0.08f

    fun afterRotations(matrix: MMat4f, kind: Kind, age: Float, inWater: Boolean) {
        if (kind == Kind.PUFFERFISH) return
        matrix.rotateYAssign(rad(turn(kind, age, inWater)))
        if (inWater) return
        matrix.translateAssign(landOffset(kind)!!)
        matrix.rotateZAssign(HALF_PI)
    }
}

/** Behaviors 4, 77 and 119: the fish renderers sharing the fish render transforms. */
abstract class FishRenderer<E : AbstractFish>(renderer: EntitiesRenderer, entity: E, private val kind: FishAnimation.Kind) : LivingModelRenderer<E>(renderer, entity) {
    protected val poses = PoseCache()
    protected val inWater get() = entity.physics.inWater

    override fun rotations(matrix: MMat4f, placement: EntityRenderLogic.Placement) {
        if (kind == FishAnimation.Kind.PUFFERFISH) matrix.translateAssign(Vec3f(0.0f, FishAnimation.pufferfishLift(state.age), 0.0f))
        super.rotations(matrix, placement)
        FishAnimation.afterRotations(matrix, kind, state.age, inWater)
    }
}

class CodRenderer(renderer: EntitiesRenderer, entity: Cod) : FishRenderer<Cod>(renderer, entity, FishAnimation.Kind.COD) {

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val pose = poses[MODEL]
        FishAnimation.tail(pose, "tail_fin", state.age, inWater)
        submitBase(MODEL.name, MODEL.mesh, pose, base)
    }

    companion object {
        const val SHADOW = 0.3f
        val MODEL = Textured("cod", FishMeshes.cod(), "fish/cod")
        val FACTORY = Factory<Cod>(Cod.identifier, { listOf(MODEL) }) { r, e -> CodRenderer(r, e) }
    }
}

/** A salmon selects the small, medium or large mesh by its size variant; all use salmon.png. */
class SalmonRenderer(renderer: EntitiesRenderer, entity: Salmon) : FishRenderer<Salmon>(renderer, entity, FishAnimation.Kind.SALMON) {

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val model = SIZES[entity.size.coerceIn(0, 2)]
        val pose = poses[model]
        FishAnimation.salmon(pose, state.age, inWater)
        submitBase(model.name, model.mesh, pose, base)
    }

    companion object {
        const val SHADOW = 0.4f
        val SIZES = listOf(Textured("salmon_small", FishMeshes.salmon(0.5f), "fish/salmon"), Textured("salmon", FishMeshes.salmon(), "fish/salmon"), Textured("salmon_large", FishMeshes.salmon(1.5f), "fish/salmon"))
        val FACTORY = Factory<Salmon>(Salmon.identifier, { SIZES }) { r, e -> SalmonRenderer(r, e) }
    }
}

/** The tropical fish body and pattern selection: base model and tint, pattern model and tint. */
class TropicalFishSkin(val base: Textured, val baseTint: RGBColor, val pattern: Textured, val patternTint: RGBColor)

/** Behavior 119 colouring: tinted base model and the tinted pattern copy at order 1, skipped while invisible. */
class TropicalFishRenderer(renderer: EntitiesRenderer, entity: TropicalFish) : FishRenderer<TropicalFish>(renderer, entity, FishAnimation.Kind.TROPICAL) {

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val skin = skin(entity.variant, entity.baseColor, entity.patternColor)
        val pose = poses[skin.base]
        FishAnimation.tail(pose, "tail", state.age, inWater)
        submitBase(skin.base.name, skin.base.mesh, pose, base, skin.baseTint)
        if (!patternDrawn(state.invisible)) return
        val pattern = poses[skin.pattern]
        FishAnimation.tail(pattern, "tail", state.age, inWater)
        submit(skin.pattern.name, skin.pattern.mesh, pattern, base, skin.patternTint, overlay = layerOverlay, order = 1)
    }

    companion object {
        const val SHADOW = 0.15f
        val SMALL = Textured("tropical_fish_small", FishMeshes.smallTropical(), "fish/tropical_a")
        val LARGE = Textured("tropical_fish_large", FishMeshes.largeTropical(), "fish/tropical_b")
        private val SMALL_PATTERN = FishMeshes.smallTropical(0.008f)
        private val LARGE_PATTERN = FishMeshes.largeTropical(0.008f)
        val PATTERNS = TropicalFishVariants.entries.associateWith {
            val large = it.ordinal >= 6
            val index = it.ordinal % 6 + 1
            if (large) Textured("tropical_fish_large_pattern", LARGE_PATTERN, "fish/tropical_b_pattern_$index") else Textured("tropical_fish_small_pattern", SMALL_PATTERN, "fish/tropical_a_pattern_$index")
        }
        val FACTORY = Factory<TropicalFish>(TropicalFish.identifier, { listOf(SMALL, LARGE) + PATTERNS.values }) { r, e -> TropicalFishRenderer(r, e) }

        fun skin(variant: TropicalFishVariants, base: DyeColors, pattern: DyeColors) = TropicalFishSkin(if (variant.ordinal >= 6) LARGE else SMALL, base.rgb, PATTERNS.getValue(variant), pattern.rgb)

        fun patternDrawn(invisible: Boolean) = !invisible
    }
}

/** A pufferfish selects its mesh from the puff state (0 small, 1 medium, any other value big); its shadow radius is 0.1 + 0.1 × puff state. */
class PufferfishRenderer(renderer: EntitiesRenderer, entity: PufferFish) : FishRenderer<PufferFish>(renderer, entity, FishAnimation.Kind.PUFFERFISH) {

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val puff = entity.puffState
        val model = model(puff)
        val pose = poses[model]
        FishAnimation.pufferfish(pose, puff == 0, state.age)
        submitBase(model.name, model.mesh, pose, base)
    }

    companion object {
        val SMALL = Textured("pufferfish_small", FishMeshes.smallPufferfish(), "fish/pufferfish")
        val MEDIUM = Textured("pufferfish_medium", FishMeshes.mediumPufferfish(), "fish/pufferfish")
        val BIG = Textured("pufferfish_big", FishMeshes.bigPufferfish(), "fish/pufferfish")
        val FACTORY = Factory<PufferFish>(PufferFish.identifier, { listOf(SMALL, MEDIUM, BIG) }) { r, e -> PufferfishRenderer(r, e) }

        fun model(puff: Int) = when (puff) {
            0 -> SMALL
            1 -> MEDIUM
            else -> BIG
        }

        fun shadowRadius(puff: Int) = EntityRenderLogic.pufferfishShadowRadius(puff)
    }
}
