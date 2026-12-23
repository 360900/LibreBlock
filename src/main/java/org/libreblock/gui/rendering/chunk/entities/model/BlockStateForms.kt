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
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.time.DateUtil
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.predicates.AdventurePredicates
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.BlockProperties.getFacingOrNull
import org.libreblock.data.registries.blocks.properties.ChestTypes
import org.libreblock.gui.rendering.chunk.entities.renderer.golem.CopperGolemStatueRenderer
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.block.BlockItem
import org.libreblock.data.registries.item.items.block.legacy.PixLyzerBlockItem
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.chunk.mesher.TerrainSeeds
import org.libreblock.gui.rendering.particle.ParticleLight
import org.libreblock.gui.rendering.system.base.texture.array.StaticTextureArray
import org.libreblock.input.interaction.InteractionComponents
import java.util.Random

/** The code-built special models of block states drawn without a placed block entity, with their per-state transforms. */
object BlockStateForms {
    private val SKULLS = setOf("skeleton", "wither_skeleton", "zombie", "creeper", "dragon", "piglin", "player")
    private val COPPER = listOf("oxidized", "weathered", "exposed")

    data class Form(val model: SpecialModel, val matrix: Mat4f)

    const val MODEL_SEED = 42

    fun itemState(stack: ItemStack, registries: Registries?): BlockState? = when (val item = stack.item) {
        is BlockItem<*> -> item.block
        is PixLyzerBlockItem -> item.block
        else -> null
    }?.states?.default?.let { AdventurePredicates.applyStateOverrides(it, InteractionComponents[stack, InteractionComponents.BLOCK_STATE, registries]) }

    /** The block model resolver's random source: the position seed for moving blocks, else the fixed block-state seed 42. */
    fun modelRandom(state: BlockState, seedPosition: BlockPosition?): Random {
        val seed = seedPosition?.let { TerrainSeeds.seedPosition(state, it).hash } ?: MODEL_SEED
        return Random(seed.toLong())
    }

    /** Whether [state] is a mob skull or head; skull overlay and render type rules follow its block-state form. */
    fun skull(state: BlockState): Boolean {
        val path = state.block.identifier.path
        val kind = path.removeSuffix("_wall_skull").removeSuffix("_wall_head").removeSuffix("_skull").removeSuffix("_head")
        return kind != path && kind in SKULLS
    }

    /** The overlay a block-state form draws with: skulls and heads always use the no-overlay value. */
    fun overlay(state: BlockState?, supplied: Int) = if (state != null && skull(state)) BlockEntityRenderLogic.NO_OVERLAY else supplied

    /** Mob skull and head forms use entity cutout with Z offset; player head forms are translucent without it. */
    fun zOffset(state: BlockState) = skull(state) && !state.block.identifier.path.startsWith("player_")

    /** Whether the special form of [state] draws in a translucent render type: only the player head. */
    fun translucent(state: BlockState) = state.block.identifier.path.startsWith("player_") && skull(state)

    /** The face culling of the state's special [form], or null for states without one. */
    fun culled(state: BlockState, form: Form? = form(state)): Boolean? {
        form?.let { return it.model.culled }
        val identifier = state.block.identifier
        if (identifier.namespace != Namespaces.MINECRAFT) return null
        return when (identifier.path) {
            "end_portal" -> true
            "end_gateway" -> false
            else -> null
        }
    }

    /** Draws the special model of [state] after its block model, in block space; no-op for states without one. */
    fun render(textures: StaticTextureArray, state: BlockState, consumer: BlockVertexConsumer) {
        val form = form(state) ?: return
        form.model.emit(textures, form.matrix, consumer)
    }

    fun form(state: BlockState, christmas: Boolean = DateUtil.christmas): Form? {
        val identifier = state.block.identifier
        if (identifier.namespace != Namespaces.MINECRAFT) return null
        val path = identifier.path
        skull(state, path)?.let { return it }
        return when {
            path.endsWith("_banner") -> banner(state, path)
            path == "shulker_box" || path.endsWith("_shulker_box") -> shulker(state, path)
            path == "chest" || path == "trapped_chest" || path == "ender_chest" || path.endsWith("copper_chest") -> chest(state, chestMaterial(path, christmas))
            path.endsWith("copper_golem_statue") -> golem(state, path)
            path == "decorated_pot" -> Form(SpecialModel.Pot(), MMat4f().apply {
                translateAssign(Vec3f(0.5f))
                rotateYAssign(BlockEntityRenderLogic.potFacingAngle(state.facing()))
                translateAssign(Vec3f(-0.5f))
            }.unsafe)

            path == "bell" -> Form(SpecialModel.Bell, MMat4f().unsafe)
            path == "conduit" -> Form(SpecialModel.Conduit, MMat4f().apply { translateAssign(Vec3f(0.5f)) }.unsafe)
            path == "enchanting_table" -> Form(SpecialModel.Book(0.0f, 0.0f, 0.0f), enchantingTableMatrix())
            else -> null
        }
    }

    /** Whether the form of [state] follows the current date: the chest and trapped chest Christmas sprites. */
    fun dated(state: BlockState) = state.block.identifier.namespace == Namespaces.MINECRAFT && state.block.identifier.path.let { it == "chest" || it == "trapped_chest" }

    /** The end portal transform: Y translated by 0.375 and scaled by 0.375. */
    val END_PORTAL: Mat4f = MMat4f().apply {
        translateAssign(Vec3f(0.0f, 0.375f, 0.0f))
        scaleAssign(Vec3f(1.0f, 0.375f, 1.0f))
    }.unsafe

    /** The transform of the all-faces end cube an end portal or end gateway state draws, or null for other states. */
    fun endCube(state: BlockState): Mat4f? {
        if (state.block.identifier.namespace != Namespaces.MINECRAFT) return null
        return when (state.block.identifier.path) {
            "end_portal" -> END_PORTAL
            "end_gateway" -> MMat4f().unsafe
            else -> null
        }
    }

    /** The drawing entity's light combined with the model's own block light (full bright when emissive, else the state's light emission, sky 0), channel by channel. */
    fun light(entity: LightLevel, state: BlockState?): LightLevel {
        if (ParticleLight.emissive(state)) return LightLevel.MAX
        return entity.max(LightLevel(state?.luminance ?: 0, 0))
    }

    fun enchantingTableMatrix(): Mat4f = MMat4f().apply {
        translateAssign(Vec3f(0.5f, 0.8125f, 0.5f))
        rotateZAssign(Math.toRadians(180.0).toFloat())
        rotateXAssign(Math.toRadians(90.0).toFloat())
    }.unsafe

    private fun skull(state: BlockState, path: String): Form? {
        val wall = path.endsWith("_wall_skull") || path.endsWith("_wall_head")
        val kind = path.removeSuffix("_wall_skull").removeSuffix("_wall_head").removeSuffix("_skull").removeSuffix("_head")
        if (kind == path || kind !in SKULLS) return null
        val matrix = MMat4f()
        if (wall) {
            val facing = state.facing()
            val step = facing.vectorf
            matrix.translateAssign(Vec3f(0.5f - 0.25f * step.x, 0.25f, 0.5f - 0.25f * step.z))
            matrix.rotateYAssign(Math.toRadians(-BlockEntityRenderLogic.chestFacingY(facing.inverted).toDouble()).toFloat())
        } else {
            matrix.translateAssign(Vec3f(0.5f, 0.0f, 0.5f))
            matrix.rotateYAssign(-BlockEntityRenderLogic.skullGroundAngle(state.getOrNull(BlockProperties.ROTATION) ?: 0))
        }
        matrix.scaleAssign(-1.0f, -1.0f, 1.0f)
        val model = if (kind == "player") SpecialModel.PlayerHead(ResourceLocation.of(BlockEntityRenderLogic.skullTexture("player"))) else SpecialModel.Head(kind)
        return Form(model, matrix.unsafe)
    }

    private fun banner(state: BlockState, path: String): Form? {
        val wall = path.endsWith("_wall_banner")
        val color = BlockEntityRenderLogic.bannerColor(path) ?: return null
        val angle = if (wall) BlockEntityRenderLogic.bannerWallAngle(state.facing()) else BlockEntityRenderLogic.bannerAngle(state.getOrNull(BlockProperties.ROTATION) ?: 0)
        val matrix = MMat4f().apply {
            translateAssign(Vec3f(0.5f, 0.0f, 0.5f))
            rotateYAssign(-angle)
            scaleAssign(0.6666667f, -0.6666667f, -0.6666667f)
        }
        return Form(SpecialModel.Banner(wall, color), matrix.unsafe)
    }

    private fun shulker(state: BlockState, path: String): Form? {
        val color = if (path == "shulker_box") null else DyeColors.NAME_MAP[path.removeSuffix("_shulker_box")] ?: return null
        val orientation = BlockEntityRenderLogic.shulkerFacing(state.getOrNull(BlockProperties.FACING) ?: Directions.UP)
        val matrix = MMat4f().apply {
            translateAssign(Vec3f(0.5f))
            scaleAssign(0.9995f)
            rotateXAssign(orientation.x)
            rotateYAssign(orientation.y)
            rotateZAssign(orientation.z)
            scaleAssign(1.0f, -1.0f, -1.0f)
            translateAssign(Vec3f(0.0f, -1.0f, 0.0f))
        }
        return Form(SpecialModel.Shulker(BlockEntityRenderLogic.shulkerSprite(color)), matrix.unsafe)
    }

    /** The sprite set of a chest block; only the chest and trapped chest have the Christmas variant, checked on every call. */
    fun chestMaterial(path: String, christmas: Boolean) = when {
        path == "ender_chest" -> BlockEntityRenderLogic.ChestMaterial.ENDER
        path.endsWith("copper_chest") -> BlockEntityRenderLogic.chestMaterial(oxidation(path) ?: "unaffected", false, false, false)
        else -> BlockEntityRenderLogic.chestMaterial(null, false, path == "trapped_chest", christmas)
    }

    fun chestMatrix(facing: Directions): Mat4f = MMat4f().apply {
        translateAssign(Vec3f(0.5f, 0.0f, 0.5f))
        rotateYAssign(Math.toRadians(-BlockEntityRenderLogic.chestFacingY(facing).toDouble()).toFloat())
        translateAssign(Vec3f(-0.5f, 0.0f, -0.5f))
    }.unsafe

    fun golemMatrix(facing: Directions): Mat4f = MMat4f().apply {
        translateAssign(Vec3f(0.5f, 0.0f, 0.5f))
        rotateYAssign(BlockEntityRenderLogic.golemAngle(facing))
    }.unsafe

    fun golemTexture(path: String) = SpecialModel.sprite(BlockEntityRenderLogic.golemTexture(oxidation(path) ?: "unaffected"))

    private fun chest(state: BlockState, material: BlockEntityRenderLogic.ChestMaterial): Form {
        val type = if (material == BlockEntityRenderLogic.ChestMaterial.ENDER) ChestTypes.SINGLE else state.getOrNull(BlockProperties.CHEST_TYPE) ?: ChestTypes.SINGLE
        return Form(SpecialModel.Chest(type, BlockEntityRenderLogic.chestSprite(material, type)), chestMatrix(state.facing()))
    }

    private fun golem(state: BlockState, path: String): Form {
        return Form(SpecialModel.Golem(CopperGolemStatueRenderer.pose(state), golemTexture(path)), golemMatrix(state.facing()))
    }

    private fun oxidation(path: String) = COPPER.firstOrNull { path.contains(it) }

    private fun BlockState.facing(): Directions = getFacingOrNull() ?: Directions.NORTH
}
