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

package org.libreblock.gui.rendering.entities.renderer.living.humanoid

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.block.BlockEntityTypes
import org.libreblock.data.entities.block.skull.SkullBlockEntity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModelRegistry
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModels
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.renderer.skull.ProfileSkins
import org.libreblock.gui.rendering.entities.feature.item.ItemFeature
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The worn head layer. */
object WornHead {
    private const val PI_F = PI.toFloat()
    private val PROFILE = minecraft("profile")

    /** Head offset [y], skull offset [k] (blocks), horizontal and vertical scales, and the model's head layer scale for a baby. */
    class Transform(val y: Float = 0.0f, val k: Float = 0.0f, val h: Float = 1.0f, val v: Float = 1.0f, val babyScale: Float = 1.0f)

    val DEFAULT = Transform()
    val ZOMBIE = Transform(babyScale = 0.75f)
    val VILLAGER = Transform(-0.1171875f, -0.07421875f, babyScale = 0.85f)
    val PIGLIN = Transform(h = 1.0019531f, babyScale = 0.9f)
    val SULFUR_CUBE = Transform(k = 0.625f, h = 0.84210527f, v = 0.84210527f)

    class Skull(val kind: String, val profile: Any?)

    /** The skull kind of a skull block or item path (block-entity-models behaviors 38 to 41). */
    fun kind(path: String) = when {
        path.startsWith("wither_skeleton") -> "wither_skeleton"
        path.startsWith("skeleton") -> "skeleton"
        path.startsWith("creeper") -> "creeper"
        path.startsWith("dragon") -> "dragon"
        path.startsWith("piglin") -> "piglin"
        path.startsWith("zombie") -> "zombie"
        else -> "player"
    }

    /** A block item shares its block's identifier, so the item names a skull block when that block's entity is a skull. */
    fun skull(stack: ItemStack?): Skull? {
        val item = stack?.item ?: return null
        if (BlockEntityTypes.typeOf(item.identifier) != SkullBlockEntity) return null
        return Skull(kind(item.identifier.path), stack.components[PROFILE])
    }

    /** The head item drawn as an item: neither a skull nor drawn by the humanoid armor layer in the head slot. */
    fun item(stack: ItemStack?) = stack?.takeIf { skull(it) == null && HumanoidArmor.asset(it, EquipmentSlots.HEAD) == null }

    /** Scale (h, v, h), the part transforms from the model root to the head, then the head layer scale. */
    fun headTransform(matrix: MMat4f, pose: ModelPose, transform: Transform, baby: Boolean, head: String = "head") {
        matrix.scaleAssign(Vec3f(transform.h, transform.v, transform.h))
        HeldItems.chain(matrix, pose, head)
        val scale = if (baby) transform.babyScale else 1.0f
        if (scale != 1.0f) matrix.scaleAssign(Vec3f(scale))
    }

    fun skullTransform(matrix: MMat4f, k: Float) {
        matrix.translateAssign(Vec3f(0.0f, k, 0.0f))
        matrix.scaleAssign(Vec3f(1.1875f))
    }

    fun itemTransform(matrix: MMat4f, y: Float) {
        matrix.translateAssign(Vec3f(0.0f, -0.25f + y, 0.0f))
        matrix.rotateYAssign(PI_F)
        matrix.scaleAssign(Vec3f(0.625f, -0.625f, -0.625f))
    }

    fun definition(kind: String) = when (kind) {
        "dragon" -> BlockEntityModels.DRAGON_HEAD
        "piglin" -> BlockEntityModels.PIGLIN_HEAD
        "zombie", "player" -> BlockEntityModels.HUMANOID_HEAD
        else -> BlockEntityModels.SKULL
    }

    private fun skinIndex(skull: Skull) = if (skull.profile != null) BlockEntityRenderLogic.profileSkinIndex(skull.profile) else BlockEntityRenderLogic.DEFAULT_SKIN

    fun name(skull: Skull) = if (skull.kind == "player") BlockEntityModelRegistry.playerHead(skinIndex(skull)) else BlockEntityModelRegistry.skull(skull.kind)

    /** A player head with a profile draws its loaded skin or texture override over the profile's default skin the model is built with. */
    fun profileSkin(context: RenderContext, skull: Skull) = profileSkin(skull, { ProfileSkins.resolve(context, it) }) { index ->
        context.textures.static[minecraft(BlockEntityModelRegistry.playerHeadTexture(index)).texture()]?.takeIf { it.uploaded }
    }

    /**
     * The texture override of a player head with a profile: [resolve] gives the profile's skin or texture override, [default] the uploaded
     * default skin of a skin index. Null, keeping the default skin, for other skulls, while the skin is not loaded and without the default skin.
     */
    fun profileSkin(skull: Skull, resolve: (Any) -> DynamicTexture?, default: (Int) -> ShaderTexture?): SkeletalInstance.TextureOverride? {
        if (skull.kind != "player" || skull.profile == null) return null
        val skin = resolve(skull.profile)?.takeIf { it.state == DynamicTextureState.LOADED } ?: return null
        return skinOverride(skin, default(skinIndex(skull)) ?: return null)
    }

    /** [skin] in place of the [default] skin texture, mapping the model's texture coordinates into it. */
    fun skinOverride(skin: ShaderTexture, default: ShaderTexture): SkeletalInstance.TextureOverride {
        val end = skin.transformUV(Vec2f(1.0f, 1.0f))
        val from = default.transformUV(Vec2f(1.0f, 1.0f))
        return SkeletalInstance.TextureOverride(skin, Vec2f(end.x / from.x, end.y / from.y))
    }

    /** Dragon jaw and piglin ears at animation value [animation] (block-entity-models behaviors 39 and 40). */
    fun animate(pose: ModelPose, kind: String, animation: Float) {
        pose.reset()
        when (kind) {
            "dragon" -> pose["jaw"].pitch = 0.2f * (sin(0.2f * PI_F * animation) + 1.0f)
            "piglin" -> {
                pose["left_ear"].roll = -0.2f * (cos(0.24f * PI_F * animation) + 2.5f)
                pose["right_ear"].roll = 0.2f * (cos(0.2f * PI_F * animation) + 2.5f)
            }
        }
    }

    /** One renderer's worn head layer. */
    class Layer(private val renderer: LivingModelRenderer<*>, private val transform: Transform = DEFAULT) {
        private val feature = ItemFeature(renderer, null, DisplayPositions.HEAD, many = false).also { renderer.features += it }
        private val poses = HashMap<String, ModelPose>()

        fun hide() {
            feature.stack = null
        }

        /** Draws the worn head on the head of [pose]; [animation] is the skull animation value (walk position). */
        fun submit(base: MMat4f, pose: ModelPose, baby: Boolean, animation: Float) {
            val stack = renderer.entity.equipment[EquipmentSlots.HEAD]
            val skull = skull(stack)
            val item = item(stack)
            feature.stack = item
            if (skull == null && item == null) return
            val head = MMat4f(base).apply { headTransform(this, pose, transform, baby) }
            if (item != null) feature.transform = MMat4f(head).apply { itemTransform(this, transform.y) }
            if (skull == null) return
            val definition = definition(skull.kind)
            val skullPose = poses.getOrPut(skull.kind) { ModelPose(definition) }
            animate(skullPose, skull.kind, animation)
            val matrix = MMat4f(head).apply { skullTransform(this, transform.k) }
            renderer.submit(name(skull), definition, skullPose, matrix, ChatColors.WHITE.rgb(), translucent = skull.kind == "player" && skull.profile != null, texture = profileSkin(renderer.renderer.context, skull))
        }
    }
}
