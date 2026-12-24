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

package org.libreblock.gui.rendering.entities.renderer.living.quadruped

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import java.util.IdentityHashMap
import kotlin.math.PI
import kotlin.math.floor
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.animal.Chicken
import org.libreblock.data.entities.entities.animal.Cow
import org.libreblock.data.entities.entities.animal.Mooshroom
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.entities.entities.animal.Sheep
import org.libreblock.data.registries.entities.variants.AbstractEntityVariant
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.feature.block.flashing.FlashingBlockFeature
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Factory
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.model.code.ModelDrawFeature
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.model.code.cos
import org.libreblock.gui.rendering.entities.model.code.sin
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.HeldItems
import org.libreblock.gui.rendering.entities.renderer.living.mount.MountEquipment
import org.libreblock.gui.rendering.entities.renderer.living.mount.MountEquipment.submit
import org.libreblock.gui.rendering.models.loader.ModelLoader

/** An adult and a baby textured model; poses are kept per mesh. */
class AgedSkin(val adult: Textured, val baby: Textured) {
    val models get() = listOf(adult, baby)

    operator fun get(baby: Boolean) = if (baby) this.baby else adult

    companion object {
        /** The skin of a synced variant: [adult] and [baby] meshes textured by its asset ids; null without an asset id. */
        fun <V : Any> variants(variants: (Registries) -> Iterable<V>, build: (V) -> AgedSkin?) = VariantSkins(variants, AgedSkin::models, build)

        fun of(model: String, adult: BlockEntityModel, baby: BlockEntityModel, variant: AbstractEntityVariant): AgedSkin? {
            val asset = variant.asset ?: return null
            return AgedSkin(Textured.asset(model, adult, asset), Textured.asset("baby_$model", baby, variant.babyAsset ?: asset))
        }
    }
}

/** The wild, tame and angry skins of a wolf variant. */
class WolfSkins(private val skins: List<AgedSkin>) {
    val models get() = skins.flatMap { it.models }

    operator fun get(index: Int) = skins[index]
}

/** Skins of the synced variants of one registry, registered for every variant known when the models load or the registry changes. */
class VariantSkins<V : Any, S : Any>(private val variants: (Registries) -> Iterable<V>, private val models: (S) -> List<Textured>, private val build: (V) -> S?) {
    // Registry entries compare by name, which may refer to a different asset in another session.
    private val skins = IdentityHashMap<V, S?>()

    operator fun get(variant: V?): S? = variant?.let { synchronized(skins) { skins.getOrPut(it) { build(it) } } }

    fun register(loader: ModelLoader) = loader.synced.register { registries ->
        synchronized(skins) { skins.clear() }
        variants(registries).mapNotNull { this[it] }.flatMap(models).associate { it.name to it.build() }
    }
}

/** Poses kept per mesh instance, so textures sharing a mesh share a pose; [get] returns it reset to rest. */
class PoseCache {
    private val poses = IdentityHashMap<BlockEntityModel, ModelPose>()

    operator fun get(model: Textured): ModelPose = poses.getOrPut(model.mesh) { ModelPose(model.mesh) }.apply { reset() }
}

/** Behaviors 59 to 61, 130 and 131: cow, mooshroom and pig with the standard quadruped animation. */
class FarmAnimalRenderer<E : LivingEntity>(renderer: EntitiesRenderer, entity: E, private val skin: (E) -> AgedSkin?) : QuadrupedRenderer<E>(renderer, entity) {
    override val showsName get() = skin(entity) != null
    private val poses = PoseCache()

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val model = skin(entity)?.get(state.baby) ?: return
        val pose = poses[model]
        QuadrupedAnimation.animate(pose, state.headYaw, state.headPitch, state.walkPosition, state.walkSpeed)
        submitBase(model.name, model.mesh, pose, base)
        if (entity is Pig && !state.baby) for (draw in MountEquipment.draws(entity.equipment[EquipmentSlots.SADDLE], FarmSkins.PIG_SADDLE, entity.session.registries, start = 0)) submit(draw, FarmSkins.PIG_SADDLE.mesh, pose, base)
    }
}

/** Behavior 60: the mooshroom with its mushroom layer, three mushroom block models for an adult that is not invisible. */
class MooshroomRenderer(renderer: EntitiesRenderer, entity: Mooshroom) : QuadrupedRenderer<Mooshroom>(renderer, entity) {
    private val poses = PoseCache()
    private val mushrooms = List(3) { FlashingBlockFeature(this, null).register() }

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val model = FarmSkins.MOOSHROOM[entity.variant]?.get(state.baby) ?: return
        val pose = poses[model]
        QuadrupedAnimation.animate(pose, state.headYaw, state.headPitch, state.walkPosition, state.walkSpeed)
        submitBase(model.name, model.mesh, pose, base)
        val outlineOnly = state.invisible && state.glowing
        val block = if (state.baby || (state.invisible && !state.glowing)) null else entity.session.registries.block[if (entity.variant == Mooshroom.MooshroomVariants.BROWN) BROWN else RED]?.states?.default
        val overlay = layerOverlay
        for (mushroom in mushrooms) {
            mushroom.state = block
            mushroom.outlineOnly = outlineOnly
            mushroom.overlay(overlay)
        }
        if (block == null) return
        mushrooms[0].transform = MooshroomTransforms.first(MMat4f(base))
        mushrooms[1].transform = MooshroomTransforms.second(MMat4f(base))
        mushrooms[2].transform = MooshroomTransforms.third(MMat4f(base).apply { HeldItems.chain(this, pose, "head") })
    }

    private companion object {
        val RED = minecraft("red_mushroom")
        val BROWN = minecraft("brown_mushroom")
    }
}

/** Behavior 60: mooshroom mushroom transforms (body first, body second, head third). */
object MooshroomTransforms {
    private const val DEG = (PI / 180.0).toFloat()

    fun first(matrix: MMat4f = MMat4f()): MMat4f = matrix.apply {
        translateAssign(Vec3f(0.2f, -0.35f, 0.5f))
        rotateYAssign(-48.0f * DEG)
        scaleAssign(Vec3f(-1.0f, -1.0f, 1.0f))
        translateAssign(Vec3f(-0.5f, -0.5f, -0.5f))
    }

    fun second(matrix: MMat4f = MMat4f()): MMat4f = matrix.apply {
        translateAssign(Vec3f(0.2f, -0.35f, 0.5f))
        rotateYAssign(42.0f * DEG)
        translateAssign(Vec3f(0.1f, 0.0f, -0.6f))
        rotateYAssign(-48.0f * DEG)
        scaleAssign(Vec3f(-1.0f, -1.0f, 1.0f))
        translateAssign(Vec3f(-0.5f, -0.5f, -0.5f))
    }

    fun third(matrix: MMat4f = MMat4f()): MMat4f = matrix.apply {
        translateAssign(Vec3f(0.0f, -0.7f, -0.2f))
        rotateYAssign(-78.0f * DEG)
        scaleAssign(Vec3f(-1.0f, -1.0f, 1.0f))
        translateAssign(Vec3f(-0.5f, -0.5f, -0.5f))
    }
}

/** Behaviors 62 and 132: the sheep with its undercoat and wool layers. */
class SheepRenderer(renderer: EntitiesRenderer, entity: Sheep) : QuadrupedRenderer<Sheep>(renderer, entity) {
    private val poses = PoseCache()

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val model = SHEEP[state.baby]
        val pose = poses[model]
        QuadrupedAnimation.animate(pose, state.headYaw, state.headPitch, state.walkPosition, state.walkSpeed)
        pose["head"].y += entity.headEatPosition(state.partial) * 9.0f * state.ageScale
        pose["head"].pitch = entity.headEatAngle(state.partial)
        submitBase(model.name, model.mesh, pose, base)
        if (state.invisible) {
            if (state.glowing && !entity.isSheared) {
                val wool = WOOL[state.baby]
                submit(wool.name, wool.mesh, pose, base, ChatColors.BLACK.rgb(), overlay = layerOverlay, mode = ModelDrawFeature.Mode.OUTLINE, order = if (state.baby) 1 else 0)
            }
            return
        }
        val jeb = entity.customName?.message == SheepWool.JEB
        val tint = if (jeb) SheepWool.jebTint(state.age) else SheepWool.woolTint(entity.woolDye)
        if (SheepWool.undercoat(state.baby, jeb, entity.woolDye)) submit(UNDERCOAT.name, UNDERCOAT.mesh, pose, base, tint, overlay = layerOverlay, order = 1)
        if (!SheepWool.wool(entity.isSheared)) return
        val wool = WOOL[state.baby]
        submit(wool.name, wool.mesh, pose, base, tint, overlay = layerOverlay, order = if (state.baby) 1 else 0)
    }

    companion object {
        private val ADULT = FarmMeshes.sheep()
        private val BABY = FarmMeshes.babySheep()
        val SHEEP = AgedSkin(Textured("sheep", ADULT, "sheep/sheep"), Textured("baby_sheep", BABY, "sheep/sheep_baby"))
        val WOOL = AgedSkin(Textured("sheep_fur", FarmMeshes.sheepFur(), "sheep/sheep_wool"), Textured("baby_sheep", BABY, "sheep/sheep_wool_baby"))
        val UNDERCOAT = Textured("sheep", ADULT, "sheep/sheep_wool_undercoat")
    }
}

/** Behavior 62: wool tints and the wool and undercoat layer gates. */
object SheepWool {
    const val JEB = "jeb_"
    val WHITE = RGBColor(0xE6E6E6)

    /** The texture tint with each channel times 0.75 and floored; white gives 0xE6E6E6. */
    fun woolTint(dye: DyeColors): RGBColor {
        if (dye == DyeColors.WHITE) return WHITE
        val rgb = dye.rgb
        return RGBColor((rgb.red * 0.75f).toInt(), (rgb.green * 0.75f).toInt(), (rgb.blue * 0.75f).toInt())
    }

    /** The jeb_ blend from dye k mod 16 to dye (k + 1) mod 16 with k = floor(n / 25), n = floor(age). */
    fun jebTint(age: Float): RGBColor {
        val n = floor(age).toInt()
        val k = n / 25
        val t = (n % 25 + (age - floor(age))) / 25.0f
        val dyes = DyeColors.VALUES
        val a = woolTint(dyes[k % dyes.size])
        val b = woolTint(dyes[(k + 1) % dyes.size])
        fun channel(x: Int, y: Int) = x + floor(t * (y - x)).toInt()
        return RGBColor(channel(a.red, b.red), channel(a.green, b.green), channel(a.blue, b.blue))
    }

    fun undercoat(baby: Boolean, jeb: Boolean, dye: DyeColors) = !baby && (jeb || dye != DyeColors.WHITE)

    fun wool(sheared: Boolean) = !sheared
}

/** Behaviors 63 and 133: the chicken. */
class ChickenRenderer(renderer: EntitiesRenderer, entity: Chicken) : QuadrupedRenderer<Chicken>(renderer, entity) {
    override val showsName get() = FarmSkins.chicken(entity) != null
    private val poses = PoseCache()

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val model = FarmSkins.chicken(entity)?.get(state.baby) ?: return
        val pose = poses[model]
        ChickenAnimation.animate(pose, state.baby, state.headYaw, state.headPitch, state.walkPosition, state.walkSpeed, entity.flap.flapAt(state.partial), entity.flap.speedAt(state.partial))
        submitBase(model.name, model.mesh, pose, base)
    }
}

/** Behavior 63: the chicken animation. */
object ChickenAnimation {

    fun animate(pose: ModelPose, baby: Boolean, headYaw: Float, headPitch: Float, position: Float, speed: Float, flap: Float, flapSpeed: Float) {
        if (!baby) QuadrupedAnimation.head(pose, headYaw, headPitch)
        pose["right_leg"].pitch = cos(position * QuadrupedAnimation.RATE) * QuadrupedAnimation.AMPLITUDE * speed
        pose["left_leg"].pitch = cos(position * QuadrupedAnimation.RATE + QuadrupedAnimation.PI_F) * QuadrupedAnimation.AMPLITUDE * speed
        val angle = (sin(flap) + 1.0f) * flapSpeed
        pose["right_wing"].roll = angle
        pose["left_wing"].roll = -angle
    }
}

/** Textures and meshes of the cow, mooshroom, pig and chicken families. */
object FarmSkins {
    private val COW = FarmMeshes.cow()
    private val BABY_COW = FarmMeshes.babyCow()
    private val PIG = FarmMeshes.pig()
    private val BABY_PIG = FarmMeshes.babyPig()
    private val CHICKEN = FarmMeshes.chicken()
    private val BABY_CHICKEN = FarmMeshes.babyChicken()

    private val COWS = FarmMeshes.CowType.entries.associate { it.name.lowercase() to FarmMeshes.cow(it) }
    private val COLD_PIG = FarmMeshes.pig(cold = true)
    private val COLD_CHICKEN = FarmMeshes.chicken(cold = true)

    /** Skins by synced variant (data/synced-registries 5.7): the model type selects the adult mesh, babies use the normal baby mesh. */
    val COW_SKINS = AgedSkin.variants({ it.cowVariants }) { AgedSkin.of("cow_${it.model}", COWS[it.model] ?: COW, BABY_COW, it) }
    val PIG_SKINS = AgedSkin.variants({ it.pigVariants }) { AgedSkin.of("pig_${it.model}", if (it.model == "cold") COLD_PIG else PIG, BABY_PIG, it) }
    val PIG_SADDLE = MountEquipment.Use("pig_saddle", "pig_saddle", FarmMeshes.pig(g = 0.5f))
    val CHICKEN_SKINS = AgedSkin.variants({ it.chickenVariants }) { AgedSkin.of("chicken_${it.model}", if (it.model == "cold") COLD_CHICKEN else CHICKEN, BABY_CHICKEN, it) }
    val MOOSHROOM = Mooshroom.MooshroomVariants.VALUES.associateWith {
        val name = it.name.lowercase()
        AgedSkin(Textured("cow", COW, "cow/mooshroom_$name"), Textured("baby_cow", BABY_COW, "cow/mooshroom_${name}_baby"))
    }

    fun cow(entity: Cow): AgedSkin? = COW_SKINS[entity.cowVariant]

    fun pig(entity: Pig): AgedSkin? = PIG_SKINS[entity.variant]

    fun chicken(entity: Chicken): AgedSkin? = CHICKEN_SKINS[entity.variant]

    val COW_FACTORY = Factory<Cow>(Cow.identifier, extra = COW_SKINS::register) { renderer, entity -> FarmAnimalRenderer(renderer, entity) { cow(it) } }
    val MOOSHROOM_FACTORY = Factory<Mooshroom>(Mooshroom.identifier, { MOOSHROOM.values.flatMap { it.models } }) { renderer, entity -> MooshroomRenderer(renderer, entity) }
    val PIG_FACTORY = Factory<Pig>(Pig.identifier, extra = { PIG_SKINS.register(it); MountEquipment.register(it, listOf(PIG_SADDLE)) }) { renderer, entity -> FarmAnimalRenderer(renderer, entity) { pig(it) } }
    val SHEEP_FACTORY = Factory<Sheep>(Sheep.identifier, { SheepRenderer.SHEEP.models + SheepRenderer.WOOL.models + SheepRenderer.UNDERCOAT }) { renderer, entity -> SheepRenderer(renderer, entity) }
    val CHICKEN_FACTORY = Factory<Chicken>(Chicken.identifier, extra = CHICKEN_SKINS::register) { renderer, entity -> ChickenRenderer(renderer, entity) }
}
