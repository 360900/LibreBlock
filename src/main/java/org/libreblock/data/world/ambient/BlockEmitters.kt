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

package org.libreblock.data.world.ambient

import org.libreblock.data.Axes
import org.libreblock.data.SoundCategories
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.biomes.BiomePrecipitation
import org.libreblock.data.registries.blocks.flags.BlockFlags
import org.libreblock.data.registries.blocks.flags.FluidKind
import org.libreblock.data.registries.blocks.flags.StateFlags
import org.libreblock.data.registries.blocks.shapes.bool
import org.libreblock.data.registries.blocks.shapes.int
import org.libreblock.data.registries.blocks.shapes.str
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.isAir
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.state.isCanonicalAir
import org.libreblock.data.registries.blocks.base.BlockBases
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.misc.event.world.LevelEventHandler
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.particle.data.BlockParticleData
import org.libreblock.data.registries.particle.data.CodecParticleData
import org.libreblock.data.registries.particle.data.DustParticleData
import org.libreblock.data.registries.particle.data.ParticleDataFactories
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.audio.EntityFollowingSound
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.data.world.environment.Precipitation
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.gui.rendering.tint.TintedBlock
import org.libreblock.gui.rendering.tint.sampler.BiomeTintCache
import java.util.Random
import kotlin.math.abs
import kotlin.math.floor

/** Per-block display tick effects (world/ambient, rules 12 to 58). */
object BlockEmitters {
    private val SMOKE = minecraft("smoke")
    private val LARGE_SMOKE = minecraft("large_smoke")
    private val FLAME = minecraft("flame")
    private val DUST = minecraft("dust")
    private val PORTAL = minecraft("portal")
    private val DRIPPING_WATER = minecraft("dripping_water")
    private val FALLING_DUST = minecraft("falling_dust")
    private const val RED = 0xFF0000

    private val EMITTERS: Map<ResourceLocation, (AmbientEmit) -> Unit> by lazy { buildEmitters() }

    /** Makes the effects of all blocks ahead of the first tick */
    fun load() {
        EMITTERS
    }

    private fun buildEmitters() = buildMap<ResourceLocation, (AmbientEmit) -> Unit> {
        fun put(vararg ids: String, emitter: (AmbientEmit) -> Unit) = ids.forEach { put(minecraft(it), emitter) }

        put("torch") { torch(it, FLAME) }
        put("soul_torch") { torch(it, minecraft("soul_fire_flame")) }
        put("copper_torch") { torch(it, minecraft("copper_fire_flame")) }
        put("wall_torch") { wallTorch(it, FLAME) }
        put("soul_wall_torch") { wallTorch(it, minecraft("soul_fire_flame")) }
        put("copper_wall_torch") { wallTorch(it, minecraft("copper_fire_flame")) }
        put("redstone_torch") { redstoneTorch(it, false) }
        put("redstone_wall_torch") { redstoneTorch(it, true) }
        for ((leaves, particle) in LEAVES) put(leaves) { leaves(it, particle) }
        put("fire", "soul_fire", emitter = ::fire)
        put("campfire", "soul_campfire", emitter = ::campfire)
        put("furnace") { furnace(it, minecraft("block.furnace.fire_crackle"), 6.0, true) }
        put("blast_furnace") { furnace(it, minecraft("block.blastfurnace.fire_crackle"), 9.0, false) }
        put("smoker", emitter = ::smoker)
        put("brewing_stand") { it.particle(SMOKE, it.x + 0.4 + it.random.nextFloat() * 0.2f, it.y + 0.7 + it.random.nextFloat() * 0.3f, it.z + 0.4 + it.random.nextFloat() * 0.2f) }
        put("nether_portal", emitter = ::netherPortal)
        put("end_portal") { it.particle(SMOKE, it.x + it.random.nextDouble(), it.y + 0.8, it.z + it.random.nextDouble()) }
        put("end_gateway", emitter = ::endGateway)
        put("end_rod", emitter = ::endRod)
        put("ender_chest", emitter = ::enderChest)
        put("enchanting_table", emitter = ::enchantingTable)
        for (color in CANDLE_COLORS) {
            put("${color}candle", emitter = ::candles)
            put("${color}candle_cake", emitter = ::candles)
        }
        put(*FALLING, emitter = ::fallingDust)
        put("sand", "red_sand") { fallingDust(it); sandIdle(it) }
        put("short_dry_grass", "tall_dry_grass", emitter = ::dryGrass)
        put("dead_bush", emitter = ::deadBush)
        put("ice", "frosted_ice", "brittle_ice", emitter = ::ice)
        put("ice_crystal") { if (it.random.nextInt(250) == 0 && it.inTag(it.neighbour(0, -1, 0), TRIGGERS_ICE_CRYSTAL)) it.sound(minecraft("block.ice_crystal.ambient"), it.x, it.y, it.z, category = SoundCategories.AMBIENT) }
        put("mycelium") { if (it.random.nextInt(10) == 0) it.particle(minecraft("mycelium"), it.x + it.random.nextDouble(), it.y + 1.1, it.z + it.random.nextDouble()) }
        put("pointed_dripstone", emitter = ::pointedDripstone)
        put("icicle", emitter = ::icicle)
        put("crying_obsidian") { if (it.random.nextInt(5) == 0) faceDrip(it, minecraft("dripping_obsidian_tear"), false) }
        put("wet_sponge") { faceDrip(it, DRIPPING_WATER, true) }
        put("wither_rose", emitter = ::witherRose)
        put("spore_blossom", emitter = ::sporeBlossom)
        put("open_eyeblossom") { if (it.random.nextInt(700) == 0 && it.neighbour(0, -1, 0)?.block?.identifier == minecraft("pale_moss_block")) it.sound(minecraft("block.eyeblossom.idle"), it.x, it.y, it.z, category = SoundCategories.AMBIENT) }
        put("sculk_sensor", "calibrated_sculk_sensor", emitter = ::sculkSensor)
        put("respawn_anchor", emitter = ::respawnAnchor)
        put("redstone_ore", "deepslate_redstone_ore", emitter = ::redstoneOre)
        put("redstone_wire", emitter = ::redstoneWire)
        put("repeater", emitter = ::repeater)
        put("lever", emitter = ::lever)
        for (prefix in listOf("", "waxed_")) for (age in listOf("", "exposed_", "weathered_", "oxidized_")) put("$prefix${age}lightning_rod", emitter = ::lightningRod)
        put("pale_hanging_moss", emitter = ::paleHangingMoss)
        put("firefly_bush", emitter = ::fireflyBush)
        put("dried_ghast", emitter = ::driedGhast)
        put("creaking_heart", emitter = ::creakingHeart)
        put("potent_sulfur", emitter = ::potentSulfur)
        put("bubble_column", emitter = ::bubbleColumn)
        put("beehive", "bee_nest", emitter = ::beehive)
    }

    fun emits(state: BlockState) = state.block.identifier in EMITTERS

    fun emit(emit: AmbientEmit) {
        val state = emit.state ?: return
        EMITTERS[state.block.identifier]?.invoke(emit)
    }

    private fun AmbientEmit.facing() = properties.str("facing")?.let { name -> Directions.VALUES.firstOrNull { it.name.equals(name, true) } }

    private fun AmbientEmit.dust(color: Int, scale: Float, x: Double, y: Double, z: Double) = particle(DUST, x, y, z) { DustParticleData(RGBColor(color and 0xFFFFFF).rgba(), scale, it) }

    // rules 12 to 14
    private fun torch(emit: AmbientEmit, flame: ResourceLocation) = with(emit) {
        particle(SMOKE, x + 0.5, y + 0.7, z + 0.5)
        particle(flame, x + 0.5, y + 0.7, z + 0.5)
    }

    private fun wallTorch(emit: AmbientEmit, flame: ResourceLocation) = with(emit) {
        val opposite = facing()?.inverted ?: return
        val px = x + 0.5 + 0.27 * opposite.x
        val pz = z + 0.5 + 0.27 * opposite.z
        particle(SMOKE, px, y + 0.92, pz)
        particle(flame, px, y + 0.92, pz)
    }

    private fun redstoneTorch(emit: AmbientEmit, wall: Boolean) = with(emit) {
        if (!properties.bool("lit")) return
        var px = x + 0.5 + (random.nextDouble() - 0.5) * 0.2
        var py = y + 0.7 + (random.nextDouble() - 0.5) * 0.2
        var pz = z + 0.5 + (random.nextDouble() - 0.5) * 0.2
        if (wall) {
            val opposite = facing()?.inverted ?: return
            px += 0.27 * opposite.x
            py += 0.22
            pz += 0.27 * opposite.z
        }
        dust(RED, 1.0f, px, py, pz)
    }

    // rules 15 to 17
    private val LEAVES: Map<String, Float?> = mapOf(
        "oak_leaves" to 0.01f, "birch_leaves" to 0.01f, "jungle_leaves" to 0.01f, "acacia_leaves" to 0.01f, "dark_oak_leaves" to 0.01f, "mangrove_leaves" to 0.01f,
        "cherry_leaves" to 0.1f, "pale_oak_leaves" to 0.02f, "red_poplar_leaves" to 0.01f, "orange_poplar_leaves" to 0.01f, "yellow_poplar_leaves" to 0.01f,
        "azalea_leaves" to 0.01f, "flowering_azalea_leaves" to 0.01f, "spruce_leaves" to null,
    )
    private val TINTED_LEAVES = minecraft("tinted_leaves")
    private val POPLARS = setOf(minecraft("red_poplar_leaves"), minecraft("orange_poplar_leaves"), minecraft("yellow_poplar_leaves"))
    private val POPLAR_AMBIENCE = minecraft("required_for_poplar_leaf_ambience")

    private fun leaves(emit: AmbientEmit, chance: Float?) = with(emit) {
        val abovePosition = position.plusY(1)
        if (rainsAt(emit, abovePosition) && random.nextInt(15) == 1) {
            val below = neighbour(0, -1, 0)
            if (!AmbientEmit.canOcclude(below) || !AmbientEmit.sturdy(session, below, position.plusY(-1), Directions.O_UP)) {
                particle(DRIPPING_WATER, x + random.nextDouble(), y - 0.05, z + random.nextDouble())
            }
        }
        val id = state!!.block.identifier
        if (id in POPLARS) poplarSound(emit, id)
        chance ?: return
        if (random.nextFloat() >= chance) return
        val belowPosition = position.plusY(-1)
        if (AmbientEmit.fullFace(AmbientEmit.collision(neighbour(0, -1, 0), belowPosition), Directions.O_UP)) return
        val px = x + random.nextDouble()
        val pz = z + random.nextDouble()
        when (id.path) {
            "cherry_leaves", "pale_oak_leaves" -> particle(id, px, y - 0.05, pz)
            "red_poplar_leaves", "orange_poplar_leaves", "yellow_poplar_leaves" -> particle(id, px, y - 0.05, pz)
            "azalea_leaves", "flowering_azalea_leaves" -> particle(TINTED_LEAVES, px, y - 0.05, pz) { CodecParticleData(it, mapOf("color" to 0xFF70922D.toInt())) }
            else -> particle(TINTED_LEAVES, px, y - 0.05, pz) { CodecParticleData(it, mapOf("color" to leafTint(emit))) }
        }
    }

    private fun leafTint(emit: AmbientEmit): Int {
        val state = emit.state ?: return -1
        val provider = (state.block as? TintedBlock)?.tintProvider ?: return -1
        val blending = emit.session.profiles.rendering.biome.blending
        val biomes = emit.session.world.biomes
        return BiomeTintCache.blend(if (blending.enabled) blending.radius.coerceIn(0, 7) else 0, emit.position.x, emit.position.y, emit.position.z) { x, y, z ->
            val position = BlockPosition(x, y, z)
            provider.getBlockTint(state, biomes.lookup(position), position, 0).rgb
        }
    }

    private fun rainsAt(emit: AmbientEmit, position: BlockPosition): Boolean {
        val world = emit.session.world
        if (!world.raining) return false
        if (world.getLight(position).sky < 15) return false
        if (Precipitation.height(world, position.x, position.z) > position.y) return false
        return Precipitation.at(world, position.x, position.y, position.z) == BiomePrecipitation.RAIN
    }

    private fun poplarSound(emit: AmbientEmit, id: ResourceLocation) = with(emit) {
        if (random.nextInt(300) != 0) return
        var tagged = 0
        var same = 0
        for (direction in arrayOf(Directions.NORTH, Directions.EAST, Directions.SOUTH, Directions.WEST)) {
            val neighbour = neighbour(direction)
            if (inTag(neighbour, POPLAR_AMBIENCE)) tagged++
            if (neighbour?.block?.identifier == id) same++
            if (tagged == 1 && same == 3) {
                sound(minecraft("block.poplar_leaves.ambient"), x, y, z, category = SoundCategories.AMBIENT)
                return
            }
        }
    }

    // rule 18
    private fun canBurn(state: BlockState?, soul: Boolean): Boolean {
        if (soul) return true
        if (state == null) return false
        val properties = state.properties.entries.associate { it.key.name to it.value }
        return (BlockFlags[state.block.identifier]?.fireOdds(properties)?.first ?: 0) > 0
    }

    private fun fire(emit: AmbientEmit) = with(emit) {
        if (random.nextInt(24) == 0) sound(minecraft("block.fire.ambient"), cx, cy, cz, 1.0f + random.nextFloat(), random.nextFloat() * 0.7f + 0.3f)
        val soul = state!!.block.identifier == minecraft("soul_fire")
        val below = neighbour(0, -1, 0)
        if (canBurn(below, soul) || AmbientEmit.sturdy(session, below, position.plusY(-1), Directions.O_UP)) {
            repeat(3) { particle(LARGE_SMOKE, x + random.nextDouble(), y + random.nextDouble() * 0.5 + 0.5, z + random.nextDouble()) }
            return
        }
        val d = 0.1f.toDouble()
        if (canBurn(neighbour(Directions.WEST), soul)) repeat(2) { particle(LARGE_SMOKE, x + random.nextDouble() * d, y + random.nextDouble(), z + random.nextDouble()) }
        if (canBurn(neighbour(Directions.EAST), soul)) repeat(2) { particle(LARGE_SMOKE, x + 1.0 - random.nextDouble() * d, y + random.nextDouble(), z + random.nextDouble()) }
        if (canBurn(neighbour(Directions.NORTH), soul)) repeat(2) { particle(LARGE_SMOKE, x + random.nextDouble(), y + random.nextDouble(), z + random.nextDouble() * d) }
        if (canBurn(neighbour(Directions.SOUTH), soul)) repeat(2) { particle(LARGE_SMOKE, x + random.nextDouble(), y + random.nextDouble(), z + 1.0 - random.nextDouble() * d) }
        if (canBurn(neighbour(Directions.UP), soul)) repeat(2) { particle(LARGE_SMOKE, x + random.nextDouble(), y + 1.0 - random.nextDouble() * d, z + random.nextDouble()) }
    }

    // rules 19 to 25
    private fun campfire(emit: AmbientEmit) = with(emit) {
        if (!properties.bool("lit")) return
        if (random.nextInt(10) == 0) sound(minecraft("block.campfire.crackle"), cx, cy, cz, 0.5f + random.nextFloat(), random.nextFloat() * 0.7f + 0.6f)
        if (state!!.block.identifier == minecraft("campfire") && random.nextInt(5) == 0) {
            particle(minecraft("lava"), cx, cy, cz, (random.nextFloat() / 2.0f).toDouble(), 5.0E-5, (random.nextFloat() / 2.0f).toDouble())
        }
    }

    private fun furnace(emit: AmbientEmit, sound: ResourceLocation, height: Double, flame: Boolean) = with(emit) {
        if (!properties.bool("lit")) return
        if (random.nextDouble() < 0.1) sound(sound, x + 0.5, y, z + 0.5)
        val facing = facing() ?: return
        val s = random.nextDouble() * 0.6 - 0.3
        val ox = if (facing.axis == Axes.X) facing.x * 0.52 else s
        val dy = random.nextDouble() * height / 16.0
        val oz = if (facing.axis == Axes.Z) facing.z * 0.52 else s
        particle(SMOKE, x + 0.5 + ox, y + dy, z + 0.5 + oz)
        if (flame) particle(FLAME, x + 0.5 + ox, y + dy, z + 0.5 + oz)
    }

    private fun smoker(emit: AmbientEmit) = with(emit) {
        if (!properties.bool("lit")) return
        if (random.nextDouble() < 0.1) sound(minecraft("block.smoker.smoke"), x + 0.5, y, z + 0.5)
        particle(SMOKE, x + 0.5, y + 1.1, z + 0.5)
    }

    private fun netherPortal(emit: AmbientEmit) = with(emit) {
        if (random.nextInt(100) == 0) sound(minecraft("block.portal.ambient"), cx, cy, cz, 0.5f, random.nextFloat() * 0.4f + 0.8f)
        val portal = minecraft("nether_portal")
        val alongZ = neighbour(Directions.WEST)?.block?.identifier == portal || neighbour(Directions.EAST)?.block?.identifier == portal
        repeat(4) {
            var px = x + random.nextDouble()
            val py = y + random.nextDouble()
            var pz = z + random.nextDouble()
            var vx = (random.nextFloat() - 0.5) * 0.5
            val vy = (random.nextFloat() - 0.5) * 0.5
            var vz = (random.nextFloat() - 0.5) * 0.5
            val f = random.nextInt(2) * 2 - 1
            if (!alongZ) {
                px = x + 0.5 + 0.25 * f
                vx = (random.nextFloat() * 2.0f * f).toDouble()
            } else {
                pz = z + 0.5 + 0.25 * f
                vz = (random.nextFloat() * 2.0f * f).toDouble()
            }
            particle(PORTAL, px, py, pz, vx, vy, vz)
        }
    }

    // rule 26
    private fun endGateway(emit: AmbientEmit) = with(emit) {
        val state = state ?: return
        // Creates the block entity when it is missing.
        session.world.getBlockEntity(position)
        for (direction in Directions.VALUES) {
            if (!canCull(state, neighbour(direction), direction)) gatewayPortal(emit)
        }
    }

    /** Whether [direction]'s face of [state] is culled by [neighbour]. */
    fun canCull(state: BlockState, neighbour: BlockState?, direction: Directions): Boolean {
        neighbour ?: return false
        val flags = state.stateFlags
        val neighbourFlags = neighbour.stateFlags
        return when {
            flags != null && neighbourFlags != null -> StateFlags.canCull(flags, neighbourFlags, direction)
            else -> BlockStateFlags.FULL_OPAQUE in neighbour.flags
        }
    }

    private fun gatewayPortal(emit: AmbientEmit) = with(emit) {
        var px = x + random.nextDouble()
        val py = y + random.nextDouble()
        var pz = z + random.nextDouble()
        var vx = (random.nextDouble() - 0.5) * 0.5
        val vy = (random.nextDouble() - 0.5) * 0.5
        var vz = (random.nextDouble() - 0.5) * 0.5
        val f = random.nextInt(2) * 2 - 1
        if (random.nextBoolean()) {
            pz = z + 0.5 + 0.25 * f
            vz = (random.nextFloat() * 2.0f * f).toDouble()
        } else {
            px = x + 0.5 + 0.25 * f
            vx = (random.nextFloat() * 2.0f * f).toDouble()
        }
        particle(PORTAL, px, py, pz, vx, vy, vz)
    }

    // rules 27 to 29
    private fun endRod(emit: AmbientEmit) = with(emit) {
        val facing = facing() ?: return
        val px = x + 0.55 - random.nextFloat() * 0.1
        val py = y + 0.55 - random.nextFloat() * 0.1
        val pz = z + 0.55 - random.nextFloat() * 0.1
        val r = 0.4 - (random.nextFloat() + random.nextFloat()) * 0.4
        if (random.nextInt(5) != 0) return
        particle(minecraft("end_rod"), px + facing.x * r, py + facing.y * r, pz + facing.z * r, random.nextGaussian() * 0.005, random.nextGaussian() * 0.005, random.nextGaussian() * 0.005)
    }

    private fun enderChest(emit: AmbientEmit) = with(emit) {
        repeat(3) {
            val fx = random.nextInt(2) * 2 - 1
            val fz = random.nextInt(2) * 2 - 1
            particle(PORTAL, x + 0.5 + 0.25 * fx, y + random.nextFloat(), z + 0.5 + 0.25 * fz, (random.nextFloat() * fx).toDouble(), (random.nextFloat() - 0.5) * 0.125, (random.nextFloat() * fz).toDouble())
        }
    }

    private val POWER_PROVIDER = minecraft("enchantment_power_provider")
    private val POWER_TRANSMITTER = minecraft("enchantment_power_transmitter")

    private fun enchantingTable(emit: AmbientEmit) = with(emit) {
        for (dz in -2..2) for (dy in 0..1) for (dx in -2..2) {
            if (abs(dx) != 2 && abs(dz) != 2) continue
            if (random.nextInt(16) != 0) continue
            if (!inTag(neighbour(dx, dy, dz), POWER_PROVIDER) || !inTag(neighbour(dx / 2, dy, dz / 2), POWER_TRANSMITTER)) continue
            particle(minecraft("enchant"), x + 0.5, y + 2.0, z + 0.5, dx + random.nextFloat() - 0.5, dy - random.nextFloat() - 1.0, dz + random.nextFloat() - 0.5)
        }
    }

    // rule 30
    private val CANDLE_COLORS = listOf("", "white_", "orange_", "magenta_", "light_blue_", "yellow_", "lime_", "pink_", "gray_", "light_gray_", "cyan_", "purple_", "blue_", "brown_", "green_", "red_", "black_")
    private val CANDLE_POINTS = arrayOf(
        arrayOf(doubleArrayOf(8.0, 8.0, 8.0)),
        arrayOf(doubleArrayOf(6.0, 7.0, 8.0), doubleArrayOf(10.0, 8.0, 7.0)),
        arrayOf(doubleArrayOf(8.0, 5.0, 10.0), doubleArrayOf(6.0, 7.0, 8.0), doubleArrayOf(9.0, 8.0, 7.0)),
        arrayOf(doubleArrayOf(7.0, 5.0, 9.0), doubleArrayOf(10.0, 7.0, 9.0), doubleArrayOf(6.0, 7.0, 6.0), doubleArrayOf(9.0, 8.0, 6.0)),
    )
    private val CAKE_POINTS = arrayOf(doubleArrayOf(8.0, 16.0, 8.0))

    private fun candles(emit: AmbientEmit) = with(emit) {
        if (!properties.bool("lit")) return
        val points = if (state!!.block.identifier.path.endsWith("_cake")) CAKE_POINTS else CANDLE_POINTS[(properties.int("candles", 1) - 1).coerceIn(0, 3)]
        for (point in points) {
            val px = x + point[0] / 16.0
            val py = y + point[1] / 16.0
            val pz = z + point[2] / 16.0
            val c = random.nextFloat()
            if (c < 0.3f) {
                particle(SMOKE, px, py, pz)
                if (c < 0.17f) sound(minecraft("block.candle.ambient"), px + 0.5, py + 0.5, pz + 0.5, 1.0f + random.nextFloat(), random.nextFloat() * 0.7f + 0.3f)
            }
            particle(minecraft("small_flame"), px, py, pz)
        }
    }

    // rules 31 to 37
    private val FALLING = arrayOf(
        "gravel", "anvil", "chipped_anvil", "damaged_anvil", "dragon_egg", "suspicious_sand", "suspicious_gravel",
        *listOf("white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black").map { "${it}_concrete_powder" }.toTypedArray(),
    )
    private val FIRE = minecraft("fire")
    private val LIQUIDS = setOf(minecraft("water"), minecraft("lava"))

    private fun fallingDust(emit: AmbientEmit) = with(emit) {
        if (random.nextInt(16) != 0) return
        val below = neighbour(0, -1, 0)
        val free = below.isAir() || inTag(below, FIRE) || below.block.identifier in LIQUIDS || BlockBases[below.block.identifier]?.replaceable == true
        if (!free) return
        particle(FALLING_DUST, x + random.nextDouble(), y - 0.05, z + random.nextDouble()) { BlockParticleData(state, it) }
    }

    private val TRIGGERS_SAND = minecraft("triggers_ambient_desert_sand_block_sounds")
    private val TRIGGERS_DRY = minecraft("triggers_ambient_desert_dry_vegetation_block_sounds")
    private val TRIGGERS_ICE = minecraft("triggers_ambient_ice_block_sounds")
    private val TRIGGERS_ICE_CRYSTAL = minecraft("triggers_ambient_ice_crystal_sounds")
    private val TRIGGERS_GHAST = minecraft("triggers_ambient_dried_ghast_block_sounds")
    private val HORIZONTAL = arrayOf(Directions.NORTH, Directions.EAST, Directions.SOUTH, Directions.WEST)

    private fun AmbientEmit.exactlyAir(position: BlockPosition): Boolean {
        val state = AmbientEmit.state(session, position)
        if (state != null) return state.isCanonicalAir
        return session.world.isValidPosition(position) && session.world.chunks[position.chunkPosition] != null
    }

    private fun sandIdle(emit: AmbientEmit) = with(emit) {
        if (!exactlyAir(position.plusY(1))) return
        if (random.nextInt(2100) != 0) return
        var columns = 0
        for (direction in HORIZONTAL) {
            if (triggerColumn(emit, BlockPosition(position.x + direction.x * 8, position.y, position.z + direction.z * 8))) columns++
        }
        if (columns >= 3) sound(minecraft("block.sand.idle"), x, y, z, category = SoundCategories.AMBIENT)
    }

    private fun surfaceHeight(emit: AmbientEmit, x: Int, z: Int, type: Int): Int {
        val world = emit.session.world
        if (!BlockPosition.isValidColumn(x, z)) return world.seaLevel + 1
        val minY = world.dimension.minY
        val map = world.chunks[ChunkPosition(x shr 4, z shr 4)]?.heightmaps?.get(type) ?: return minY
        return map[((z and 0x0F) shl 4) or (x and 0x0F)] + minY
    }

    private fun triggerColumn(emit: AmbientEmit, q: BlockPosition): Boolean {
        val s = surfaceHeight(emit, q.x, q.z, WORLD_SURFACE) - 1
        val state = { y: Int -> AmbientEmit.state(emit.session, BlockPosition(q.x, y, q.z)) }
        if (abs(s - q.y) <= 5) return state(s + 1).isAir() && emit.inTag(state(s), TRIGGERS_SAND)
        for (y in q.y + 5 downTo q.y - 4) {
            if (emit.inTag(state(y), TRIGGERS_SAND) && state(y + 1).isAir()) return true
        }
        return false
    }

    private fun dryVegetation(emit: AmbientEmit) = emit.inTag(emit.neighbour(0, -1, 0), TRIGGERS_DRY) && emit.inTag(emit.neighbour(0, -2, 0), TRIGGERS_DRY)

    private fun dryGrass(emit: AmbientEmit) {
        if (emit.random.nextInt(200) != 0 || !dryVegetation(emit)) return
        val sound = EntityFollowingSound(minecraft("block.dry_grass.ambient"), SoundCategories.AMBIENT, 1.0f, 1.0f, emit.session.player, Random(emit.shared.nextLong()))
        emit.session.world.audio?.play(sound)
    }

    private fun deadBush(emit: AmbientEmit) = with(emit) {
        if (random.nextInt(130) != 0) return
        val below = neighbour(0, -1, 0)
        if ((below?.block?.identifier == minecraft("red_sand") || inTag(below, minecraft("terracotta"))) && random.nextInt(3) != 0) return
        if (dryVegetation(emit)) sound(minecraft("block.deadbush.idle"), x, y, z, category = SoundCategories.AMBIENT)
    }

    private fun ice(emit: AmbientEmit) = with(emit) {
        if (random.nextInt(10000) != 0) return
        if (neighbour(0, -1, 0)?.block?.identifier != minecraft("water") || !neighbour(0, 1, 0).isAir()) return
        for (direction in HORIZONTAL) for (distance in 1..8) {
            if (!inTag(neighbour(direction.x * distance, 0, direction.z * distance), TRIGGERS_ICE)) return
        }
        sound(minecraft("block.ice.ambient"), x, y, z, category = SoundCategories.AMBIENT)
    }

    // rules 38 to 41
    private fun freeTip(emit: AmbientEmit) = emit.properties.str("vertical_direction") == "down" && emit.properties.str("thickness") == "tip" && !emit.properties.bool("waterlogged")

    private fun pointedDripstone(emit: AmbientEmit) = with(emit) {
        if (!freeTip(emit)) return
        val f = random.nextFloat()
        if (f > 0.12f) return
        val (particle, source) = LevelEventHandler.dripstoneDrip(session, position, state!!) ?: return
        if (f >= 0.02f && !source) return
        val point = LevelEventHandler.dripstonePoint(position, state)
        particle(particle.type, point.x, point.y, point.z) { ParticleDataFactories.fromOptions(session, it, particle.options) }
    }

    private fun icicle(emit: AmbientEmit) = with(emit) {
        if (!freeTip(emit)) return
        if (random.nextFloat() > 0.02f) return
        val snow = session.registries.block[minecraft("snow")]?.states?.default
        particle(FALLING_DUST, x + 0.5, y + 0.25, z + 0.5) { BlockParticleData(snow, it) }
    }

    private fun faceDrip(emit: AmbientEmit, particle: ResourceLocation, sponge: Boolean) = with(emit) {
        val direction = Directions.VALUES[random.nextInt(Directions.SIZE)]
        if (direction == Directions.UP) return
        if (AmbientEmit.canOcclude(state) && AmbientEmit.sturdy(session, neighbour(direction), position + direction, direction.inverted.ordinal)) return
        if (!sponge) {
            val px = if (direction.x == 0) random.nextDouble() else 0.5 + 0.6 * direction.x
            val py = if (direction.y == 0) random.nextDouble() else 0.5 + 0.6 * direction.y
            val pz = if (direction.z == 0) random.nextDouble() else 0.5 + 0.6 * direction.z
            particle(particle, x + px, y + py, z + pz)
            return
        }
        when (direction) {
            Directions.DOWN -> particle(particle, x + random.nextDouble(), y - 0.05, z + random.nextDouble())
            Directions.EAST, Directions.WEST -> particle(particle, x + if (direction == Directions.EAST) 1.1 else 0.05, y + random.nextDouble() * 0.8, z + random.nextDouble())
            else -> {
                val px = x + random.nextDouble()
                val py = y + random.nextDouble() * 0.8
                particle(particle, px, py, z + if (direction == Directions.SOUTH) 1.1 else 0.05)
            }
        }
    }

    // rules 42 to 46
    private fun witherRose(emit: AmbientEmit) = with(emit) {
        val boxes = AmbientEmit.outline(state, position)
        val cx = x + if (boxes.isEmpty()) 0.5 else (boxes.minOf { it.min.x } + boxes.maxOf { it.max.x }) / 2.0
        val cz = z + if (boxes.isEmpty()) 0.5 else (boxes.minOf { it.min.z } + boxes.maxOf { it.max.z }) / 2.0
        repeat(3) {
            if (random.nextBoolean()) particle(SMOKE, cx + random.nextDouble() / 5.0, y + (0.5 - random.nextDouble()), cz + random.nextDouble() / 5.0)
        }
    }

    private fun sporeBlossom(emit: AmbientEmit) = with(emit) {
        particle(minecraft("falling_spore_blossom"), x + random.nextDouble(), y + 0.7, z + random.nextDouble())
        repeat(14) {
            val q = BlockPosition(position.x + random.nextInt(21) - 10, position.y - random.nextInt(10), position.z + random.nextInt(21) - 10)
            if (AmbientEmit.fullCollision(AmbientEmit.state(session, q))) return@repeat
            particle(minecraft("spore_blossom_air"), q.x + random.nextDouble(), q.y + random.nextDouble(), q.z + random.nextDouble())
        }
    }

    private fun sculkSensor(emit: AmbientEmit) = with(emit) {
        if (properties.str("sculk_sensor_phase") != "active") return
        val direction = Directions.VALUES[random.nextInt(Directions.SIZE)]
        if (direction == Directions.UP || direction == Directions.DOWN) return
        val px = if (direction.x != 0) x + 0.5 + 0.6 * direction.x else x + 1.0 - random.nextDouble()
        val pz = if (direction.z != 0) z + 0.5 + 0.6 * direction.z else z + 1.0 - random.nextDouble()
        particle(minecraft("dust_color_transition"), px, y + 0.25, pz, 0.0, (random.nextFloat() * 0.04f).toDouble(), 0.0) {
            CodecParticleData(it, mapOf("from_color" to 0x39D6E0, "to_color" to RED, "scale" to 1.0f))
        }
    }

    private fun respawnAnchor(emit: AmbientEmit) = with(emit) {
        if (properties.int("charges") == 0) return
        if (random.nextInt(100) == 0) sound(minecraft("block.respawn_anchor.ambient"), cx, cy, cz)
        particle(minecraft("reverse_portal"), x + 1.0 - random.nextDouble(), y + 1.0, z + 1.0 - random.nextDouble(), 0.0, (random.nextFloat() * 0.04f).toDouble(), 0.0)
    }

    // rules 47 to 50
    private fun redstoneOre(emit: AmbientEmit) = with(emit) {
        if (!properties.bool("lit")) return
        val shared = shared
        for (direction in Directions.VALUES) {
            if (AmbientEmit.solidRender(neighbour(direction))) continue
            val px = if (direction.axis == Axes.X) 0.5 + 0.5625 * direction.x else shared.nextFloat().toDouble()
            val py = if (direction.axis == Axes.Y) 0.5 + 0.5625 * direction.y else shared.nextFloat().toDouble()
            val pz = if (direction.axis == Axes.Z) 0.5 + 0.5625 * direction.z else shared.nextFloat().toDouble()
            dust(RED, 1.0f, x + px, y + py, z + pz)
        }
    }

    /** The redstone wire power colour, ARGB (Constants and formulas). */
    fun wireColor(power: Int): Int {
        val p = power / 15.0f
        val r = p * 0.6f + if (p > 0.0f) 0.4f else 0.3f
        val g = (p * p * 0.7f - 0.5f).coerceIn(0.0f, 1.0f)
        val b = (p * p * 0.6f - 0.7f).coerceIn(0.0f, 1.0f)
        return (0xFF shl 24) or ((floor(r * 255.0f).toInt() and 0xFF) shl 16) or ((floor(g * 255.0f).toInt() and 0xFF) shl 8) or (floor(b * 255.0f).toInt() and 0xFF)
    }

    private fun redstoneWire(emit: AmbientEmit) = with(emit) {
        val power = properties.int("power")
        if (power <= 0) return
        val color = wireColor(power)
        for (side in HORIZONTAL) {
            when (properties.str(side.name.lowercase())) {
                "up" -> {
                    wireLine(emit, color, side, Directions.UP, -0.5f, 0.5f)
                    wireLine(emit, color, Directions.DOWN, side, 0.0f, 0.5f)
                }

                "side" -> wireLine(emit, color, Directions.DOWN, side, 0.0f, 0.5f)
                else -> wireLine(emit, color, Directions.DOWN, side, 0.0f, 0.3f)
            }
        }
    }

    private fun wireLine(emit: AmbientEmit, color: Int, normal: Directions, along: Directions, a: Float, b: Float) = with(emit) {
        val s = b - a
        val uf = random.nextFloat()
        if (uf >= 0.2f * s) return
        val t = (a + s * uf).toDouble()
        dust(color, 1.0f, x + 0.5 + 0.4375 * normal.x + t * along.x, y + 0.5 + 0.4375 * normal.y + t * along.y, z + 0.5 + 0.4375 * normal.z + t * along.z)
    }

    private fun repeater(emit: AmbientEmit) = with(emit) {
        if (!properties.bool("powered")) return
        val facing = facing() ?: return
        var px = x + 0.5 + (random.nextDouble() - 0.5) * 0.2
        val py = y + 0.4 + (random.nextDouble() - 0.5) * 0.2
        var pz = z + 0.5 + (random.nextDouble() - 0.5) * 0.2
        var k = -5.0f
        if (random.nextBoolean()) k = (properties.int("delay", 1) * 2 - 1).toFloat()
        k /= 16.0f
        px += k * facing.x
        pz += k * facing.z
        dust(RED, 1.0f, px, py, pz)
    }

    private fun lever(emit: AmbientEmit) = with(emit) {
        if (!properties.bool("powered")) return
        if (random.nextFloat() >= 0.25f) return
        val facing = facing() ?: return
        val opposite = facing.inverted
        val attachment = when (properties.str("face")) {
            "ceiling" -> Directions.DOWN
            "floor" -> Directions.UP
            else -> facing
        }.inverted
        dust(RED, 0.5f, cx + 0.1 * opposite.x + 0.2 * attachment.x, cy + 0.1 * opposite.y + 0.2 * attachment.y, cz + 0.1 * opposite.z + 0.2 * attachment.z)
    }

    // rules 51 to 58
    const val WORLD_SURFACE = 1
    const val MOTION_BLOCKING_NO_LEAVES = 5

    private fun lightningRod(emit: AmbientEmit) = with(emit) {
        val world = session.world
        if (!world.thundering) return
        val shared = shared
        if (shared.nextInt(200) > Math.floorMod(world.time.age, 200L)) return
        if (position.y != surfaceHeight(emit, position.x, position.z, WORLD_SURFACE) - 1) return
        val axis = facing()?.axis ?: return
        repeat(shared.nextInt(2) + 1) {
            val wx = (shared.nextDouble() * 2.0 - 1.0) * if (axis == Axes.X) 0.5 else 0.125
            val wy = (shared.nextDouble() * 2.0 - 1.0) * if (axis == Axes.Y) 0.5 else 0.125
            val wz = (shared.nextDouble() * 2.0 - 1.0) * if (axis == Axes.Z) 0.5 else 0.125
            val v = shared.nextDouble() * 2.0 - 1.0
            particle(
                minecraft("electric_spark"), cx + wx, cy + wy, cz + wz,
                if (axis == Axes.X) v else 0.0, if (axis == Axes.Y) v else 0.0, if (axis == Axes.Z) v else 0.0,
            )
        }
    }

    private fun paleHangingMoss(emit: AmbientEmit) = with(emit) {
        if (random.nextInt(500) != 0) return
        val above = neighbour(0, 1, 0)
        if (inTag(above, minecraft("pale_oak_logs")) || above?.block?.identifier == minecraft("pale_oak_leaves")) {
            sound(minecraft("block.pale_hanging_moss.idle"), x, y, z, category = SoundCategories.AMBIENT)
        }
    }

    private fun fireflyBush(emit: AmbientEmit) = with(emit) {
        val world = session.world
        if (random.nextInt(30) == 0 && world.environment.evaluateAtBlock(EnvironmentAttributes.FIREFLY_BUSH_SOUNDS, position) && surfaceHeight(emit, position.x, position.z, MOTION_BLOCKING_NO_LEAVES) <= position.y) {
            sound(minecraft("block.firefly_bush.idle"), cx, cy, cz, category = SoundCategories.AMBIENT)
        }
        if (fireflyLight(emit) > 13 || random.nextDouble() > 0.7) return
        particle(minecraft("firefly"), x + random.nextDouble() * 10.0 - 5.0, y + random.nextDouble() * 5.0, z + random.nextDouble() * 10.0 - 5.0)
    }

    fun fireflyLight(emit: AmbientEmit): Int {
        val position = emit.position
        if (!BlockPosition.isValidColumn(position.x, position.z)) return 15
        val world = emit.session.world
        val light = world.getLight(position)
        return maxOf(light.block, light.sky - world.environment.skyDarkening)
    }

    private fun driedGhast(emit: AmbientEmit) = with(emit) {
        if (!properties.bool("waterlogged")) {
            if (random.nextInt(40) == 0 && inTag(neighbour(0, -1, 0), TRIGGERS_GHAST)) sound(minecraft("block.dried_ghast.ambient"), cx, cy, cz)
            if (random.nextInt(6) == 0) particle(minecraft("white_smoke"), cx, cy, cz, 0.0, 0.02, 0.0)
            return
        }
        if (random.nextInt(40) == 0) sound(minecraft("block.dried_ghast.ambient_water"), cx, cy, cz)
        if (random.nextInt(6) == 0) {
            val px = x + 0.5 + ((random.nextFloat() * 2.0f - 1.0f) / 3.0f).toDouble()
            val pz = z + 0.5 + ((random.nextFloat() * 2.0f - 1.0f) / 3.0f).toDouble()
            particle(minecraft("happy_villager"), px, y + 0.9, pz, 0.0, random.nextFloat().toDouble(), 0.0)
        }
    }

    private fun creakingHeart(emit: AmbientEmit) = with(emit) {
        if (!session.world.environment.evaluateAtBlock(EnvironmentAttributes.CREAKING_ACTIVE, position)) return
        if (properties.str("creaking_heart_state") == "uprooted") return
        if (random.nextInt(16) != 0) return
        if (Directions.VALUES.all { inTag(neighbour(it), minecraft("pale_oak_logs")) }) sound(minecraft("block.creaking_heart.idle"), x, y, z)
    }

    private fun potentSulfur(emit: AmbientEmit) = with(emit) {
        if ((properties.str("potent_sulfur_state") ?: "dry") == "dry") return
        val above = AmbientEmit.fluid(neighbour(0, 1, 0))
        if (above.kind != FluidKind.WATER || !above.source) return
        repeat(2) { particle(minecraft("sulfur_bubbles"), x + random.nextFloat(), y + 1.0 + random.nextFloat(), z + random.nextFloat(), alwaysVisible = true) }
        if (random.nextInt(10) == 0) sound(minecraft("block.potent_sulfur.noxious_gas"), x, y, z, category = SoundCategories.AMBIENT)
    }

    private fun bubbleColumn(emit: AmbientEmit) = with(emit) {
        if (properties.bool("drag")) {
            particle(minecraft("current_down"), x + 0.5, y + 0.8, z, alwaysVisible = true) { CodecParticleData(it, mapOf("radius" to 0.5f)) }
            if (random.nextInt(200) == 0) sound(minecraft("block.bubble_column.whirlpool_ambient"), x, y, z, 0.2f + random.nextFloat() * 0.2f, 0.9f + random.nextFloat() * 0.15f)
            return
        }
        val bubble = { type: ParticleType -> CodecParticleData(type, mapOf("pop_chance" to 0.5f)) }
        particle(minecraft("bubble_column_up"), x + 0.5, y, z + 0.5, 0.0, 0.04, 0.0, true, bubble)
        particle(minecraft("bubble_column_up"), x + random.nextFloat(), y + random.nextFloat(), z + random.nextFloat(), 0.0, 0.04, 0.0, true, bubble)
        if (random.nextInt(200) == 0) sound(minecraft("block.bubble_column.upwards_ambient"), x, y, z, 0.2f + random.nextFloat() * 0.2f, 0.9f + random.nextFloat() * 0.15f)
    }

    private fun beehive(emit: AmbientEmit) = with(emit) {
        if (properties.int("honey_level") < 5) return
        if (!AmbientEmit.fluid(state).empty) return
        val shared = shared
        if (shared.nextFloat() < 0.3f) return
        val boxes = AmbientEmit.collision(state, position)
        if (AmbientEmit.top(boxes) < 1.0 || inTag(state, AmbientDisplay.IMPERMEABLE)) return
        val bottom = boxes.minOf { it.min.y }
        val py = if (bottom > 0.0) {
            y + bottom - 0.05
        } else {
            val below = neighbour(0, -1, 0)
            val belowTop = AmbientEmit.top(AmbientEmit.collision(below, position.plusY(-1)))
            if (!(belowTop < 1.0 || !AmbientEmit.fullCollision(below)) || !AmbientEmit.fluid(below).empty) return
            y - 0.05
        }
        val px = AmbientDisplay.lerp(shared.nextDouble(), x + boxes.minOf { it.min.x }, x + boxes.maxOf { it.max.x })
        val pz = AmbientDisplay.lerp(shared.nextDouble(), z + boxes.minOf { it.min.z }, z + boxes.maxOf { it.max.z })
        particle(minecraft("dripping_honey"), px, py, pz)
    }
}
