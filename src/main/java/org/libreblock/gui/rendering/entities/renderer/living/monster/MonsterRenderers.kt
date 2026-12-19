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

package org.libreblock.gui.rendering.entities.renderer.living.monster

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.Breeze
import org.libreblock.data.entities.entities.animal.HappyGhast
import org.libreblock.data.entities.entities.monster.Blaze
import org.libreblock.data.entities.entities.monster.CaveSpider
import org.libreblock.data.entities.entities.monster.Creaking
import org.libreblock.data.entities.entities.monster.Creeper
import org.libreblock.data.entities.entities.monster.ElderGuardian
import org.libreblock.data.entities.entities.monster.Endermite
import org.libreblock.data.entities.entities.monster.Ghast
import org.libreblock.data.entities.entities.monster.Guardian
import org.libreblock.data.entities.entities.monster.MagmaCube
import org.libreblock.data.entities.entities.monster.Phantom
import org.libreblock.data.entities.entities.monster.Shulker
import org.libreblock.data.entities.entities.monster.Silverfish
import org.libreblock.data.entities.entities.monster.Slime
import org.libreblock.data.entities.entities.monster.Spider
import org.libreblock.data.entities.entities.monster.SulfurCube
import org.libreblock.data.entities.entities.monster.Vex
import org.libreblock.data.entities.entities.monster.Warden
import org.libreblock.data.entities.entities.monster.raid.Ravager
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.feature.beam.BeamFeature
import org.libreblock.gui.rendering.entities.feature.beam.BeamRegister
import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.scaled
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Factory
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.lerp
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.model.code.ModelDrawFeature
import org.libreblock.gui.rendering.entities.model.code.ModelEntityRenderer
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.data.predicates.AdventurePredicates
import org.libreblock.data.registries.registries.Registries
import org.libreblock.input.interaction.InteractionComponents
import org.libreblock.data.registries.item.items.block.legacy.PixLyzerBlockItem
import org.libreblock.data.registries.item.items.block.BlockItem
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.WornHead
import org.libreblock.gui.rendering.entities.renderer.item.TNTRenderLogic
import org.libreblock.gui.rendering.entities.feature.block.flashing.FlashingBlockFeature
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.gui.rendering.entities.renderer.living.mount.MountEquipment.submit
import org.libreblock.gui.rendering.entities.renderer.living.mount.MountEquipment
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.HumanoidArmor
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.HeldItems
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.AgedSkin
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.PoseCache
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.time.Duration

/** Behavior 66: creeper renderer with swell scale and charged energy swirl layer. */
class CreeperRenderer(renderer: EntitiesRenderer, entity: Creeper) : LivingModelRenderer<Creeper>(renderer, entity) {
    private val pose = ModelPose(BASE.mesh)

    private fun swelling(): Float = entity.swelling(state.partial)

    override val whiteOverlayProgress get() = MonsterAnimation.creeperWhite(swelling())

    override fun scale(matrix: MMat4f) {
        val s = MonsterAnimation.creeperSwell(swelling())
        matrix.scaleAssign(s)
    }

    override fun submit(state: LivingRenderState, base: MMat4f) {
        pose.reset()
        MonsterAnimation.creeper(pose, state.headYaw, state.headPitch, state.walkPosition, state.walkSpeed)
        submitBase(BASE.name, BASE.mesh, pose, base)
        if (entity.isCharged) {
            val offset = MonsterAnimation.creeperSwirlOffset(state.age)
            submit(CHARGED.name, CHARGED.mesh, pose, base, RGBColor(0x808080), translucent = true, swirl = swirl(CHARGED, offset, offset), order = 1)
        }
    }

    companion object {
        val BASE = Textured("creeper", MonsterMeshes.creeper(), "creeper/creeper")
        val CHARGED = Textured("creeper_armor", MonsterMeshes.creeper(2.0f), "creeper/creeper_armor")
        val FACTORY = Factory<Creeper>(Creeper.identifier, { listOf(BASE, CHARGED) }) { r, e -> CreeperRenderer(r, e) }
    }
}

/** Behavior 67: spider and cave spider renderer (flip 180, emissive eyes even while invisible). */
open class SpiderRenderer<E : Spider>(renderer: EntitiesRenderer, entity: E, private val baseModel: Textured, private val eyesModel: Textured) : LivingModelRenderer<E>(renderer, entity) {
    private val pose = ModelPose(baseModel.mesh)
    override val flip get() = FLIP

    override fun submit(state: LivingRenderState, base: MMat4f) {
        pose.reset()
        MonsterAnimation.spider(pose, state.headYaw, state.headPitch, state.walkPosition, state.walkSpeed)
        submitBase(baseModel.name, baseModel.mesh, pose, base)
        submit(eyesModel.name, eyesModel.mesh, pose, base, ChatColors.WHITE.rgb(), translucent = true, eyes = true)
    }

    companion object {
        const val FLIP = 180.0f
        val SPIDER_MESH = MonsterMeshes.spider()
        val CAVE_MESH = MonsterMeshes.spider(0.7f)
        val SPIDER_BASE = Textured("spider", SPIDER_MESH, "spider/spider")
        val SPIDER_EYES = Textured("spider", SPIDER_MESH, "spider/spider_eyes")
        val CAVE_BASE = Textured("cave_spider", CAVE_MESH, "spider/cave_spider")
        val CAVE_EYES = Textured("cave_spider", CAVE_MESH, "spider/spider_eyes")
        val SPIDER = Factory<Spider>(Spider.identifier, { listOf(SPIDER_BASE, SPIDER_EYES) }) { r, e -> SpiderRenderer(r, e, SPIDER_BASE, SPIDER_EYES) }
        val CAVE_SPIDER = Factory<CaveSpider>(CaveSpider.identifier, { listOf(CAVE_BASE, CAVE_EYES) }) { r, e -> SpiderRenderer(r, e, CAVE_BASE, CAVE_EYES) }
    }
}

/** Behaviors 68 and 144: silverfish renderer. */
class SilverfishRenderer(renderer: EntitiesRenderer, entity: Silverfish) : LivingModelRenderer<Silverfish>(renderer, entity) {
    private val pose = ModelPose(MODEL.mesh)

    override fun submit(state: LivingRenderState, base: MMat4f) {
        pose.reset()
        MonsterAnimation.silverfish(pose, state.age)
        submitBase(MODEL.name, MODEL.mesh, pose, base)
    }

    companion object {
        val MODEL = Textured("silverfish", MonsterMeshes.silverfish(), "silverfish/silverfish")
        val FACTORY = Factory<Silverfish>(Silverfish.identifier, { listOf(MODEL) }) { r, e -> SilverfishRenderer(r, e) }
    }
}

/** Behaviors 68 and 145: endermite renderer. */
class EndermiteRenderer(renderer: EntitiesRenderer, entity: Endermite) : LivingModelRenderer<Endermite>(renderer, entity) {
    private val pose = ModelPose(MODEL.mesh)

    override fun submit(state: LivingRenderState, base: MMat4f) {
        pose.reset()
        MonsterAnimation.endermite(pose, state.age)
        submitBase(MODEL.name, MODEL.mesh, pose, base)
    }

    companion object {
        val MODEL = Textured("endermite", MonsterMeshes.endermite(), "endermite/endermite")
        val FACTORY = Factory<Endermite>(Endermite.identifier, { listOf(MODEL) }) { r, e -> EndermiteRenderer(r, e) }
    }
}

/** Behavior 74: slime renderer. */
class SlimeRenderer(renderer: EntitiesRenderer, entity: Slime) : LivingModelRenderer<Slime>(renderer, entity) {
    override fun scale(matrix: MMat4f) {
        matrix.scaleAssign(Vec3f(0.999f, 0.999f, 0.999f))
        matrix.translateAssign(Vec3f(0.0f, 0.001f, 0.0f))
        matrix.scaleAssign(MonsterAnimation.slimeScale(entity.size.toFloat(), squish(entity, state.partial)))
    }

    override fun submit(state: LivingRenderState, base: MMat4f) {
        submitBase(INNER.name, INNER.mesh, null, base)
        when {
            !state.invisible -> submit(OUTER.name, OUTER.mesh, null, base, translucent = true, order = 1)
            state.glowing -> submit(OUTER.name, OUTER.mesh, null, base, translucent = true, mode = ModelDrawFeature.Mode.OUTLINE, order = 1)
        }
    }

    companion object {
        /** The squish interpolated from its previous to its current value. */
        fun squish(entity: Slime, partial: Float) = entity.oldSquish + partial * (entity.squish - entity.oldSquish)

        val INNER = Textured("slime", MonsterMeshes.slime(), "slime/slime")
        val OUTER = Textured("slime_outer", MonsterMeshes.slimeOuter(), "slime/slime")
        val FACTORY = Factory<Slime>(Slime.identifier, { listOf(INNER, OUTER) }) { r, e -> SlimeRenderer(r, e) }
    }
}

/** Behavior 74: magma cube renderer (block light 15, no outer layer). */
class MagmaCubeRenderer(renderer: EntitiesRenderer, entity: MagmaCube) : LivingModelRenderer<MagmaCube>(renderer, entity) {
    private val pose = ModelPose(MODEL.mesh)

    override fun scale(matrix: MMat4f) {
        matrix.scaleAssign(MonsterAnimation.slimeScale(entity.size.toFloat(), SlimeRenderer.squish(entity, state.partial)))
    }

    override fun submit(state: LivingRenderState, base: MMat4f) {
        pose.reset()
        MonsterAnimation.magmaCube(pose, SlimeRenderer.squish(entity, state.partial))
        submitBase(MODEL.name, MODEL.mesh, pose, base)
    }

    companion object {
        val MODEL = Textured("magma_cube", MonsterMeshes.magmaCube(), "slime/magmacube")
        val FACTORY = Factory<MagmaCube>(MagmaCube.identifier, { listOf(MODEL) }) { r, e -> MagmaCubeRenderer(r, e) }
    }
}

/** Sulfur cube renderer with its fuse swell and flash, contained block and worn head. */
class SulfurCubeRenderer(renderer: EntitiesRenderer, entity: SulfurCube) : LivingModelRenderer<SulfurCube>(renderer, entity) {
    private val outerPoses = PoseCache()
    private val skullPoses = HashMap<String, ModelPose>()
    private val block = FlashingBlockFeature(this, null).register()
    private var containedStack: ItemStack? = null
    private var containedState: BlockState? = null

    /** The contained block of [stack], resolved again only when the body item changes. */
    private fun containedState(stack: ItemStack): BlockState? {
        if (stack !== containedStack) {
            containedStack = stack
            containedState = contained(stack, entity.session.registries)
        }
        return containedState
    }

    override fun scale(matrix: MMat4f) {
        val baby = entity.isBaby
        matrix.scaleAssign(Vec3f(0.999f, 0.999f, 0.999f))
        matrix.translateAssign(Vec3f(0.0f, 0.001f, 0.0f))
        val stack = entity.equipment[EquipmentSlots.BODY]
        matrix.scaleAssign(MonsterAnimation.slimeScale(entity.size.toFloat(), SlimeRenderer.squish(entity, state.partial), stack != null && WornHead.skull(stack) == null))
        val fuse = fuse(entity, state.partial)
        if (fuse > 0.0f && fuse < 10.0f) matrix.scaleAssign(Vec3f(1.0f + TNTRenderLogic.swell(fuse)))
        val s = if (baby) 1.0f else 0.5f
        matrix.scaleAssign(Vec3f(s, s, s))
        val lift = (if (baby) 1.24f else 0.98f) - if (!state.invisible) 1.0f / 16.0f else 0.0f
        matrix.translateAssign(Vec3f(0.0f, lift, 0.0f))
    }

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val outer = OUTER[entity.isBaby]
        val inner = INNER[entity.isBaby]
        val stack = entity.equipment[EquipmentSlots.BODY]
        val skull = WornHead.skull(stack)
        val fuse = fuse(entity, state.partial)
        val flash = fuse > 0.0f && TNTRenderLogic.flashes(fuse)
        val overlay = if (flash) FLASH_OVERLAY else layerOverlay
        val contained = if (skull == null && stack != null) containedState(stack) else null
        block.state = contained
        if (contained != null) {
            block.overlay(overlay)
            block.transform = MMat4f(base).apply {
                rotateXAssign(PI.toFloat())
                if (entity.isBaby) scaleAssign(Vec3f(0.5f, 0.5f, 0.5f))
                translateAssign(Vec3f(-0.5f, -0.518f, -0.5f))
            }
        } else if (skull == null && !state.invisible) {
            submit(inner.name, inner.mesh, null, base, translucent = true, overlay = overlay, order = -1)
        }
        val pose = outerPoses[outer]
        submitBase(outer.name, outer.mesh, pose, base, translucent = true)
        if (skull != null) wornHead(skull, pose, base, state)
    }

    /** The worn head on the outer cube, a player head's skin drawn cutout. */
    private fun wornHead(skull: WornHead.Skull, pose: ModelPose, base: MMat4f, state: LivingRenderState) {
        val definition = WornHead.definition(skull.kind)
        val skullPose = skullPoses.getOrPut(skull.kind) { ModelPose(definition) }
        WornHead.animate(skullPose, skull.kind, state.walkPosition)
        val matrix = MMat4f(base).apply {
            WornHead.headTransform(this, pose, WornHead.SULFUR_CUBE, false, "cube")
            WornHead.skullTransform(this, WornHead.SULFUR_CUBE.k)
        }
        submit(WornHead.name(skull), definition, skullPose, matrix, ChatColors.WHITE.rgb(), translucent = false)
    }

    companion object {
        val OUTER = AgedSkin(Textured("sulfur_cube_outer", MonsterMeshes.sulfurCube(false, false), "sulfur_cube/sulfur_cube_outer"), Textured("sulfur_cube_outer_small", MonsterMeshes.sulfurCube(false, true), "sulfur_cube/sulfur_cube_outer_small"))
        val INNER = AgedSkin(Textured("sulfur_cube_inner", MonsterMeshes.sulfurCube(true, false), "sulfur_cube/sulfur_cube_inner"), Textured("sulfur_cube_inner_small", MonsterMeshes.sulfurCube(true, true), "sulfur_cube/sulfur_cube_inner_small"))
        val FACTORY = Factory<SulfurCube>(SulfurCube.identifier, { OUTER.models + INNER.models }) { r, e -> SulfurCubeRenderer(r, e) }

        /** The white flash: the white column at full progress in the no-hurt row. */
        val FLASH_OVERLAY = OverlayTexture.pack(1.0f, false)

        /** The fuse remaining: the fuse minus the partial tick plus 1 while primed, else 0. */
        fun fuse(entity: SulfurCube, partial: Float) = if (entity.fuse >= 0) entity.fuse - partial + 1.0f else 0.0f

        /** The default state of the item's block with its `minecraft:block_state` component applied. */
        fun contained(stack: ItemStack, registries: Registries?) = when (val item = stack.item) {
            is BlockItem<*> -> item.block
            is PixLyzerBlockItem -> item.block
            else -> null
        }?.states?.default?.let { AdventurePredicates.applyStateOverrides(it, InteractionComponents[stack, InteractionComponents.BLOCK_STATE, registries]) }
    }
}

/** Behaviors 71 and 140: ghast renderer. */
class GhastRenderer(renderer: EntitiesRenderer, entity: Ghast) : LivingModelRenderer<Ghast>(renderer, entity) {
    private val pose = ModelPose(NORMAL.mesh)

    override fun submit(state: LivingRenderState, base: MMat4f) {
        pose.reset()
        MonsterAnimation.tentacles(pose, state.age)
        val model = if (entity.isAttacking) SHOOTING else NORMAL
        submitBase(model.name, model.mesh, pose, base)
    }

    companion object {
        val MESH = MonsterMeshes.ghast()
        val NORMAL = Textured("ghast", MESH, "ghast/ghast")
        val SHOOTING = Textured("ghast", MESH, "ghast/ghast_shooting")
        val FACTORY = Factory<Ghast>(Ghast.identifier, { listOf(NORMAL, SHOOTING) }) { r, e -> GhastRenderer(r, e) }
    }
}

/** Behaviors 71 and 141: happy ghast renderer with harness and ropes layers. */
class HappyGhastRenderer(renderer: EntitiesRenderer, entity: HappyGhast) : LivingModelRenderer<HappyGhast>(renderer, entity) {
    private val poses = PoseCache()

    override fun cullingBox(partial: Float): AABB? = super.cullingBox(partial)?.let { AABB(it.min.x, it.min.y - (it.max.y - it.min.y) * 0.5, it.min.z, it.max.x, it.max.y, it.max.z) }

    override val usesCullingBox get() = true
    private val harnessPose = ModelPose(HARNESS.mesh)
    private val babyHarnessPose = ModelPose(BABY_HARNESS.mesh)

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val model = SKIN[state.baby]
        val pose = poses[model]
        val stack = entity.equipment[EquipmentSlots.BODY]
        MonsterAnimation.happyGhast(pose, state.age, stack != null)
        submitBase(model.name, model.mesh, pose, base)
        val asset = HumanoidArmor.equippable(stack)?.asset
        if (asset != null) {
            val harness = if (state.baby) BABY_HARNESS else HARNESS
            val hPose = if (state.baby) babyHarnessPose else harnessPose
            val ridden = entity.attachment.passengers.isNotEmpty()
            hPose["goggles"].apply {
                pitch = if (ridden) 0.0f else -0.7854f
                y = if (ridden) 14.0f else 9.0f
            }
            for (draw in MountEquipment.draws(stack, harness, entity.session.registries, asset, start = 0)) submit(draw, harness.mesh, hPose, base)
        }
        if (entity.isLeashHolder && stack != null && entity.session.tags[MinecraftTagTypes.ITEM]?.isIn(HARNESSES, stack.item) == true) {
            val ropes = ROPES[state.baby]
            submit(ropes.name, ropes.mesh, pose, base, ChatColors.WHITE.rgb())
        }
    }

    companion object {
        fun harnessMesh(baby: Boolean): BlockEntityModel {
            val mesh = EntityMesh.mesh(64, 64, scale = 4.0f) {
                part("harness", 0, 24, 0) { box(0, 0, -8, -16, -8, 16, 16, 16) }
                part("goggles", 0, 14, -5.5f) { box(0, 32, -8, -2.5f, -2.5f, 16, 5, 5, 0.15f) }
            }
            return if (baby) mesh.scaled(0.2375f) else mesh
        }

        val SKIN = AgedSkin(Textured("happy_ghast", MonsterMeshes.happyGhast(false), "ghast/happy_ghast"), Textured("baby_happy_ghast", MonsterMeshes.happyGhast(true), "ghast/happy_ghast_baby"))
        val ROPES = AgedSkin(Textured("happy_ghast_ropes", MonsterMeshes.happyGhast(false, 0.2f), "ghast/happy_ghast_ropes"), Textured("baby_happy_ghast_ropes", MonsterMeshes.happyGhast(true, 0.2f), "ghast/happy_ghast_ropes"))
        val HARNESS = MountEquipment.Use("happy_ghast_body", "happy_ghast_harness", harnessMesh(false))
        val BABY_HARNESS = MountEquipment.Use("happy_ghast_body", "baby_happy_ghast_harness", harnessMesh(true))
        val HARNESSES = minecraft("harnesses")
        val FACTORY = Factory<HappyGhast>(HappyGhast.identifier, { SKIN.models + ROPES.models }, { MountEquipment.register(it, listOf(HARNESS, BABY_HARNESS), HumanoidArmor.assets()) }) { r, e -> HappyGhastRenderer(r, e) }
    }
}

/** Behavior 105: guardian beam parameters and colour calculation. */
object GuardianBeam {
    data class Params(val t: Float, val scale: Float, val red: Int, val green: Int, val blue: Int, val v0: Float, val capV: Float, val spin: Float) {
        fun v1(length: Float): Float = v0 + length * 2.5f
    }

    fun compute(attackCounter: Int, partial: Float, duration: Int): Params {
        val t = attackCounter + partial
        val s = t / duration.toFloat()
        val s2 = s * s
        val red = 64 + (191.0f * s2).toInt()
        val green = 32 + (191.0f * s2).toInt()
        val blue = 128 - (64.0f * s2).toInt()
        val v0 = -1.0f + ((t * 0.5f) % 1.0f)
        val capV = if (floor(t).toInt() % 2 == 0) 0.5f else 0.0f
        val spin = t * -0.075f
        return Params(t, s, red, green, blue, v0, capV, spin)
    }

    /** The beam frame from the entity origin [matrix]: up [eyeHeight], the Y turn then the X turn that point Y along [dx], [dy], [dz]; returns ℓ = |Δ| + 1. */
    fun transform(matrix: MMat4f, eyeHeight: Float, dx: Float, dy: Float, dz: Float): Float {
        val distance = sqrt(dx * dx + dy * dy + dz * dz)
        matrix.translateAssign(Vec3f(0.0f, eyeHeight, 0.0f))
        matrix.rotateYAssign((PI / 2).toFloat() - atan2(dz, dx))
        matrix.rotateXAssign(acos((dy / distance).coerceIn(-1.0f, 1.0f)))
        return distance + 1.0f
    }

    /** One beam vertex in the beam frame. */
    data class Vertex(val x: Float, val y: Float, val z: Float, val u: Float, val v: Float)

    /** The three quads (two crossed planes of radius 0.2 and the cap of radius 0.282 at the far end), spun by the attack time, of length [length]. */
    fun quads(params: Params, length: Float): List<Vertex> {
        val v1 = params.v1(length)
        fun at(angle: Double, radius: Float, y: Float, u: Float, v: Float) = Vertex(cos(params.spin + angle.toFloat()) * radius, y, sin(params.spin + angle.toFloat()) * radius, u, v)
        return listOf(
            at(PI, 0.2f, length, 0.4999f, v1), at(PI, 0.2f, 0.0f, 0.4999f, params.v0), at(0.0, 0.2f, 0.0f, 0.0f, params.v0), at(0.0, 0.2f, length, 0.0f, v1),
            at(PI / 2, 0.2f, length, 0.4999f, v1), at(PI / 2, 0.2f, 0.0f, 0.4999f, params.v0), at(3 * PI / 2, 0.2f, 0.0f, 0.0f, params.v0), at(3 * PI / 2, 0.2f, length, 0.0f, v1),
            at(3 * PI / 4, 0.282f, length, 0.5f, params.capV + 0.5f), at(PI / 4, 0.282f, length, 1.0f, params.capV + 0.5f), at(7 * PI / 4, 0.282f, length, 1.0f, params.capV), at(5 * PI / 4, 0.282f, length, 0.5f, params.capV),
        )
    }

    /** The colour of every vertex: the attack colour at alpha 255. */
    fun color(params: Params) = (0xFF shl 24) or (params.red shl 16) or (params.green shl 8) or params.blue
}

/** Behaviors 71 and 105: guardian and elder guardian renderer. */
open class GuardianRenderer<E : Guardian>(renderer: EntitiesRenderer, entity: E, private val model: Textured) : LivingModelRenderer<E>(renderer, entity) {
    private val pose = ModelPose(model.mesh)
    private val beam = BeamFeature(this, BeamRegister.GUARDIAN, true).register()

    override fun submit(state: LivingRenderState, base: MMat4f) {
        pose.reset()
        MonsterAnimation.guardian(pose, state.headYaw, state.headPitch, state.age, entity.spikes(state.partial), entity.tail(state.partial))
        val target = entity.target ?: renderer.context.requireSession().camera.entity
        if (target != entity) {
            val gPos = entity.renderInfo.position
            val tPos = target.renderInfo.position
            val above = (tPos.y + target.eyeHeight) > (gPos.y + entity.eyeHeight)
            val view = entity.renderInfo.rotation.front
            val eyeX = MonsterAnimation.guardianEyeX(view.x, view.z, (gPos.x - tPos.x).toFloat(), (gPos.z - tPos.z).toFloat())
            MonsterAnimation.guardianEye(pose, eyeX, above)
        }
        submitBase(model.name, model.mesh, pose, base)
        beam.commit(entity.target?.let { beam(it, state.partial) } ?: emptyList(), LightLevel.MAX)
    }

    /** The beam from the eye to the middle of [target], at full-bright light. */
    private fun beam(target: LivingEntity, partial: Float): List<BeamFeature.Vertex> {
        val position = entity.renderInfo.position
        val to = target.renderInfo.position
        val params = GuardianBeam.compute(entity.clientAttackTime, partial, entity.attackDuration)
        val frame = MMat4f(matrix)
        val length = GuardianBeam.transform(frame, entity.eyeHeight, (to.x - position.x).toFloat(), (to.y + target.dimensions.y * 0.5 - position.y - entity.eyeHeight).toFloat(), (to.z - position.z).toFloat())
        val m = frame.unsafe
        val normal = BeamFeature.normal(m, 0.0f, 1.0f, 0.0f)
        val color = GuardianBeam.color(params)
        return GuardianBeam.quads(params, length).map { BeamFeature.Vertex(BeamFeature.point(m, it.x, it.y, it.z), it.u, it.v, normal, color) }
    }

    /** The span from the eye to the middle of the target, at their current positions. */
    override fun attachedBox(): AABB? {
        val target = entity.target ?: return null
        val from = entity.physics.position
        val to = target.physics.position
        val eye = from.y + entity.eyeHeight
        val middle = to.y + target.dimensions.y * 0.5
        return AABB(min(from.x, to.x), min(eye, middle), min(from.z, to.z), max(from.x, to.x), max(eye, middle), max(from.z, to.z))
    }

    companion object {
        val GUARDIAN_MODEL = Textured("guardian", MonsterMeshes.guardian(), "guardian/guardian")
        val ELDER_MODEL = Textured("elder_guardian", MonsterMeshes.guardian(2.35f), "guardian/guardian_elder")
        val GUARDIAN = Factory<Guardian>(Guardian.identifier, { listOf(GUARDIAN_MODEL) }) { r, e -> GuardianRenderer(r, e, GUARDIAN_MODEL) }
        val ELDER = Factory<ElderGuardian>(ElderGuardian.identifier, { listOf(ELDER_MODEL) }) { r, e -> GuardianRenderer(r, e, ELDER_MODEL) }
    }
}

/** Behaviors 72, 142 and 151: warden renderer with 5 emissive layers and 6 keyframe animations. */
class WardenRenderer(renderer: EntitiesRenderer, entity: Warden) : LivingModelRenderer<Warden>(renderer, entity) {
    private val pose = ModelPose(BASE.mesh)

    /** Behavior 151, driven by the warden's own trackers (entity/mob-client-ticks 26, entity/combat-visuals 30). */
    override fun submit(state: LivingRenderState, base: MMat4f) {
        pose.reset()
        MonsterAnimation.warden(pose, state.headYaw, state.headPitch, state.age, state.walkPosition, state.walkSpeed, entity.tendril(state.partial))
        MonsterKeyframes.WARDEN_EMERGE.apply(pose, entity.emerge, state.age)
        MonsterKeyframes.WARDEN_DIG.apply(pose, entity.digging, state.age)
        MonsterKeyframes.WARDEN_ROAR.apply(pose, entity.roar, state.age)
        MonsterKeyframes.WARDEN_SNIFF.apply(pose, entity.sniff, state.age)
        MonsterKeyframes.WARDEN_ATTACK.apply(pose, entity.attack, state.age)
        MonsterKeyframes.WARDEN_SONIC_BOOM.apply(pose, entity.sonicBoom, state.age)
        submitBase(BASE.name, BASE.mesh, pose, base)
        if (state.invisible) return
        for ((layer, alpha) in MonsterAnimation.wardenLayers(state.age, entity.tendril(state.partial), entity.heart(state.partial))) {
            if (alpha <= 0.00001f) continue
            val m = LAYERS.getValue(layer)
            submit(m.name, m.mesh, pose, base, ChatColors.WHITE.rgb(), translucent = true, alpha = alpha, overlay = layerOverlay, order = 1, emissive = true)
        }
    }

    companion object {
        val BASE = Textured("warden", MonsterMeshes.warden(), "warden/warden")
        val LAYERS = MonsterAnimation.WardenLayer.entries.associateWith {
            Textured("warden_${it.name.lowercase()}", MonsterMeshes.wardenLayer(*it.parts), it.texture)
        }
        val FACTORY = Factory<Warden>(Warden.identifier, { listOf(BASE) + LAYERS.values }) { r, e -> WardenRenderer(r, e) }
    }
}

/** Breeze renderer with base, eyes and wind models and 6 keyframe animations driven by the entity's trackers. */
class BreezeRenderer(renderer: EntitiesRenderer, entity: Breeze) : ModelEntityRenderer<Breeze>(renderer, entity) {
    override val hidesInvisible get() = false
    private val basePose = ModelPose(BASE.mesh)
    private val eyesPose = ModelPose(EYES.mesh)
    private val windPose = ModelPose(WIND.mesh)

    private fun animate(pose: ModelPose) {
        pose.reset()
        MonsterKeyframes.BREEZE_IDLE.apply(pose, entity.idle, age)
        MonsterKeyframes.BREEZE_SHOOT.apply(pose, entity.shoot, age)
        MonsterKeyframes.BREEZE_SLIDE.apply(pose, entity.slide, age)
        MonsterKeyframes.BREEZE_SLIDE_BACK.apply(pose, entity.slideBack, age)
        MonsterKeyframes.BREEZE_INHALE.apply(pose, entity.inhale, age)
        MonsterKeyframes.BREEZE_LONG_JUMP.apply(pose, entity.longJump, age)
    }

    override fun submit(base: MMat4f) {
        val matrix = MMat4f(base).apply {
            rotateYAssign(rad(180.0f - entity.renderInfo.rotation.yaw))
            scaleAssign(Vec3f(-1.0f, -1.0f, 1.0f))
            translateAssign(Vec3f(0.0f, -1.501f, 0.0f))
        }
        animate(basePose); animate(eyesPose); animate(windPose)
        if (!entity.isInvisible) submit(BASE.name, BASE.mesh, basePose, matrix, translucent = true)
        submit(EYES.name, EYES.mesh, eyesPose, matrix, translucent = true, order = 1, eyes = true)
        submit(WIND.name, WIND.mesh, windPose, matrix, translucent = true, scroll = ModelDrawFeature.offset(renderer.context, WIND, MonsterAnimation.breezeWindOffset(age), 0.0f), order = 1)
    }

    companion object {
        val BASE = Textured("breeze", MonsterMeshes.breezeBase(), "breeze/breeze")
        val EYES = Textured("breeze_eyes", MonsterMeshes.breezeEyes(), "breeze/breeze_eyes")
        val WIND = Textured("breeze_wind", MonsterMeshes.breezeWind(), "breeze/breeze_wind")
        val FACTORY = Factory<Breeze>(Breeze.identifier, { listOf(BASE, EYES, WIND) }) { r, e -> BreezeRenderer(r, e) }
    }
}

/** Creaking renderer with always-visible emissive eyes and 4 keyframe animations driven by the entity's trackers. */
class CreakingRenderer(renderer: EntitiesRenderer, entity: Creaking) : LivingModelRenderer<Creaking>(renderer, entity) {
    private val pose = ModelPose(BASE.mesh)

    /** While torn down the death time is 0 (the red overlay is the entity's). */
    override fun extract(state: LivingRenderState) {
        if (entity.isTearingDown) state.deathTime = 0.0f
    }

    override fun submit(state: LivingRenderState, base: MMat4f) {
        pose.reset()
        MonsterAnimation.head(pose, state.headYaw, state.headPitch)
        if (entity.canMove) MonsterKeyframes.CREAKING_WALK.walk(pose, state.walkPosition, state.walkSpeed, 1.0f, 1.0f)
        MonsterKeyframes.CREAKING_ATTACK.apply(pose, entity.attack, state.age)
        MonsterKeyframes.CREAKING_INVULNERABLE.apply(pose, entity.invulnerable, state.age)
        MonsterKeyframes.CREAKING_DEATH.apply(pose, entity.death, state.age)
        submitBase(BASE.name, BASE.mesh, pose, base)
        if (eyesGlow(entity.isActive, entity.isTearingDown, entity.eyesGlowing)) {
            submit(EYES.name, EYES.mesh, pose, base, ChatColors.WHITE.rgb(), translucent = true, overlay = layerOverlay, order = 1, eyes = true)
        }
    }

    companion object {
        val BASE = Textured("creaking", MonsterMeshes.creaking(), "creaking/creaking")
        val EYES = Textured("creaking_eyes", MonsterMeshes.creakingEyes(), "creaking/creaking_eyes")
        val FACTORY = Factory<Creaking>(Creaking.identifier, { listOf(BASE, EYES) }) { r, e -> CreakingRenderer(r, e) }

        fun eyesGlow(active: Boolean, tearingDown: Boolean, glowingEyesFlag: Boolean): Boolean =
            if (tearingDown) glowingEyesFlag else active
    }
}

/** Behavior 74: blaze renderer (block light 15, 12 rods). */
class BlazeRenderer(renderer: EntitiesRenderer, entity: Blaze) : LivingModelRenderer<Blaze>(renderer, entity) {
    private val pose = ModelPose(MODEL.mesh)

    override fun submit(state: LivingRenderState, base: MMat4f) {
        pose.reset()
        MonsterAnimation.blaze(pose, state.headYaw, state.headPitch, state.age)
        submitBase(MODEL.name, MODEL.mesh, pose, base)
    }

    companion object {
        val MODEL = Textured("blaze", MonsterMeshes.blaze(), "blaze/blaze")
        val FACTORY = Factory<Blaze>(Blaze.identifier, { listOf(MODEL) }) { r, e -> BlazeRenderer(r, e) }
    }
}

/** Behaviors 75 and 113: phantom renderer with size scale, lift/back offset, pitch and emissive eyes. */
class PhantomRenderer(renderer: EntitiesRenderer, entity: Phantom) : LivingModelRenderer<Phantom>(renderer, entity) {
    private val pose = ModelPose(BASE.mesh)

    override fun scale(matrix: MMat4f) {
        val s = 1.0f + 0.15f * entity.size
        matrix.scaleAssign(Vec3f(s, s, s))
        matrix.translateAssign(Vec3f(0.0f, 1.3125f, 0.1875f))
    }

    override fun rotations(matrix: MMat4f, placement: EntityRenderLogic.Placement) {
        super.rotations(matrix, placement)
        matrix.rotateXAssign(rad(state.headPitch))
    }

    override fun submit(state: LivingRenderState, base: MMat4f) {
        pose.reset()
        MonsterAnimation.phantom(pose, state.age)
        submitBase(BASE.name, BASE.mesh, pose, base)
        submit(EYES.name, EYES.mesh, pose, base, ChatColors.WHITE.rgb(), translucent = true, eyes = true)
    }

    companion object {
        val MESH = MonsterMeshes.phantom()
        val BASE = Textured("phantom", MESH, "phantom/phantom")
        val EYES = Textured("phantom", MESH, "phantom/phantom_eyes")
        val FACTORY = Factory<Phantom>(Phantom.identifier, { listOf(BASE, EYES) }) { r, e -> PhantomRenderer(r, e) }
    }
}

/** Behaviors 75 and 112: vex renderer (block light 15, translucent, charging texture). */
class VexRenderer(renderer: EntitiesRenderer, entity: Vex) : LivingModelRenderer<Vex>(renderer, entity) {
    private val pose = ModelPose(NORMAL.mesh)
    private val held = HeldItems.Layer(this)

    override fun submit(state: LivingRenderState, base: MMat4f) {
        pose.reset()
        val right = entity.equipment[EquipmentSlots.MAIN_HAND] != null
        val left = entity.equipment[EquipmentSlots.OFF_HAND] != null
        MonsterAnimation.vex(pose, state.headYaw, state.headPitch, state.age, entity.isAttacking, right, left)
        val model = if (entity.isAttacking) CHARGING else NORMAL
        submitBase(model.name, model.mesh, pose, base, translucent = true)
        held.submit(entity, state, base) { matrix, arm -> HeldItems.vex(matrix, pose, arm) }
    }

    companion object {
        val MESH = MonsterMeshes.vex()
        val NORMAL = Textured("vex", MESH, "illager/vex")
        val CHARGING = Textured("vex", MESH, "illager/vex_charging")
        val FACTORY = Factory<Vex>(Vex.identifier, { listOf(NORMAL, CHARGING) }) { r, e -> VexRenderer(r, e) }
    }
}

/** Behavior 80: ravager renderer. */
class RavagerRenderer(renderer: EntitiesRenderer, entity: Ravager) : LivingModelRenderer<Ravager>(renderer, entity) {
    private val pose = ModelPose(MODEL.mesh)

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val attack = if (entity.attackTicks > 0) entity.attackTicks - state.partial else 0.0f
        val stunned = if (entity.stunned > 0) entity.stunned - state.partial else 0.0f
        val roar = if (entity.roarTicks > 0) (20 - entity.roarTicks + state.partial) / 20.0f else 0.0f
        pose.reset()
        MonsterAnimation.ravager(pose, state.headYaw, state.headPitch, state.walkPosition, state.walkSpeed, attack, stunned, roar)
        submitBase(MODEL.name, MODEL.mesh, pose, base)
    }

    companion object {
        val MODEL = Textured("ravager", MonsterMeshes.ravager(), "illager/ravager")
        val FACTORY = Factory<Ravager>(Ravager.identifier, { listOf(MODEL) }) { r, e -> RavagerRenderer(r, e) }
    }
}

/** Behavior 84: shulker renderer with 16 dye colours and attach face rotation. */
class ShulkerRenderer(renderer: EntitiesRenderer, entity: Shulker) : LivingModelRenderer<Shulker>(renderer, entity) {
    private val pose = ModelPose(UNCOLORED.mesh)

    override val renderOffset: Vec3f get() = entity.renderOffset(entity.renderInfo.partial)?.let { Vec3f(it.x.toFloat(), it.y.toFloat(), it.z.toFloat()) } ?: Vec3f.EMPTY

    override fun updateMatrix(delta: Duration) {
        super.updateMatrix(delta)
        matrix.translateAssign(renderOffset)
    }

    override fun rotations(matrix: MMat4f, placement: EntityRenderLogic.Placement) {
        super.rotations(matrix, placement.copy(bodyRotation = placement.bodyRotation + 180.0f))
        matrix.translateAssign(Vec3f(0.0f, 0.5f, 0.0f))
        attachRotation(matrix, entity.attachmentFace)
        matrix.translateAssign(Vec3f(0.0f, -0.5f, 0.0f))
    }

    override fun submit(state: LivingRenderState, base: MMat4f) {
        pose.reset()
        val headYaw = entity.physics.headYaw - 180.0f - entity.bodyYaw
        val peek = lerp(state.partial, entity.oldPeekAmount, entity.peekAmount)
        MonsterAnimation.shulker(pose, peek, state.age, headYaw, state.headPitch)
        val model = colorModel(entity)
        submitBase(model.name, model.mesh, pose, layer(base, EntityRenderLogic.Z_OFFSET))
    }

    /** The span from the render start to the current block, both bottom centres lifted by half the type height and grown by half the type size. */
    override fun attachedBox(): AABB? {
        val start = entity.renderStart ?: return null
        val current = entity.physics.positionInfo.position
        val width = entity.type.width * 0.5
        val height = entity.type.height * 0.5
        return AABB(
            min(start.x, current.x) + 0.5 - width, min(start.y, current.y).toDouble(), min(start.z, current.z) + 0.5 - width,
            max(start.x, current.x) + 0.5 + width, max(start.y, current.y) + 2.0 * height, max(start.z, current.z) + 0.5 + width,
        )
    }

    companion object {
        private const val PI_F = PI.toFloat()
        private const val HALF_PI = (PI / 2.0).toFloat()
        val MESH = MonsterMeshes.shulker()
        val UNCOLORED = Textured("shulker", MESH, "shulker/shulker")
        val COLORED = DyeColors.VALUES.associateWith { Textured("shulker", MESH, "shulker/shulker_${it.name.lowercase()}") }
        val FACTORY = Factory<Shulker>(Shulker.identifier, { listOf(UNCOLORED) + COLORED.values }) { r, e -> ShulkerRenderer(r, e) }

        fun attachRotation(matrix: MMat4f, attachFace: Directions) {
            when (attachFace) {
                Directions.UP -> matrix.rotateXAssign(PI_F) // opposite is DOWN
                Directions.DOWN -> Unit // opposite is UP
                Directions.SOUTH -> { matrix.rotateXAssign(HALF_PI); matrix.rotateZAssign(PI_F) } // opposite is NORTH
                Directions.NORTH -> matrix.rotateXAssign(HALF_PI) // opposite is SOUTH
                Directions.EAST -> { matrix.rotateXAssign(HALF_PI); matrix.rotateZAssign(HALF_PI) } // opposite is WEST
                Directions.WEST -> { matrix.rotateXAssign(HALF_PI); matrix.rotateZAssign(-HALF_PI) } // opposite is EAST
            }
        }

        private fun colorModel(entity: Shulker) = entity.dyeColor?.let { COLORED[it] } ?: UNCOLORED
    }
}
