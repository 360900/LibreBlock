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

package org.libreblock.data.registries.item.behavior

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.SoundCategories
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.positions.BlockPosition
import java.util.Random
import kotlin.math.abs
import kotlin.math.max

/** Bucket client-side local predictions (spec item/client-behavior statement 28). */
object BucketBehavior {
    enum class FluidContent { EMPTY, WATER, LAVA }

    enum class RayFluidMode { NONE, SOURCE_ONLY, ANY }

    data class BlockHit(val position: BlockPosition, val face: Directions)

    data class SpawnedParticle(
        val type: ResourceLocation,
        val position: Vec3d,
        val velocity: Vec3d,
        val forced: Boolean = false,
    )

    interface WorldAccess {
        val gamemode: Gamemodes
        val infiniteMaterials: Boolean
        val mayBuild: Boolean
        val sneaking: Boolean
        val minY: Int
        val maxY: Int
        val levelRandom: Random
        val inventory: LocalInventoryOps

        fun raycast(mode: RayFluidMode): BlockHit?
        fun blockAt(position: BlockPosition): BlockState?
        fun isAir(state: BlockState?): Boolean
        fun isReplaceableByFluid(state: BlockState?): Boolean
        fun isWaterloggable(state: BlockState?): Boolean
        fun isWaterlogged(state: BlockState?): Boolean
        fun fluidSourceLevel(state: BlockState?): Int?
        fun isWaterSource(state: BlockState?): Boolean
        fun isLavaSource(state: BlockState?): Boolean
        fun isFluidSource(state: BlockState?): Boolean = isWaterSource(state) || isLavaSource(state)
        fun isWaterEvaporating(position: BlockPosition): Boolean
        fun canSurviveAfterDrain(position: BlockPosition, state: BlockState): Boolean = true

        /** Sets a block with update [flags]; returns true if the block changed. */
        fun setFluidSource(position: BlockPosition, content: FluidContent, flags: Int): Boolean
        fun setAir(position: BlockPosition, flags: Int): Boolean
        fun setWaterlogged(position: BlockPosition, state: BlockState, waterlogged: Boolean, lit: Boolean?, flags: Int): Boolean
        fun destroyUnsurvivable(position: BlockPosition, state: BlockState)

        fun playSound(sound: ResourceLocation, position: Vec3d, category: SoundCategories, volume: Float, pitch: Float)
        fun playPlayerSound(sound: ResourceLocation, volume: Float, pitch: Float)
        fun spawnParticle(particle: SpawnedParticle)
        fun createItem(id: ResourceLocation): ItemStack?
        fun swingMainHandDefault()
        fun mayUseItemAt(held: ItemStack, position: BlockPosition, face: Directions): Boolean
    }

    private const val MAX_VALID_CHUNK = 2097061
    private val CANDLE_SMOKE_Y = 0.1f.toDouble() // 0.10000000149011612

    private val CAMPFIRE_COSY_SMOKE = minecraft("campfire_cosy_smoke")
    private val CAMPFIRE_SIGNAL_SMOKE = minecraft("campfire_signal_smoke")
    private val SMOKE = minecraft("smoke")
    private val FIRE_EXTINGUISH = minecraft("block.fire.extinguish")
    private val EMPTY_WATER = minecraft("item.bucket.empty")
    private val EMPTY_LAVA = minecraft("item.bucket.empty_lava")
    private val EMPTY_FISH = minecraft("item.bucket.empty_fish")
    private val EMPTY_AXOLOTL = minecraft("item.bucket.empty_axolotl")
    private val EMPTY_TADPOLE = minecraft("item.bucket.empty_tadpole")
    private val EMPTY_SULFUR_CUBE = minecraft("item.bucket.empty_sulfur_cube")
    private val FILL_WATER = minecraft("item.bucket.fill")
    private val FILL_LAVA = minecraft("item.bucket.fill_lava")
    private val FILL_POWDER_SNOW = minecraft("item.bucket.fill_powder_snow")

    private val WATER_CONTAINERS_NON_ACCEPTING = setOf("seagrass", "tall_seagrass", "kelp", "kelp_plant")
    private val MOB_WATER_BUCKETS = setOf("cod_bucket", "salmon_bucket", "pufferfish_bucket", "tropical_fish_bucket", "axolotl_bucket", "tadpole_bucket")
    private val FISH_BUCKETS = setOf("cod_bucket", "salmon_bucket", "pufferfish_bucket", "tropical_fish_bucket")

    /** Statement 28.5: candle flame offsets in sixteenths of a block from (x, y, z) by `candles` value 1..4. */
    val CANDLE_OFFSETS: Map<Int, List<Vec3d>> = mapOf(
        1 to listOf(Vec3d(8.0 / 16.0, 8.0 / 16.0, 8.0 / 16.0)),
        2 to listOf(Vec3d(6.0 / 16.0, 7.0 / 16.0, 8.0 / 16.0), Vec3d(10.0 / 16.0, 8.0 / 16.0, 7.0 / 16.0)),
        3 to listOf(Vec3d(8.0 / 16.0, 5.0 / 16.0, 10.0 / 16.0), Vec3d(6.0 / 16.0, 7.0 / 16.0, 8.0 / 16.0), Vec3d(9.0 / 16.0, 8.0 / 16.0, 7.0 / 16.0)),
        4 to listOf(
            Vec3d(7.0 / 16.0, 5.0 / 16.0, 9.0 / 16.0),
            Vec3d(10.0 / 16.0, 7.0 / 16.0, 9.0 / 16.0),
            Vec3d(6.0 / 16.0, 7.0 / 16.0, 6.0 / 16.0),
            Vec3d(9.0 / 16.0, 8.0 / 16.0, 6.0 / 16.0),
        ),
    )

    fun isFluidOrMobBucket(itemPath: String): Boolean =
        itemPath == "bucket" || itemPath == "water_bucket" || itemPath == "lava_bucket" || itemPath == "sulfur_cube_bucket" || itemPath in MOB_WATER_BUCKETS

    /** Statement 28.1: fluid content of a bucket item. */
    fun contentOf(itemPath: String): FluidContent = when {
        itemPath == "water_bucket" || itemPath in MOB_WATER_BUCKETS -> FluidContent.WATER
        itemPath == "lava_bucket" -> FluidContent.LAVA
        else -> FluidContent.EMPTY
    }

    /** Statement 28.5: valid level bounds for water evaporation. */
    fun isWithinEvaporationBounds(x: Int, y: Int, z: Int, minY: Int, maxY: Int): Boolean {
        if (y < minY || y > maxY) return false
        val chunkX = x shr 4
        val chunkZ = z shr 4
        return max(abs(chunkX), abs(chunkZ)) <= MAX_VALID_CHUNK
    }

    fun isWithinEvaporationBounds(position: BlockPosition, minY: Int, maxY: Int): Boolean =
        isWithinEvaporationBounds(position.x, position.y, position.z, minY, maxY)

    /** Statement 28.5: evaporation check & sound pitch computation for raw coordinates (supports coordinates beyond 30M). */
    fun evaporateAt(
        x: Int,
        y: Int,
        z: Int,
        minY: Int,
        maxY: Int,
        levelRandom: Random,
        playSound: (ResourceLocation, Vec3d, SoundCategories, Float, Float) -> Unit,
    ): Boolean {
        if (!isWithinEvaporationBounds(x, y, z, minY, maxY)) return false
        val u1 = levelRandom.nextFloat()
        val u2 = levelRandom.nextFloat()
        val pitch = 2.6f + (u1 - u2) * 0.8f
        playSound(FIRE_EXTINGUISH, Vec3d(x + 0.5, y + 0.5, z + 0.5), SoundCategories.BLOCK, 0.5f, pitch)
        return true
    }

    /** Statement 28.2-28.7: air use of empty, fluid, mob, or sulfur cube bucket. */
    fun useAir(stack: ItemStack, world: WorldAccess): ItemUseOutcome {
        val path = stack.item.identifier.path
        if (!isFluidOrMobBucket(path)) return ItemUseOutcome.PASS

        val content = contentOf(path)
        val rayMode = if (path == "bucket") RayFluidMode.SOURCE_ONLY else RayFluidMode.NONE
        val hit = world.raycast(rayMode) ?: return ItemUseOutcome.PASS
        val hitPos = hit.position
        val face = hit.face
        val adjacent = hitPos + face

        if (!world.mayUseItemAt(stack, adjacent, face)) {
            return ItemUseOutcome.FAIL
        }

        if (path == "bucket") {
            return pickup(stack, hitPos, world)
        }

        val hitState = world.blockAt(hitPos)
        val target = if (content == FluidContent.WATER && isFluidContainer(hitState, world)) hitPos else adjacent

        if (!tryEmpty(path, content, target, adjacent, hasHitResult = true, world = world)) {
            return ItemUseOutcome.FAIL
        }

        val replacement = if (world.infiniteMaterials) {
            stack
        } else {
            val emptyBucket = world.createItem(minecraft("bucket")) ?: return ItemUseOutcome.success(stack)
            ItemBehaviorHelpers.filledResult(stack, emptyBucket, false, world.inventory) { world.swingMainHandDefault() }
        }
        return ItemUseOutcome.success(replacement)
    }

    /** Statement 28.5: attempt to empty bucket at [position], retrying once at [adjacent] if [hasHitResult]. */
    private fun tryEmpty(
        itemPath: String,
        content: FluidContent,
        position: BlockPosition,
        adjacent: BlockPosition,
        hasHitResult: Boolean,
        world: WorldAccess,
    ): Boolean {
        if (content == FluidContent.EMPTY) {
            if (itemPath == "sulfur_cube_bucket") {
                world.playSound(EMPTY_SULFUR_CUBE, position.centerVec(), SoundCategories.NEUTRAL, 1.0f, 1.0f)
                return true
            }
            return false
        }

        val state = world.blockAt(position)
        val isAir = world.isAir(state)
        val blockPath = state?.block?.identifier?.path
        val replaceable = isReplaceableByFluid(state, blockPath, world)
        val containerAccepts = containerAcceptsFluid(state, blockPath, content, world)
        val accepted = isAir || ((replaceable || containerAccepts) && (!world.sneaking || !hasHitResult))

        if (!accepted) {
            return if (hasHitResult) {
                tryEmpty(itemPath, content, adjacent, adjacent, hasHitResult = false, world = world)
            } else {
                false
            }
        }

        if (content == FluidContent.WATER && world.isWaterEvaporating(position)) {
            return evaporateAt(position.x, position.y, position.z, world.minY, world.maxY, world.levelRandom) { s, p, c, v, pitch ->
                world.playSound(s, p, c, v, pitch)
            }
        }

        if (content == FluidContent.WATER && isFluidContainer(state, world) && state != null) {
            reactFluidContainer(position, state, world)
            playEmptySound(itemPath, content, position, world)
            return true
        }

        val changed = world.setFluidSource(position, content, flags = 11)
        if (!changed && !world.isFluidSource(state)) return false
        playEmptySound(itemPath, content, position, world)
        return true
    }

    private fun isReplaceableByFluid(state: BlockState?, blockPath: String?, world: WorldAccess): Boolean {
        if (blockPath == "end_portal" || blockPath == "end_gateway") return false
        return world.isReplaceableByFluid(state)
    }

    private fun isFluidContainer(state: BlockState?, world: WorldAccess): Boolean {
        if (state == null) return false
        val path = state.block.identifier.path
        if (path in WATER_CONTAINERS_NON_ACCEPTING) return true
        return world.isWaterloggable(state)
    }

    private fun containerAcceptsFluid(state: BlockState?, blockPath: String?, content: FluidContent, world: WorldAccess): Boolean {
        if (content != FluidContent.WATER || state == null || blockPath == null) return false
        if (blockPath in WATER_CONTAINERS_NON_ACCEPTING) return false
        if (!world.isWaterloggable(state)) return false
        if (blockPath == "barrier") return world.gamemode == Gamemodes.CREATIVE
        val typeProp = state.propertyString("type")
        if (typeProp == "double" && blockPath.endsWith("_slab")) return false
        return true
    }

    /** Statement 28.5: client-side container reactions for campfires and candles. */
    private fun reactFluidContainer(position: BlockPosition, state: BlockState, world: WorldAccess) {
        val path = state.block.identifier.path
        val alreadyWaterlogged = world.isWaterlogged(state)
        if (alreadyWaterlogged) return

        if (path == "campfire" || path == "soul_campfire") {
            val lit = state.propertyBool("lit") == true
            if (lit) {
                val signalFire = state.propertyBool("signal_fire") == true
                spawnCampfireDouseSmoke(position, signalFire, world.levelRandom) { world.spawnParticle(it) }
            }
            world.setWaterlogged(position, state, waterlogged = true, lit = false, flags = 3)
            return
        }

        if (isCandle(path)) {
            val lit = state.propertyBool("lit") == true
            if (lit) {
                world.setWaterlogged(position, state, waterlogged = true, lit = false, flags = 11)
                val candles = state.propertyInt("candles") ?: 1
                val offsets = CANDLE_OFFSETS[candles] ?: CANDLE_OFFSETS[1]!!
                for (offset in offsets) {
                    world.spawnParticle(
                        SpawnedParticle(
                            type = SMOKE,
                            position = Vec3d(position.x + offset.x, position.y + offset.y, position.z + offset.z),
                            velocity = Vec3d(0.0, CANDLE_SMOKE_Y, 0.0),
                        ),
                    )
                }
            } else {
                world.setWaterlogged(position, state, waterlogged = true, lit = null, flags = 3)
            }
        }
    }

    /** Statement 28.5: 20 douse smoke rounds, 10 level-random draws per round. */
    fun spawnCampfireDouseSmoke(
        position: BlockPosition,
        signalFire: Boolean,
        random: Random,
        emit: (SpawnedParticle) -> Unit,
    ) {
        val smokeType = if (signalFire) CAMPFIRE_SIGNAL_SMOKE else CAMPFIRE_COSY_SMOKE
        fun signed(u: Double, b: Boolean) = if (b) u else -u
        repeat(20) {
            val u1 = random.nextDouble()
            val b1 = random.nextBoolean()
            val u2 = random.nextDouble()
            val u3 = random.nextDouble()
            val u4 = random.nextDouble()
            val b2 = random.nextBoolean()
            emit(
                SpawnedParticle(
                    type = smokeType,
                    position = Vec3d(position.x + 0.5 + signed(u1 / 3.0, b1), position.y + u2 + u3, position.z + 0.5 + signed(u4 / 3.0, b2)),
                    velocity = Vec3d(0.0, 0.07, 0.0),
                    forced = true,
                ),
            )
            val u5 = random.nextDouble()
            val b3 = random.nextBoolean()
            val u6 = random.nextDouble()
            val b4 = random.nextBoolean()
            emit(
                SpawnedParticle(
                    type = SMOKE,
                    position = Vec3d(position.x + 0.5 + signed(u5 / 4.0, b3), position.y + 0.4, position.z + 0.5 + signed(u6 / 4.0, b4)),
                    velocity = Vec3d(0.0, 0.005, 0.0),
                ),
            )
        }
    }

    /** Statement 28.6: empty bucket pickup. */
    private fun pickup(held: ItemStack, hitPos: BlockPosition, world: WorldAccess): ItemUseOutcome {
        val state = world.blockAt(hitPos) ?: return ItemUseOutcome.FAIL
        val path = state.block.identifier.path

        val takenId: ResourceLocation
        val pickupSound: ResourceLocation

        when {
            world.isWaterSource(state) && path == "water" -> {
                world.setAir(hitPos, flags = 11)
                takenId = minecraft("water_bucket")
                pickupSound = FILL_WATER
            }

            world.isLavaSource(state) && path == "lava" -> {
                world.setAir(hitPos, flags = 11)
                takenId = minecraft("lava_bucket")
                pickupSound = FILL_LAVA
            }

            path == "bubble_column" -> {
                world.setAir(hitPos, flags = 11)
                takenId = minecraft("water_bucket")
                pickupSound = FILL_WATER
            }

            path == "powder_snow" -> {
                world.setAir(hitPos, flags = 11)
                takenId = minecraft("powder_snow_bucket")
                pickupSound = FILL_POWDER_SNOW
            }

            world.isWaterloggable(state) && world.isWaterlogged(state) && (path != "barrier" || world.gamemode == Gamemodes.CREATIVE) -> {
                world.setWaterlogged(hitPos, state, waterlogged = false, lit = null, flags = 3)
                if (!world.canSurviveAfterDrain(hitPos, state)) {
                    world.destroyUnsurvivable(hitPos, world.blockAt(hitPos) ?: state)
                }
                takenId = minecraft("water_bucket")
                pickupSound = FILL_WATER
            }

            else -> return ItemUseOutcome.FAIL
        }

        val taken = world.createItem(takenId) ?: return ItemUseOutcome.FAIL
        world.playPlayerSound(pickupSound, 1.0f, 1.0f)
        val result = ItemBehaviorHelpers.filledResult(held, taken, world.infiniteMaterials, world.inventory) { world.swingMainHandDefault() }
        return ItemUseOutcome.success(result)
    }

    private fun playEmptySound(itemPath: String, content: FluidContent, position: BlockPosition, world: WorldAccess) {
        val (sound, category) = when {
            itemPath in FISH_BUCKETS -> EMPTY_FISH to SoundCategories.NEUTRAL
            itemPath == "axolotl_bucket" -> EMPTY_AXOLOTL to SoundCategories.NEUTRAL
            itemPath == "tadpole_bucket" -> EMPTY_TADPOLE to SoundCategories.NEUTRAL
            content == FluidContent.LAVA -> EMPTY_LAVA to SoundCategories.BLOCK
            else -> EMPTY_WATER to SoundCategories.BLOCK
        }
        world.playSound(sound, position.centerVec(), category, 1.0f, 1.0f)
    }

    private fun isCandle(path: String): Boolean = path == "candle" || (path.endsWith("_candle") && !path.endsWith("_candle_cake"))

    private fun BlockPosition.centerVec() = Vec3d(x + 0.5, y + 0.5, z + 0.5)

    private fun BlockState.propertyString(name: String): String? =
        properties.entries.firstOrNull { it.key.name == name }?.value?.toString()

    private fun BlockState.propertyBool(name: String): Boolean? =
        propertyString(name)?.toBooleanStrictOrNull()

    private fun BlockState.propertyInt(name: String): Int? =
        propertyString(name)?.toIntOrNull()
}
