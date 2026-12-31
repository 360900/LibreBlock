/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.data.world

import de.bixilon.kmath.vec.vec3.d.MVec3d
import org.libreblock.data.world.particle.ExplosionParticles
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP.ParticleStatuses
import de.bixilon.kutil.concurrent.lock.RWLock
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.math.simple.DoubleMath.floor
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import org.libreblock.data.Tickable
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.redstone.piston.PistonBlockEntity
import org.libreblock.data.entities.entities.Entity
import org.libreblock.physics.parts.EntityPushPhysics
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.isAir
import org.libreblock.data.registries.blocks.state.normalizeAir
import org.libreblock.data.registries.blocks.survival.BlockSurvival
import org.libreblock.data.registries.blocks.updates.ShapeUpdates
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.audio.AbstractAudioPlayer
import org.libreblock.data.world.audio.MusicManager
import org.libreblock.data.world.audio.SoundInstance
import org.libreblock.data.world.biome.WorldBiomes
import org.libreblock.data.world.border.WorldBorder
import org.libreblock.data.world.breaking.BlockBreakingProgress
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.chunk.light.LightTaskQueue
import org.libreblock.data.world.chunk.light.engine.LightEngine
import org.libreblock.data.world.chunk.light.section.ChunkLightUtil.hasSkyLight
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.chunk.manager.ChunkManager
import org.libreblock.data.world.difficulty.WorldDifficulty
import org.libreblock.data.world.entities.WorldEntities
import org.libreblock.data.world.iterator.WorldIterator
import org.libreblock.data.world.map.WorldMaps
import org.libreblock.data.world.particle.AbstractParticleRenderer
import org.libreblock.gui.rendering.particle.ParticleRandom
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPosition.Companion.clampX
import org.libreblock.data.world.positions.BlockPosition.Companion.clampY
import org.libreblock.data.world.positions.BlockPosition.Companion.clampZ
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.prediction.BlockPredictionTable
import org.libreblock.data.world.time.TickRateManager
import org.libreblock.data.world.time.WorldTime
import org.libreblock.data.world.view.WorldView
import org.libreblock.data.world.environment.DimensionEnvironment
import org.libreblock.data.world.environment.WorldEnvironment
import org.libreblock.data.world.weather.WorldWeather
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketHandleException
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*
import kotlin.math.abs
import kotlin.math.floor

/**
 * Collection of chunks and more
 */
class World(
    val session: PlaySession,
) : Tickable {
    val lock = RWLock.rwlock()
    val random: Random = ParticleRandom()

    /** The level's dedicated sound-seed source (block/client-prediction 22.3). */
    val soundSeeds: Random = Random()
    val biomes = WorldBiomes(this)
    val chunks = ChunkManager(this, 1000)
    val light = LightEngine(this)
    val lightTasks = LightTaskQueue(this)
    val entities = WorldEntities()
    var hardcore by observed(false)
    var dimension: DimensionProperties by observed(DimensionProperties())
    var difficulty: WorldDifficulty? by observed(null)
    var time by observed(WorldTime())
    var weather by observed(WorldWeather.SUNNY)
    var flat = false
    var seaLevel = 63
    val environment = WorldEnvironment(this)
    val view = WorldView(session)
    val border = WorldBorder()
    private var mapsBacking: WorldMaps? = null
    val maps: WorldMaps
        get() = mapsBacking ?: WorldMaps().also { mapsBacking = it }
    val breaking = BlockBreakingProgress()

    var name: ResourceLocation? by observed(null)

    val ticks = TickRateManager()
    val runsNormally get() = ticks.runningNormally

    /** Whether a level was created by `minecraft:login` since entering play. */
    @Volatile
    var loaded = false


    var audio: AbstractAudioPlayer? = null
    var music = MusicManager(session)
    var particle: AbstractParticleRenderer? = null

    /** Pending explosions whose block particles the next level tick samples (spec other/gaps-8 Part 3). */
    val explosions = ExplosionParticles()

    /** Record sounds started by level events 1010, tracked per jukebox block position. */
    val records: MutableMap<BlockPosition, SoundInstance> = mutableMapOf()

    private var predictionsBacking: BlockPredictionTable? = null
    val predictions: BlockPredictionTable
        get() = predictionsBacking ?: BlockPredictionTable(this).also { predictionsBacking = it }

    var neighborShapeUpdater: ((world: World, neighbor: BlockPosition, from: Directions, changed: BlockPosition, state: BlockState?, depth: Int) -> Unit)? = ShapeUpdates.UPDATER


    operator fun get(position: BlockPosition): BlockState? {
        return chunks[position.chunkPosition]?.get(position.inChunkPosition)
    }

    @Deprecated("chunks[position]", ReplaceWith("chunks[position]"))
    operator fun get(position: ChunkPosition): Chunk? {
        return chunks[position]
    }

    fun clear() {
        synchronized(chunks) {
            lock.lock()
            chunks.clear()
            biomes.clearTints()
            predictions.reset()
            time = WorldTime()
            weather = WorldWeather.SUNNY
            ticks.reset()
            environment.reset()
            border.reset()
            records.clear()
            breaking.clear()
            lock.unlock()
        }
        lightTasks.reset()
    }

    /** Level creation by `minecraft:login` or a cross-dimension `minecraft:respawn` (world/time-weather-sync, rules 2 and 12). */
    fun create() {
        loaded = true
        updateTime(0L)
        environment.updateDarkening()
    }

    fun updateTime(age: Long = time.age) {
        val clock = dimension.defaultClock?.let { session.clocks[it] }
        time = WorldTime(age, clock?.total ?: 0L, clock?.paused ?: false)
    }

    /** One running level tick: world age and every clock advance (world/time-weather-sync, rule 6). */
    fun tickTime() {
        val age = time.age + 1L
        session.clocks.advance(age)
        updateTime(age)
    }

    val canHaveWeather get() = dimension.skyLight && !dimension.environment.hasCeiling && name != DimensionEnvironment.END
    val raining get() = canHaveWeather && weather.rain(1.0f).toDouble() > 0.2
    val thundering get() = canHaveWeather && weather.thunder(1.0f).toDouble() > 0.9

    operator fun set(x: Int, y: Int, z: Int, state: BlockState?) = set(BlockPosition(x, y, z), state)

    operator fun set(position: BlockPosition, state: BlockState?) {
        setBlock(position, state)
    }

    fun setBlock(
        position: BlockPosition,
        state: BlockState?,
        playerCaused: Boolean = predictions.isPredicting,
        updateNeighbors: Boolean = predictions.isPredicting,
        neighborDepth: Int = MAX_NEIGHBOR_UPDATE_DEPTH,
    ): Boolean = synchronized(chunks) {
        if (!isValidPosition(position)) return false
        val chunk = chunks[position.chunkPosition] ?: return false
        val normalized = state.normalizeAir()
        val existingSection = chunk[position.sectionHeight]
        if (normalized.isAir() && (existingSection == null || existingSection.blocks.isEmpty)) return false
        val previous = existingSection?.blocks?.get(position.inSectionPosition)
        if (previous == normalized) return false
        val since = chunks.revision
        if (!chunk.setBlock(position.inChunkPosition, normalized, playerCaused)) return false

        if (predictions.isPredicting) {
            val playerPos = session?.player?.physics?.position ?: Vec3d.EMPTY
            predictions.recordWrite(position, previous, playerPos)
        }
        // Air that empties its section reads as canonical air; a listener of the write may still have replaced it.
        val visible = if (normalized.isAir() && chunk[position.sectionHeight]?.blocks?.isEmpty != false) null else normalized
        if (updateNeighbors && neighborDepth > 0 && this[position] == visible) ShapeUpdates.run(this, position, previous, visible, neighborDepth - 1, since)
        return true
    }

    fun applyServerBlockChange(position: BlockPosition, state: BlockState?): Boolean = synchronized(chunks) {
        val normalized = state.normalizeAir()
        if (predictions.intercept(position, normalized)) return false
        return setBlock(position, normalized, playerCaused = false, updateNeighbors = false)
    }

    fun spawnPosition(position: BlockPosition): BlockPosition {
        if (border.isInside(position)) return position
        val x = floor(border.center.x).toInt()
        val z = floor(border.center.y).toInt()
        if (x !in -SPAWN_LIMIT until SPAWN_LIMIT || z !in -SPAWN_LIMIT until SPAWN_LIMIT) return BlockPosition(x.clampX(), seaLevel + 1, z.clampZ())
        val height = chunks[ChunkPosition(x shr 4, z shr 4)]?.heightmaps?.get(MOTION_BLOCKING)?.get(((z and 0x0F) shl 4) or (x and 0x0F)) ?: 0
        return BlockPosition(x, dimension.minY + height, z)
    }

    fun isPositionChangeable(blockPosition: BlockPosition): Boolean {
        if (border.isOutside(blockPosition)) {
            return false
        }
        return isValidPosition(blockPosition)
    }

    fun isValidPosition(position: BlockPosition) = isValidPosition(position.x, position.y, position.z)

    /** In the build height and the valid chunk range (block/client-prediction 26). */
    fun isValidPosition(x: Int, y: Int, z: Int) = y in dimension.minY..dimension.maxY && abs(x shr 4) <= MAX_CHUNK && abs(z shr 4) <= MAX_CHUNK

    fun getBlockEntity(position: BlockPosition): BlockEntity? = synchronized(chunks) {
        if (!isBlockEntityLookupAllowed(position.x shr 4, position.z shr 4, position.y)) return null
        return chunks[position.chunkPosition]?.updateBlockEntity(position.inChunkPosition)
    }

    /** Creates the moving piston entity for a piston move; ordinary block entity lookup never does. */
    fun createMovingPiston(position: BlockPosition): PistonBlockEntity? {
        val chunk = chunks[position.chunkPosition] ?: return null
        val section = chunk[position.sectionHeight] ?: return null
        return section.entities.createMovingPiston(position.inSectionPosition) as? PistonBlockEntity
    }

    fun getBlockEntityOrNull(position: BlockPosition): BlockEntity? {
        return chunks[position.chunkPosition]?.getBlockEntity(position.inChunkPosition)
    }

    /** Marks a block entity change that needs its section redrawn. */
    private var invalidatedBacking: MutableSet<BlockPosition>? = null
    val invalidated: MutableSet<BlockPosition>
        get() = invalidatedBacking ?: java.util.Collections.synchronizedSet(HashSet<BlockPosition>()).also { invalidatedBacking = it }

    fun invalidate(position: BlockPosition) {
        invalidated += position
    }

    fun isBlockEntityLookupAllowed(chunkX: Int, chunkZ: Int, y: Int): Boolean {
        if (chunkX !in -2097061..2097061 || chunkZ !in -2097061..2097061) return false
        return y in dimension.minY..dimension.maxY
    }

    /** The client's neighbour-changed reaction used by the block entity changed step: a comparator that no longer survives is removed (block/survival 69). */
    fun reactToNeighbourChange(position: BlockPosition, state: BlockState) {
        if (state.block.identifier.path != "comparator") return
        if (!BlockSurvival.survives(BlockSurvival.WorldLevel(this), position, state)) this[position] = null
    }

    override fun tick() {
        session.player.totemActivation.tick(paused = false, levelRunsNormally = runsNormally)
        explosions.tick(session.profiles.particle.status == ParticleStatuses.ALL, random, { this[it].isAir() }) { data, position, velocity -> particle?.insert(session, data.type, position, MVec3d(velocity.x, velocity.y, velocity.z), data) }
        if (runsNormally) {
            try {
                border.tick()
            } catch (error: IllegalArgumentException) {
                failBorder(error)
            }
        }
    }

    fun failBorder(error: IllegalArgumentException) {
        session.error = PacketHandleException(error)
        session.connection.disconnect()
    }

    /** Reports a lookup error that reached render or tick code as a packet handling error and disconnects. */
    fun failLookup(error: Throwable) {
        if (session.error == null) session.error = PacketHandleException(error)
        session.connection.disconnect()
    }

    operator fun get(aabb: AABB): WorldIterator {
        return WorldIterator(aabb.positions(), this)
    }

    fun isSpaceEmpty(entity: Entity? = null, aabb: AABB, chunk: Chunk? = null, fluids: Boolean = false, entities: Boolean = false): Boolean {
        // shapes can reach out of their own cell, e.g. fences
        val iterator = WorldIterator(aabb.grow(1.0), this, chunk ?: entity?.physics?.positionInfo?.chunk)
        if (entity == null) return !iterator.hasCollisions(aabb, null, fluids)
        if (iterator.hasCollisions(entity, aabb, fluids)) return false
        if (hasBorderCollision(entity, aabb)) return false
        if (entities && hasEntityCollision(entity, aabb)) return false
        return true
    }

    fun hasBorderCollision(entity: Entity, aabb: AABB) = entity.physics.position.let { hasBorderCollision(it.x, it.z, aabb) }

    /** The world border as a collision shape for a box of an entity at [x], [z] (physics/movement 103 and 112). */
    fun hasBorderCollision(x: Double, z: Double, aabb: AABB): Boolean {
        return try {
            border.isClose(x, z, aabb) && border.shape.intersects(aabb)
        } catch (error: IllegalArgumentException) {
            failBorder(error)
            false
        }
    }

    /** Whether a new boat with the box [aabb] collides with an entity: the collidable and the pushable ones (block/signals-pushable 26.1). */
    fun hasBoatCollision(aabb: AABB): Boolean {
        if (!EntityPushPhysics.hasArea(aabb)) return false
        fun collides(other: Entity) = other.physics.aabb?.intersects(aabb) == true && EntityPushPhysics.isCandidate(null, other, true)
        if (collides(session.player)) return true
        for (other in entities) {
            if (collides(other)) return true
        }
        return false
    }

    private fun hasEntityCollision(entity: Entity, aabb: AABB): Boolean {
        if (!EntityPushPhysics.hasArea(aabb)) return false
        for (other in EntityPushPhysics.candidates(entity, entities, aabb)) {
            if (other.physics.aabb?.intersects(aabb) == true && EntityPushPhysics.isCandidate(entity, other)) return true
        }
        return false
    }

    /** Whether a section overlapped by [aabb] has a positive fluid count and every overlapped chunk is loaded. [around] extends the box to all four sides. */
    fun hasFluid(aabb: AABB, around: Double = 0.0): Boolean {
        val minX = (aabb.min.x - around).floor.clampX() shr 4
        val maxX = (kotlin.math.ceil(aabb.max.x + around).toInt().clampX() - 1) shr 4
        val minZ = (aabb.min.z - around).floor.clampZ() shr 4
        val maxZ = (kotlin.math.ceil(aabb.max.z + around).toInt().clampZ() - 1) shr 4
        val minSection = aabb.min.y.floor.clampY() shr 4
        val maxSection = (kotlin.math.ceil(aabb.max.y).toInt().clampY() - 1) shr 4

        var fluid = false
        for (chunkX in minX..maxX) {
            for (chunkZ in minZ..maxZ) {
                val chunk = chunks[ChunkPosition(chunkX, chunkZ)] ?: return false
                for (sectionHeight in minSection..maxSection) {
                    val section = chunk[sectionHeight] ?: continue
                    if (section.blocks.fluidCount > 0) fluid = true
                }
            }
        }
        return fluid
    }

    fun getLight(position: BlockPosition): LightLevel = light[position]

    fun getBrightness(position: BlockPosition): Float {
        return dimension.ambientLight[getLight(position).brightness(environment.skyDarkening)]
    }

    companion object {
        const val MAX_SIZE = 30_000_000
        const val MAX_SIZEf = MAX_SIZE.toFloat()
        const val MAX_SIZEd = MAX_SIZE.toDouble()
        const val MAX_NEIGHBOR_UPDATE_DEPTH = 512
        const val MAX_VIEW_DISTANCE = 64
        const val MAX_VERTICAL_VIEW_DISTANCE = 12
        const val MAX_CHUNKS_SIZE = MAX_VIEW_DISTANCE * 2 + 1
        private const val SPAWN_LIMIT = 30000000
        private const val MOTION_BLOCKING = 4
        private const val MAX_CHUNK = 2097061
    }
}
