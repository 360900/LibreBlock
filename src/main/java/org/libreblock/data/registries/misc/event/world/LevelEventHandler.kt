/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.data.registries.misc.event.world

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.nullCast
import org.libreblock.data.Axes
import org.libreblock.data.SoundCategories
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.animal.Parrot
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.blocks.flags.BlockFlags
import org.libreblock.data.registries.blocks.flags.FluidKind
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.BlockProperties.getFacingOrNull
import org.libreblock.data.registries.blocks.properties.VerticalDirections
import org.libreblock.data.registries.blocks.shapes.BlockShapes
import org.libreblock.data.registries.blocks.shapes.ShapeContext
import org.libreblock.data.registries.blocks.shapes.shapeProperties
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.isAir
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.blocks.types.properties.offset.RandomOffsetBlock
import org.libreblock.data.registries.blocks.types.properties.shape.outline.OutlinedBlock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.BucketBehavior
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.particle.data.BlockParticleData
import org.libreblock.data.registries.particle.data.CodecParticleData
import org.libreblock.data.registries.particle.data.ItemParticleData
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.data.registries.particle.data.ParticleDataFactories
import org.libreblock.data.registries.particle.data.SculkChargeParticleData
import org.libreblock.data.registries.particle.data.ShriekParticleData
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.aabb.AABBList
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.registries.sound.BlockSoundSet
import org.libreblock.data.world.audio.SoundAttenuation
import org.libreblock.data.world.audio.SoundInstance
import org.libreblock.data.world.environment.ConfiguredParticle
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPositionUtil.center
import org.libreblock.data.world.positions.BlockPositionUtil.entityPosition
import org.libreblock.data.world.particle.AbstractParticleRenderer
import org.libreblock.gui.rendering.sound.SoundEngine
import org.libreblock.gui.rendering.particle.types.BillboardParticle
import org.libreblock.gui.rendering.particle.types.Particle
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil
import org.libreblock.modding.event.events.NowPlayingEvent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.libreblock.util.KUtil.toResourceLocation
import org.libreblock.util.math.SineTable
import java.util.*
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** Client handling of clientbound level events, see spec `world/level-events`. */
object LevelEventHandler {
    const val RECORD_START = 1010
    const val RECORD_STOP = 1011
    private val GLOBAL = setOf(1023, 1028, 1038)

    private val SMOKE = minecraft("smoke")
    private val LARGE_SMOKE = minecraft("large_smoke")
    private val WHITE_SMOKE = minecraft("white_smoke")
    private val FLAME = minecraft("flame")
    private val SMALL_FLAME = minecraft("small_flame")
    private val SOUL_FIRE_FLAME = minecraft("soul_fire_flame")
    private val COMPOSTER = minecraft("composter")
    private val HAPPY_VILLAGER = minecraft("happy_villager")
    private val CLOUD = minecraft("cloud")
    private val PORTAL = minecraft("portal")
    private val ITEM = minecraft("item")
    private val EFFECT = minecraft("effect")
    private val INSTANT_EFFECT = minecraft("instant_effect")
    private val DRAGON_BREATH = minecraft("dragon_breath")
    private val EXPLOSION = minecraft("explosion")
    private val EXPLOSION_EMITTER = minecraft("explosion_emitter")
    private val DUST_PILLAR = minecraft("dust_pillar")
    private val ELECTRIC_SPARK = minecraft("electric_spark")
    private val WAX_ON = minecraft("wax_on")
    private val WAX_OFF = minecraft("wax_off")
    private val SCRAPE = minecraft("scrape")
    private val SCULK_CHARGE = minecraft("sculk_charge")
    private val SCULK_CHARGE_POP = minecraft("sculk_charge_pop")
    private val SHRIEK = minecraft("shriek")
    private val TRIAL_DETECTION = minecraft("trial_spawner_detection")
    private val TRIAL_DETECTION_OMINOUS = minecraft("trial_spawner_detection_ominous")
    private val VAULT_CONNECTION = minecraft("vault_connection")
    private val EGG_CRACK = minecraft("egg_crack")
    private val TRIAL_OMEN = minecraft("trial_omen")
    private val POOF = minecraft("poof")

    private val DOWN_SPELEOTHEMS = setOf(minecraft("icicle"), minecraft("pointed_dripstone"), minecraft("sulfur_spike"))
    val NO_TERRAIN = setOf(minecraft("fire"), minecraft("soul_fire"), minecraft("barrier"), minecraft("structure_void"))
    val INVISIBLE_RENDER = setOf(
        minecraft("barrier"), minecraft("bubble_column"),
        minecraft("end_gateway"), minecraft("end_portal"), minecraft("light"), minecraft("water"), minecraft("lava"),
        minecraft("structure_void"), minecraft("moving_piston"),
    )
    private val NEIGHBOUR_SPREADERS = setOf(
        minecraft("grass_block"), minecraft("netherrack"), minecraft("crimson_nylium"), minecraft("warped_nylium"),
        minecraft("moss_block"), minecraft("pale_moss_block"),
    )
    private val GROWING = setOf(
        "oak_sapling", "spruce_sapling", "birch_sapling", "jungle_sapling", "acacia_sapling", "cherry_sapling",
        "dark_oak_sapling", "pale_oak_sapling", "poplar_sapling", "mangrove_propagule", "mangrove_leaves", "short_grass",
        "fern", "bush", "red_shrub", "short_dry_grass", "tall_dry_grass", "seagrass", "brown_mushroom", "red_mushroom", "wheat",
        "carrots", "potatoes", "beetroots", "torchflower_crop", "pumpkin_stem", "melon_stem", "glow_lichen", "cocoa",
        "shelf_mushroom", "sunflower", "lilac", "rose_bush", "peony", "pitcher_crop", "sea_pickle", "bamboo_sapling", "bamboo",
        "sweet_berry_bush", "crimson_fungus", "warped_fungus", "azalea", "flowering_azalea", "pink_petals", "wildflowers",
        "big_dripleaf", "big_dripleaf_stem", "small_dripleaf", "rooted_dirt", "pale_moss_carpet", "pale_hanging_moss",
        "firefly_bush", "kelp", "kelp_plant", "weeping_vines", "weeping_vines_plant", "twisting_vines", "twisting_vines_plant",
        "cave_vines", "cave_vines_plant",
    ).map { minecraft(it) }.toSet()
    private val GROWING_BELOW = setOf(minecraft("mangrove_leaves"), minecraft("rooted_dirt"))

    private data class SoundEntry(
        val sound: ResourceLocation,
        val category: SoundCategories,
        val volume: Float,
        val pitch: (Random) -> Float,
    )

    private val SOUNDS = mapOf(
        1000 to SoundEntry(minecraft("block.dispenser.dispense"), SoundCategories.BLOCK, 1.0f) { 1.0f },
        1001 to SoundEntry(minecraft("block.dispenser.fail"), SoundCategories.BLOCK, 1.0f) { 1.2f },
        1009 to SoundEntry(minecraft("block.fire.extinguish"), SoundCategories.BLOCK, 0.5f) { 2.6f + 0.8f * it.triangle() },
        1015 to SoundEntry(minecraft("entity.ghast.warn"), SoundCategories.HOSTILE, 10.0f) { 1.0f + 0.2f * it.triangle() },
        1016 to SoundEntry(minecraft("entity.ghast.shoot"), SoundCategories.HOSTILE, 10.0f) { 1.0f + 0.2f * it.triangle() },
        1017 to SoundEntry(minecraft("entity.ender_dragon.shoot"), SoundCategories.HOSTILE, 10.0f) { 1.0f + 0.2f * it.triangle() },
        1018 to SoundEntry(minecraft("entity.blaze.shoot"), SoundCategories.HOSTILE, 2.0f) { 1.0f + 0.2f * it.triangle() },
        1019 to SoundEntry(minecraft("entity.zombie.attack_wooden_door"), SoundCategories.HOSTILE, 2.0f) { 1.0f + 0.2f * it.triangle() },
        1020 to SoundEntry(minecraft("entity.zombie.attack_iron_door"), SoundCategories.HOSTILE, 2.0f) { 1.0f + 0.2f * it.triangle() },
        1021 to SoundEntry(minecraft("entity.zombie.break_wooden_door"), SoundCategories.HOSTILE, 2.0f) { 1.0f + 0.2f * it.triangle() },
        1022 to SoundEntry(minecraft("entity.wither.break_block"), SoundCategories.HOSTILE, 2.0f) { 1.0f + 0.2f * it.triangle() },
        1024 to SoundEntry(minecraft("entity.wither.shoot"), SoundCategories.HOSTILE, 2.0f) { 1.0f + 0.2f * it.triangle() },
        1025 to SoundEntry(minecraft("entity.bat.takeoff"), SoundCategories.NEUTRAL, 0.05f) { 1.0f + 0.2f * it.triangle() },
        1026 to SoundEntry(minecraft("entity.zombie.infect"), SoundCategories.HOSTILE, 2.0f) { 1.0f + 0.2f * it.triangle() },
        1027 to SoundEntry(minecraft("entity.zombie_villager.converted"), SoundCategories.HOSTILE, 2.0f) { 1.0f + 0.2f * it.triangle() },
        1029 to SoundEntry(minecraft("block.anvil.destroy"), SoundCategories.BLOCK, 1.0f) { 0.9f + 0.1f * it.nextFloat() },
        1030 to SoundEntry(minecraft("block.anvil.use"), SoundCategories.BLOCK, 1.0f) { 0.9f + 0.1f * it.nextFloat() },
        1031 to SoundEntry(minecraft("block.anvil.land"), SoundCategories.BLOCK, 0.3f) { 0.9f + 0.1f * it.nextFloat() },
        1033 to SoundEntry(minecraft("block.chorus_flower.grow"), SoundCategories.BLOCK, 1.0f) { 1.0f },
        1034 to SoundEntry(minecraft("block.chorus_flower.death"), SoundCategories.BLOCK, 1.0f) { 1.0f },
        1035 to SoundEntry(minecraft("block.brewing_stand.brew"), SoundCategories.BLOCK, 1.0f) { 1.0f },
        1039 to SoundEntry(minecraft("entity.phantom.bite"), SoundCategories.HOSTILE, 0.3f) { 0.9f + 0.1f * it.nextFloat() },
        1040 to SoundEntry(minecraft("entity.zombie.converted_to_drowned"), SoundCategories.HOSTILE, 2.0f) { 1.0f + 0.2f * it.triangle() },
        1041 to SoundEntry(minecraft("entity.husk.converted_to_zombie"), SoundCategories.HOSTILE, 2.0f) { 1.0f + 0.2f * it.triangle() },
        1042 to SoundEntry(minecraft("block.grindstone.use"), SoundCategories.BLOCK, 1.0f) { 0.9f + 0.1f * it.nextFloat() },
        1043 to SoundEntry(minecraft("item.book.page_turn"), SoundCategories.BLOCK, 1.0f) { 0.9f + 0.1f * it.nextFloat() },
        1044 to SoundEntry(minecraft("block.smithing_table.use"), SoundCategories.BLOCK, 1.0f) { 0.9f + 0.1f * it.nextFloat() },
        1045 to SoundEntry(minecraft("block.pointed_dripstone.land"), SoundCategories.BLOCK, 2.0f) { 0.9f + 0.1f * it.nextFloat() },
        1046 to SoundEntry(minecraft("block.pointed_dripstone.drip_lava_into_cauldron"), SoundCategories.BLOCK, 2.0f) { 0.9f + 0.1f * it.nextFloat() },
        1047 to SoundEntry(minecraft("block.pointed_dripstone.drip_water_into_cauldron"), SoundCategories.BLOCK, 2.0f) { 0.9f + 0.1f * it.nextFloat() },
        1048 to SoundEntry(minecraft("entity.skeleton.converted_to_stray"), SoundCategories.HOSTILE, 2.0f) { 1.0f + 0.2f * it.triangle() },
        1049 to SoundEntry(minecraft("block.crafter.craft"), SoundCategories.BLOCK, 1.0f) { 1.0f },
        1050 to SoundEntry(minecraft("block.crafter.fail"), SoundCategories.BLOCK, 1.0f) { 1.0f },
        1052 to SoundEntry(minecraft("block.sulfur_spike.land"), SoundCategories.BLOCK, 2.0f) { 0.9f + 0.1f * it.nextFloat() },
        1053 to SoundEntry(minecraft("entity.splash_potion.break"), SoundCategories.NEUTRAL, 1.0f) { 0.9f + 0.1f * it.nextFloat() },
        1054 to SoundEntry(minecraft("entity.splash_potion.break"), SoundCategories.NEUTRAL, 1.0f) { 0.9f + 0.1f * it.nextFloat() },
        1055 to SoundEntry(minecraft("block.icicle.land"), SoundCategories.BLOCK, 2.0f) { 0.9f + 0.1f * it.nextFloat() },
        1056 to SoundEntry(minecraft("entity.zombie.converted_to_frostbite"), SoundCategories.HOSTILE, 2.0f) { 0.9f + 0.1f * it.nextFloat() },
        1057 to SoundEntry(minecraft("entity.frostbite.converted_to_zombie"), SoundCategories.HOSTILE, 2.0f) { 0.9f + 0.1f * it.nextFloat() },
        1058 to SoundEntry(minecraft("entity.drowned.converted_to_zombie"), SoundCategories.HOSTILE, 2.0f) { 1.0f + 0.2f * it.triangle() },
        1501 to SoundEntry(minecraft("block.lava.extinguish"), SoundCategories.BLOCK, 0.5f) { 2.6f + 0.8f * it.triangle() },
        1502 to SoundEntry(minecraft("block.redstone_torch.burnout"), SoundCategories.BLOCK, 0.5f) { 2.6f + 0.8f * it.triangle() },
        1503 to SoundEntry(minecraft("block.end_portal_frame.fill"), SoundCategories.BLOCK, 1.0f) { 1.0f },
        2006 to SoundEntry(minecraft("entity.dragon_fireball.explode"), SoundCategories.HOSTILE, 1.0f) { 0.9f + 0.1f * it.nextFloat() },
        3000 to SoundEntry(minecraft("block.end_gateway.spawn"), SoundCategories.BLOCK, 10.0f) { 0.7f * (1.0f + 0.2f * it.triangle()) },
        3001 to SoundEntry(minecraft("entity.ender_dragon.growl"), SoundCategories.HOSTILE, 64.0f) { 0.8f + 0.3f * it.nextFloat() },
        3007 to SoundEntry(minecraft("block.sculk_shrieker.shriek"), SoundCategories.BLOCK, 2.0f) { 0.6f + 0.4f * it.nextFloat() },
    )

    private fun Random.triangle(): Float = nextFloat() - nextFloat()

    fun handle(session: PlaySession, eventId: Int, position: BlockPosition, data: Int, global: Boolean) {
        if (global) {
            if (eventId in GLOBAL) globalEvent(session, eventId, position)
            return
        }
        if (eventId in GLOBAL) return
        when (eventId) {
            RECORD_START -> recordStart(session, position, data)
            RECORD_STOP -> recordStop(session, position)
            1032 -> portalTravel(session)
            1500 -> composter(session, position, data)
            1501 -> lavaExtinguish(session, position)
            1502 -> redstoneTorchBurnout(session, position)
            1503 -> endPortalFrameFill(session, position)
            1504 -> dripstone(session, position)
            1505 -> boneMeal(session, position, data)
            2000 -> smokeDirection(session, position, data, SMOKE)
            2001 -> blockDestroyed(session, position, data, true)
            2002 -> potionParticles(session, position, data, EFFECT, false)
            2003 -> enderEyeParticles(session, position)
            2004 -> smokeFlame(session, position)
            2006 -> dragonBreath(session, position, data)
            2007 -> potionParticles(session, position, data, INSTANT_EFFECT, false)
            2008 -> explosion(session, position)
            2009 -> cloud(session, position)
            2010 -> smokeDirection(session, position, data, WHITE_SMOKE)
            2011, 2012 -> happyVillager(session, position, data)
            2013 -> dustPillar(session, position, data)
            2014 -> blockDestroyed(session, position, data, false)
            2015, 2016, 2017 -> portalTeleport(session, eventId, position, data, false)
            2018 -> portalTeleport(session, eventId, position, data, true)
            2019, 2020 -> blockBreakFaces(session, position, data, eventId)
            3000 -> endGateway(session, position)
            3001 -> playSound(session, SOUNDS[3001]!!, position.center)
            3002 -> electricSpark(session, position, data)
            3003 -> faceParticles(session, position, WAX_ON, 3, 5, 0.55)
            3004 -> faceParticles(session, position, WAX_OFF, 3, 5, 0.55)
            3005 -> faceParticles(session, position, SCRAPE, 3, 5, 0.55)
            3006 -> sculkCharge(session, position, data)
            3007 -> shriek(session, position)
            3008 -> brush(session, position, data)
            3009 -> faceParticles(session, position, EGG_CRACK, 3, 6, 0.55)
            3011 -> trialSpawnParticles(session, position, data, null)
            3012 -> trialSpawnParticles(session, position, data, minecraft("block.trial_spawner.spawn_mob"))
            3013 -> trialDetection(session, position, data, TRIAL_DETECTION, minecraft("block.trial_spawner.detect_player"))
            3014 -> trialEject(session, position, true)
            3015 -> vault(session, position, data)
            3016 -> vaultDeactivate(session, position, data)
            3017 -> trialEject(session, position, false)
            3018 -> poof(session, position)
            3019 -> trialDetection(session, position, data, TRIAL_DETECTION_OMINOUS, minecraft("block.trial_spawner.detect_player"))
            3020 -> ominousActivate(session, position, data)
            3021 -> trialSpawnParticles(session, position, data, minecraft("block.trial_spawner.spawn_item"))
            else -> SOUNDS[eventId]?.let { playSound(session, it, position.center) }
        }
    }

    private fun camera(session: PlaySession): Vec3d? = session.world.environment.camera()

    private fun globalEvent(session: PlaySession, eventId: Int, position: BlockPosition) {
        val camera = camera(session) ?: return
        val center = position.center
        val delta = center - camera
        val length = delta.length()
        val unit = if (length < 0.00000999999974737875) Vec3d.EMPTY else delta / length * 2.0
        val soundPosition = camera + unit
        val (sound, volume) = when (eventId) {
            1023 -> minecraft("entity.wither.spawn") to 1.0f
            1028 -> minecraft("entity.ender_dragon.death") to 5.0f
            else -> minecraft("block.end_portal.spawn") to 1.0f
        }
        playSound(session, sound, SoundCategories.HOSTILE, soundPosition, volume, 1.0f, false)
    }

    private fun playSound(
        session: PlaySession,
        entry: SoundEntry,
        position: Vec3d,
        distanceDelay: Boolean = false,
        attenuation: SoundAttenuation = SoundAttenuation.LINEAR,
    ) = playSound(session, entry.sound, entry.category, position, entry.volume, entry.pitch(session.world.random), distanceDelay, attenuation)

    private fun playSound(
        session: PlaySession,
        sound: ResourceLocation,
        category: SoundCategories,
        position: Vec3d,
        volume: Float,
        pitch: Float,
        distanceDelay: Boolean = false,
        attenuation: SoundAttenuation = SoundAttenuation.LINEAR,
    ) {
        val delay = if (distanceDelay) distanceDelay(session, position) else 0
        val seed = session.world.random.nextLong()
        session.world.audio?.playLevel(sound, position, category, volume, pitch, attenuation, delay, seed)
    }

    private fun distanceDelay(session: PlaySession, position: Vec3d): Int {
        val camera = camera(session) ?: return 0
        return SoundEngine.distanceDelay(Vec3dUtil.distance2(position, camera))
    }

    private fun recordStart(session: PlaySession, position: BlockPosition, data: Int) {
        val song = session.registries.jukeboxSong.getOrNull(data) ?: return
        stopTracked(session, position)
        val sound = SoundInstance.record(song.soundEvent, position)
        session.world.records[position] = sound
        session.world.audio?.play(sound)
        session.events.fire(NowPlayingEvent(session, song.translatedDescription(session.language)))
        notifyEntities(session, position) { it.setJukebox(position, true) }
    }

    private fun recordStop(session: PlaySession, position: BlockPosition) {
        stopTracked(session, position)
        notifyEntities(session, position) { it.setJukebox(position, false) }
    }

    private fun stopTracked(session: PlaySession, position: BlockPosition) {
        val previous = session.world.records.remove(position) ?: return
        session.world.audio?.stop(previous)
    }

    private fun notifyEntities(session: PlaySession, position: BlockPosition, notify: (Parrot) -> Unit) {
        val box = AABB(position.x - 3.0, position.y - 3.0, position.z - 3.0, position.x + 4.0, position.y + 4.0, position.z + 4.0)
        for (entity in session.world.entities) {
            if (entity !is LivingEntity) continue
            if (entity is PlayerEntity && entity.gamemode == Gamemodes.SPECTATOR) continue
            val aabb = entity.physics.aabb ?: continue
            if (!aabb.intersects(box)) continue
            (entity as? Parrot)?.let(notify)
        }
    }

    private fun portalTravel(session: PlaySession) {
        val pitch = 0.8f + 0.4f * session.world.random.nextFloat()
        session.world.audio?.playLevel(minecraft("block.portal.travel"), Vec3d.EMPTY, SoundCategories.AMBIENT, 0.25f, pitch, SoundAttenuation.NONE)
    }

    private fun composter(session: PlaySession, position: BlockPosition, data: Int) {
        val sound = if (data > 0) minecraft("block.composter.fill_success") else minecraft("block.composter.fill")
        playSound(session, sound, SoundCategories.BLOCK, position.center, 1.0f, 1.0f)
        val type = type(session, COMPOSTER) ?: return
        val state = session.world[position]
        val boxes = if (state == null) emptyList() else boxes(outline(session, position, state))
        val maxY = boxes.filter { it.min.x <= 0.5 && it.max.x > 0.5 && it.min.z <= 0.5 && it.max.z > 0.5 }.maxOfOrNull { it.max.y } ?: Double.NEGATIVE_INFINITY
        val h = maxY + 0.03125
        val random = session.world.random
        repeat(10) {
            val gx = random.nextGaussian()
            val gy = random.nextGaussian()
            val gz = random.nextGaussian()
            val x = position.x + 0.1875 + 0.625 * random.nextFloat()
            val y = position.y + h + random.nextFloat() * (1.0 - h)
            val z = position.z + 0.1875 + 0.625 * random.nextFloat()
            insert(session, type, Vec3d(x, y, z), MVec3d(0.02 * gx, 0.02 * gy, 0.02 * gz))
        }
    }

    private fun lavaExtinguish(session: PlaySession, position: BlockPosition) {
        playSound(session, SOUNDS[1501]!!, position.center)
        val type = type(session, LARGE_SMOKE) ?: return
        val random = session.world.random
        repeat(8) { insert(session, type, Vec3d(position.x + random.nextDouble(), position.y + 1.2, position.z + random.nextDouble()), MVec3d()) }
    }

    private fun redstoneTorchBurnout(session: PlaySession, position: BlockPosition) {
        playSound(session, SOUNDS[1502]!!, position.center)
        val type = type(session, SMOKE) ?: return
        val random = session.world.random
        repeat(5) {
            val x = position.x + random.nextDouble() * 0.6 + 0.2
            val y = position.y + random.nextDouble() * 0.6 + 0.2
            val z = position.z + random.nextDouble() * 0.6 + 0.2
            insert(session, type, Vec3d(x, y, z), MVec3d())
        }
    }

    private fun endPortalFrameFill(session: PlaySession, position: BlockPosition) {
        playSound(session, SOUNDS[1503]!!, position.center)
        val type = type(session, SMOKE) ?: return
        val random = session.world.random
        repeat(16) {
            val x = position.x + (5.0 + 6.0 * random.nextDouble()) / 16.0
            val z = position.z + (5.0 + 6.0 * random.nextDouble()) / 16.0
            insert(session, type, Vec3d(x, position.y + 0.8125, z), MVec3d())
        }
    }

    private fun dripstone(session: PlaySession, position: BlockPosition) {
        val state = session.world[position] ?: return
        if (state.block.identifier !in DOWN_SPELEOTHEMS || state.getOrNull(BlockProperties.VERTICAL_DIRECTION) != VerticalDirections.DOWN) return
        val (particle, _) = dripstoneDrip(session, position, state) ?: return
        val type = type(session, particle.type) ?: return
        insert(session, type, dripstonePoint(position, state), MVec3d(), ParticleDataFactories.fromOptions(session, type, particle.options))
    }

    /** The drip particle of a hanging speleothem tip and whether the fluid above its root is a source, or `null` without a root. */
    internal fun dripstoneDrip(session: PlaySession, position: BlockPosition, state: BlockState): Pair<ConfiguredParticle, Boolean>? {
        var root: BlockPosition? = null
        for (offset in 1..10) {
            val above = BlockPosition(position.x, position.y + offset, position.z)
            if (!session.world.isValidPosition(above)) {
                root = above
                break
            }
            val aboveState = session.world[above]
            if (aboveState == null || aboveState.block.identifier != state.block.identifier) {
                root = above
                break
            }
            if (aboveState.getOrNull(BlockProperties.VERTICAL_DIRECTION) != VerticalDirections.DOWN) return null
        }
        val foundRoot = root ?: return null
        val above = BlockPosition(foundRoot.x, foundRoot.y + 1, foundRoot.z)
        val aboveState = session.world[above]
        val content = aboveState?.stateFlags?.fluid
        val fluid = when {
            aboveState?.block?.identifier == minecraft("mud") -> if (waterEvaporates(session, above)) FluidKind.NONE else FluidKind.WATER
            else -> content?.kind ?: FluidKind.NONE
        }
        val source = fluid != FluidKind.NONE && (aboveState?.block?.identifier == minecraft("mud") || content?.source == true)
        val particle = when (fluid) {
            FluidKind.LAVA -> ConfiguredParticle(minecraft("dripping_dripstone_lava"))
            FluidKind.WATER -> ConfiguredParticle(minecraft("dripping_dripstone_water"))
            FluidKind.NONE, FluidKind.OTHER -> defaultDripstoneParticle(session, above)
        }
        return particle to source
    }

    internal fun dripstonePoint(position: BlockPosition, state: BlockState): Vec3d {
        val off = (state.block as? RandomOffsetBlock)?.getShapeOffset(position) ?: Vec3d.EMPTY
        return Vec3d(position.x + 0.5 + off.x, position.y + 0.25, position.z + 0.5 + off.z)
    }

    private fun waterEvaporates(session: PlaySession, position: BlockPosition) = session.world.environment.evaluateAtBlock(EnvironmentAttributes.WATER_EVAPORATES, position)

    private fun defaultDripstoneParticle(session: PlaySession, position: BlockPosition) = session.world.environment.evaluateAtBlock(EnvironmentAttributes.DEFAULT_DRIPSTONE_PARTICLE, position)

    private fun boneMeal(session: PlaySession, position: BlockPosition, data: Int) {
        val state = session.world[position]
        val block = state?.block
        if (block != null) {
            if (block.identifier in NEIGHBOUR_SPREADERS) {
                neighbourHappy(session, BlockPosition(position.x, position.y + 1, position.z), data * 3)
            } else if (block.identifier in GROWING) {
                growingHappy(session, if (block.identifier in GROWING_BELOW) BlockPosition(position.x, position.y - 1, position.z) else position, data)
            } else if (block.identifier == minecraft("water")) {
                neighbourHappy(session, position, data * 3)
            }
        }
        playSound(session, minecraft("item.bone_meal.use"), SoundCategories.BLOCK, position.center, 1.0f, 1.0f)
    }

    private fun neighbourHappy(session: PlaySession, origin: BlockPosition, count: Int) {
        if (count <= 0) return
        val type = type(session, HAPPY_VILLAGER) ?: return
        val random = session.world.random
        repeat(count) {
            val gx = random.nextGaussian()
            val gy = random.nextGaussian()
            val gz = random.nextGaussian()
            val x = origin.x + 0.5 - 3.0 + 6.0 * random.nextDouble()
            val y = origin.y + random.nextDouble()
            val z = origin.z + 0.5 - 3.0 + 6.0 * random.nextDouble()
            if (session.world[BlockPosition(floor(x).toInt(), floor(y).toInt() - 1, floor(z).toInt())].isAir()) return@repeat
            insert(session, type, Vec3d(x, y, z), MVec3d(0.02 * gx, 0.02 * gy, 0.02 * gz))
        }
    }

    private fun growingHappy(session: PlaySession, origin: BlockPosition, count: Int) {
        if (count <= 0) return
        val type = type(session, HAPPY_VILLAGER) ?: return
        val state = session.world[origin]
        val height = if (state.isAir()) 1.0 else maxY(session, origin, state)
        val random = session.world.random
        repeat(count) {
            val gx = random.nextGaussian()
            val gy = random.nextGaussian()
            val gz = random.nextGaussian()
            val x = origin.x + 0.5 - 0.5 + random.nextDouble()
            val y = origin.y + height * random.nextDouble()
            val z = origin.z + 0.5 - 0.5 + random.nextDouble()
            insert(session, type, Vec3d(x, y, z), MVec3d(0.02 * gx, 0.02 * gy, 0.02 * gz))
        }
    }

    private fun happyVillager(session: PlaySession, position: BlockPosition, data: Int) {
        if (data <= 0) return
        val type = type(session, HAPPY_VILLAGER) ?: return
        val state = session.world[position]
        val height = if (state.isAir()) 1.0 else maxY(session, position, state)
        val random = session.world.random
        repeat(data) {
            val gx = random.nextGaussian()
            val gy = random.nextGaussian()
            val gz = random.nextGaussian()
            val x = position.x + random.nextDouble()
            val y = position.y + random.nextDouble() * height
            val z = position.z + random.nextDouble()
            insert(session, type, Vec3d(x, y, z), MVec3d(0.02 * gx, 0.02 * gy, 0.02 * gz))
        }
    }

    private fun smokeDirection(session: PlaySession, position: BlockPosition, data: Int, particle: ResourceLocation) {
        val type = type(session, particle) ?: return
        val direction = Directions.VALUES[abs(data % 6)]
        val nx = direction.x.toDouble()
        val ny = direction.y.toDouble()
        val nz = direction.z.toDouble()
        val random = session.world.random
        repeat(10) {
            val p = 0.01 + 0.2 * random.nextDouble()
            val x = position.x + 0.6 * nx + 0.5 + 0.01 * nx + (random.nextDouble() - 0.5) * 0.5 * nz
            val y = position.y + 0.6 * ny + 0.5 + 0.01 * ny + (random.nextDouble() - 0.5) * 0.5 * ny
            val z = position.z + 0.6 * nz + 0.5 + 0.01 * nz + (random.nextDouble() - 0.5) * 0.5 * nx
            val velocity = MVec3d(p * nx + 0.01 * random.nextGaussian(), p * ny + 0.01 * random.nextGaussian(), p * nz + 0.01 * random.nextGaussian())
            insert(session, type, Vec3d(x, y, z), velocity)
        }
    }

    private fun blockDestroyed(session: PlaySession, position: BlockPosition, data: Int, sound: Boolean) {
        val state = session.registries.blockState.getOrNull(data) ?: return
        if (state.isAir()) return
        if (sound) BlockSoundSet.of(session.registries, state).destroy()?.let { playSound(session, it.sound, SoundCategories.BLOCK, position.center, it.volume, it.pitch) }
        destroyParticles(session, position, state)
    }

    private fun potionParticles(session: PlaySession, position: BlockPosition, data: Int, particle: ResourceLocation, instant: Boolean) {
        val random = session.world.random
        val itemType = type(session, ITEM)
        val item = session.registries.item[minecraft("splash_potion")]
        if (itemType != null && item != null) {
            val template = ItemStackTemplate(session.registries.item.getId(item), 1, ItemComponents.EMPTY)
            val itemData = ItemParticleData(template, ItemStack(item), itemType)
            repeat(8) {
                val velocity = MVec3d(0.15 * random.nextGaussian(), 0.2 * random.nextDouble(), 0.15 * random.nextGaussian())
                insert(session, itemType, position.entityPosition, velocity, itemData)
            }
        }
        val type = type(session, particle) ?: return
        val red = ((data shr 16) and 0xFF) / 255.0f
        val green = ((data shr 8) and 0xFF) / 255.0f
        val blue = (data and 0xFF) / 255.0f
        repeat(100) {
            val d = 4.0 * random.nextDouble()
            val angle = 2.0 * PI * random.nextDouble()
            val vx = cos(angle) * d
            val vy = 0.01 + 0.5 * random.nextDouble()
            val vz = sin(angle) * d
            val brightness = 0.75f + 0.25f * random.nextFloat()
            val particleData = CodecParticleData(type, mapOf("color" to -1, "power" to d.toFloat()))
            insert(session, type, Vec3d(position.x + 0.5 + 0.1 * vx, position.y + 0.3, position.z + 0.5 + 0.1 * vz), MVec3d(vx, vy, vz), particleData) {
                (it as? BillboardParticle)?.color(red * brightness, green * brightness, blue * brightness)
            }
        }
    }

    private fun enderEyeParticles(session: PlaySession, position: BlockPosition) {
        val random = session.world.random
        val itemType = type(session, ITEM)
        val item = session.registries.item[minecraft("ender_eye")]
        if (itemType != null && item != null) {
            val template = ItemStackTemplate(session.registries.item.getId(item), 1, ItemComponents.EMPTY)
            val data = ItemParticleData(template, ItemStack(item), itemType)
            repeat(8) { insert(session, itemType, position.entityPosition, MVec3d(0.15 * random.nextGaussian(), 0.2 * random.nextDouble(), 0.15 * random.nextGaussian()), data) }
        }
        val type = type(session, PORTAL) ?: return
        var angle = 0.0
        while (angle < 2.0 * PI) {
            val px = position.x + 0.5 + 5.0 * cos(angle)
            val pz = position.z + 0.5 + 5.0 * sin(angle)
            val p = Vec3d(px, position.y - 0.4, pz)
            insert(session, type, p, MVec3d(-5.0 * cos(angle), 0.0, -5.0 * sin(angle)))
            insert(session, type, p, MVec3d(-7.0 * cos(angle), 0.0, -7.0 * sin(angle)))
            angle += PI / 20.0
        }
    }

    private fun smokeFlame(session: PlaySession, position: BlockPosition) {
        val smoke = type(session, SMOKE) ?: return
        val flame = type(session, FLAME) ?: return
        val random = session.world.random
        repeat(20) {
            val x = position.x + 0.5 + (random.nextDouble() - 0.5) * 2.0
            val y = position.y + 0.5 + (random.nextDouble() - 0.5) * 2.0
            val z = position.z + 0.5 + (random.nextDouble() - 0.5) * 2.0
            val p = Vec3d(x, y, z)
            insert(session, smoke, p, MVec3d())
            insert(session, flame, p, MVec3d())
        }
    }

    private fun dragonBreath(session: PlaySession, position: BlockPosition, data: Int) {
        val type = type(session, DRAGON_BREATH) ?: return
        val random = session.world.random
        repeat(200) {
            val d = 4.0f * random.nextFloat()
            val angle = 2.0f * PI.toFloat() * random.nextFloat()
            val cos = SineTable.cos(angle.toDouble())
            val sin = SineTable.sin(angle.toDouble())
            val vx = cos * d
            val vz = sin * d
            val vy = 0.01 + 0.5 * random.nextDouble()
            val particleData = CodecParticleData(type, mapOf("power" to d))
            insert(session, type, Vec3d(position.x + 0.1 * vx, position.y + 0.3, position.z + 0.1 * vz), MVec3d(vx.toDouble(), vy, vz.toDouble()), particleData)
        }
        if (data == 1) playSound(session, SOUNDS[2006]!!, position.center)
    }

    private fun explosion(session: PlaySession, position: BlockPosition) {
        val type = type(session, EXPLOSION) ?: return
        insert(session, type, position.center, MVec3d())
    }

    private fun cloud(session: PlaySession, position: BlockPosition) {
        val type = type(session, CLOUD) ?: return
        val random = session.world.random
        repeat(8) { insert(session, type, Vec3d(position.x + random.nextDouble(), position.y + 1.2, position.z + random.nextDouble()), MVec3d()) }
    }

    private fun dustPillar(session: PlaySession, position: BlockPosition, data: Int) {
        val state = session.world[position]?.takeUnless { it.isAir() }
        val type = type(session, DUST_PILLAR) ?: return
        if (data <= 0) return
        val count = data.toFloat()
        val random = session.world.random
        val create = state != null && state.block.identifier !in NO_TERRAIN && state.block.identifier != minecraft("moving_piston")
        var index = 0
        val first = count / 3.0f
        while (index.toFloat() < first) {
            val x = position.x + 0.5 + 0.5 * random.nextGaussian()
            val y = position.y + 0.5 + 0.5
            val z = position.z + 0.5 + 0.5 * random.nextGaussian()
            val vx = 0.2f.toDouble() * random.nextGaussian()
            val vy = 0.2f.toDouble() * random.nextGaussian()
            val vz = 0.2f.toDouble() * random.nextGaussian()
            insert(session, type, Vec3d(x, y, z), MVec3d(vx, vy, vz), if (state == null) type.default() else BlockParticleData(state, type), create = create)
            index++
        }
        val second = count / 1.5f
        var secondIndex = 0
        while (secondIndex.toFloat() < second) {
            val angle = secondIndex.toDouble()
            val x = position.x + 0.5 + 3.5 * cos(angle) + 0.5 * random.nextGaussian()
            val y = position.y + 0.5 + 0.5
            val z = position.z + 0.5 + 3.5 * sin(angle) + 0.5 * random.nextGaussian()
            val vx = 0.05f.toDouble() * random.nextGaussian()
            val vy = 0.05f.toDouble() * random.nextGaussian()
            val vz = 0.05f.toDouble() * random.nextGaussian()
            insert(session, type, Vec3d(x, y, z), MVec3d(vx, vy, vz), if (state == null) type.default() else BlockParticleData(state, type), create = create)
            secondIndex += 1
        }
    }

    private fun portalTeleport(session: PlaySession, eventId: Int, position: BlockPosition, data: Int, modern: Boolean) {
        val radii = when (eventId) {
            2015 -> intArrayOf(16, 8, 16)
            2016 -> intArrayOf(8, 8, 8)
            else -> intArrayOf(127, 127, 127)
        }
        val destination = BlockPosition(
            position.x + ((data shr 16 and 0xFF) - radii[0]),
            position.y + ((data shr 8 and 0xFF) - radii[1]),
            position.z + ((data and 0xFF) - radii[2]),
        )
        val type = type(session, PORTAL) ?: return
        val random = session.world.random
        repeat(128) {
            val r = random.nextDouble()
            val qx = destination.x + (position.x - destination.x) * r
            val qy = destination.y + (position.y - destination.y) * r
            val qz = destination.z + (position.z - destination.z) * r
            val vx = (random.nextFloat() - 0.5f) * 0.2f
            val vy = (random.nextFloat() - 0.5f) * 0.2f
            val vz = (random.nextFloat() - 0.5f) * 0.2f
            val x: Double
            val y: Double
            val z: Double
            if (modern) {
                x = qx + (random.nextDouble() - 0.5) * 1.2000000476837158
                y = qy + random.nextDouble() * 2.9000000953674316
                z = qz + (random.nextDouble() - 0.5) * 1.2000000476837158
            } else {
                x = qx + (random.nextDouble() - 0.5) + 0.5
                y = qy + random.nextDouble() - 0.5
                z = qz + (random.nextDouble() - 0.5) + 0.5
            }
            insert(session, type, Vec3d(x, y, z), MVec3d(vx.toDouble(), vy.toDouble(), vz.toDouble()))
        }
    }

    private fun blockBreakFaces(session: PlaySession, position: BlockPosition, data: Int, event: Int) {
        val state = session.world[position] ?: return
        if (state.isAir()) return
        val direction = Directions.VALUES[data.coerceIn(0, 5)]
        if (event == 2020) BlockSoundSet.of(session.registries, state).hit()?.let { session.world.audio?.playLevel(it.sound, position.center, SoundCategories.BLOCK, it.volume, it.pitch) }
        terrainFace(session, position, state, direction, true)
    }

    /** The single terrain particle of levels events 2019 and 2020 and of the local breaking start, spec `rendering/particles` rule 7. */
    fun terrainFace(session: PlaySession, position: BlockPosition, state: BlockState, direction: Directions, event: Boolean = false) {
        if (state.isAir() || state.block.identifier in INVISIBLE_RENDER || state.block.identifier in NO_TERRAIN) return
        val boxes = boxes(outline(session, position, state))
        if (boxes.isEmpty()) {
            if (event) throw IllegalStateException("Cannot spawn level event block particles: empty shape at $position")
            return
        }
        val min = Vec3d(boxes.minOf { it.min.x }, boxes.minOf { it.min.y }, boxes.minOf { it.min.z })
        val max = Vec3d(boxes.maxOf { it.max.x }, boxes.maxOf { it.max.y }, boxes.maxOf { it.max.z })
        val random = session.world.random
        val ux = random.nextDouble()
        val uy = random.nextDouble()
        val uz = random.nextDouble()
        var x = 0.0
        var y = 0.0
        var z = 0.0
        when (direction.axis) {
            Axes.X -> {
                x = if (direction.negative) position.x + min.x - 0.10000000149011612 else position.x + max.x + 0.10000000149011612
                y = position.y + uy * (max.y - min.y - 0.20000000298023224) + 0.10000000149011612 + min.y
                z = position.z + uz * (max.z - min.z - 0.20000000298023224) + 0.10000000149011612 + min.z
            }
            Axes.Y -> {
                y = if (direction.negative) position.y + min.y - 0.10000000149011612 else position.y + max.y + 0.10000000149011612
                x = position.x + ux * (max.x - min.x - 0.20000000298023224) + 0.10000000149011612 + min.x
                z = position.z + uz * (max.z - min.z - 0.20000000298023224) + 0.10000000149011612 + min.z
            }
            Axes.Z -> {
                z = if (direction.negative) position.z + min.z - 0.10000000149011612 else position.z + max.z + 0.10000000149011612
                x = position.x + ux * (max.x - min.x - 0.20000000298023224) + 0.10000000149011612 + min.x
                y = position.y + uy * (max.y - min.y - 0.20000000298023224) + 0.10000000149011612 + min.y
            }
        }
        val type = type(session, minecraft("block")) ?: return
        insert(session, type, Vec3d(x, y, z), MVec3d(), BlockParticleData(state, type), direct = true) {
            if (it !is BillboardParticle) return@insert
            it.power(0.2f)
            it.quadSize *= 0.6f
            it.scale(0.6f)
        }
    }

    private fun endGateway(session: PlaySession, position: BlockPosition) {
        val type = type(session, EXPLOSION_EMITTER) ?: return
        insert(session, type, position.center, MVec3d(), alwaysVisible = true, override = true)
        playSound(session, SOUNDS[3000]!!, position.center)
    }

    private fun electricSpark(session: PlaySession, position: BlockPosition, data: Int) {
        val type = type(session, ELECTRIC_SPARK) ?: return
        val random = session.world.random
        if (data in 0..2) {
            val axis = Axes.VALUES[data]
            repeat(10 + random.nextInt(10)) {
                val xs = random.nextDouble()
                val ys = random.nextDouble()
                val zs = random.nextDouble()
                val speed = (random.nextDouble() - 0.5) * 2.0
                val x = position.x + 0.5 + if (axis == Axes.X) xs - 0.5 else (xs - 0.5) * 0.25
                val y = position.y + 0.5 + if (axis == Axes.Y) ys - 0.5 else (ys - 0.5) * 0.25
                val z = position.z + 0.5 + if (axis == Axes.Z) zs - 0.5 else (zs - 0.5) * 0.25
                val velocity = when (axis) {
                    Axes.X -> MVec3d(speed, 0.0, 0.0)
                    Axes.Y -> MVec3d(0.0, speed, 0.0)
                    Axes.Z -> MVec3d(0.0, 0.0, speed)
                }
                insert(session, type, Vec3d(x, y, z), velocity)
            }
            return
        }
        for (direction in Directions.VALUES) faceParticles(session, position, type, 3, 5, 0.55, direction)
    }

    private fun faceParticles(session: PlaySession, position: BlockPosition, particle: ResourceLocation, min: Int, max: Int, step: Double) {
        val type = type(session, particle) ?: return
        for (direction in Directions.VALUES) faceParticles(session, position, type, min, max, step, direction)
    }

    private fun faceParticles(session: PlaySession, position: BlockPosition, type: ParticleType, min: Int, max: Int, step: Double, direction: Directions) {
        val random = session.world.random
        repeat(min + random.nextInt(max - min + 1)) {
            val speed = DoubleArray(3) { (random.nextDouble() - 0.5) }
            val a = random.nextDouble()
            val b = random.nextDouble()
            val u = a - 0.5
            val v = b - 0.5
            var x = 0.0
            var y = 0.0
            var z = 0.0
            when (direction.axis) {
                Axes.X -> {
                    x = position.x + 0.5 + (if (direction.negative) -step else step)
                    y = position.y + 0.5 + u
                    z = position.z + 0.5 + v
                }
                Axes.Y -> {
                    y = position.y + 0.5 + (if (direction.negative) -step else step)
                    x = position.x + 0.5 + u
                    z = position.z + 0.5 + v
                }
                Axes.Z -> {
                    z = position.z + 0.5 + (if (direction.negative) -step else step)
                    x = position.x + 0.5 + u
                    y = position.y + 0.5 + v
                }
            }
            val velocity = MVec3d(if (direction.axis == Axes.X) 0.0 else speed[0], if (direction.axis == Axes.Y) 0.0 else speed[1], if (direction.axis == Axes.Z) 0.0 else speed[2])
            insert(session, type, Vec3d(x, y, z), velocity)
        }
    }

    private fun sculkCharge(session: PlaySession, position: BlockPosition, data: Int) {
        val count = data shr 6
        val faces = data and 0x3F
        val random = session.world.random
        val sound = minecraft("block.sculk.charge")
        if (count > 0) {
            val probability = random.nextFloat()
            if (probability < 0.3f + 0.1f * count) {
                val volume = 0.15f + 0.02f * count * count * random.nextFloat()
                val pitch = 0.4f + 0.3f * count * random.nextFloat()
                playSound(session, sound, SoundCategories.BLOCK, position.center, volume, pitch)
            }
            val type = type(session, SCULK_CHARGE) ?: return
            val directions: List<Directions> = if (faces == 0) Directions.VALUES.toList() else Directions.VALUES.filter { faces and (1 shl it.ordinal) != 0 }
            for (direction in directions) {
                val faceCount = random.nextInt(count + 1)
                for (i in 0 until faceCount) {
                    val speed = DoubleArray(3) { -0.004999999888241291 + random.nextDouble() * 0.009999999776482582 }
                    val a = random.nextDouble() - 0.5
                    val b = random.nextDouble() - 0.5
                    val rotation = if (faces == 0) {
                        if (direction == Directions.DOWN) PI.toFloat() else 0.0f
                    } else {
                        if (direction == Directions.UP) PI.toFloat() else 0.0f
                    }
                    val faceStep = if (faces == 0) (if (direction.axis == Axes.Y) 0.65 else 0.57) else 0.35
                    var x = 0.0
                    var y = 0.0
                    var z = 0.0
                    when (direction.axis) {
                        Axes.X -> {
                            x = position.x + 0.5 + (if (direction.negative) -faceStep else faceStep)
                            y = position.y + 0.5 + a
                            z = position.z + 0.5 + b
                        }
                        Axes.Y -> {
                            y = position.y + 0.5 + (if (direction.negative) -faceStep else faceStep)
                            x = position.x + 0.5 + a
                            z = position.z + 0.5 + b
                        }
                        Axes.Z -> {
                            z = position.z + 0.5 + (if (direction.negative) -faceStep else faceStep)
                            x = position.x + 0.5 + a
                            y = position.y + 0.5 + b
                        }
                    }
                    val velocity = MVec3d(if (direction.axis == Axes.X) 0.0 else speed[0], if (direction.axis == Axes.Y) 0.0 else speed[1], if (direction.axis == Axes.Z) 0.0 else speed[2])
                    val particleData = SculkChargeParticleData(rotation, type)
                    insert(session, type, Vec3d(x, y, z), velocity, particleData)
                }
            }
            return
        }
        playSound(session, sound, SoundCategories.BLOCK, position.center, 1.0f, 1.0f)
        val type = type(session, SCULK_CHARGE_POP) ?: return
        val state = session.world[position]
        val full = state != null && BlockFlags.full(session.world, position, state)
        val spread = if (full) 0.45f else 0.25f
        repeat(if (full) 40 else 20) {
            val rx = 2.0f * random.nextFloat() - 1.0f
            val ry = 2.0f * random.nextFloat() - 1.0f
            val rz = 2.0f * random.nextFloat() - 1.0f
            val x = position.x + 0.5 + (spread * rx).toDouble()
            val y = position.y + 0.5 + (spread * ry).toDouble()
            val z = position.z + 0.5 + (spread * rz).toDouble()
            insert(session, type, Vec3d(x, y, z), MVec3d((0.07f * rx).toDouble(), (0.07f * ry).toDouble(), (0.07f * rz).toDouble()))
        }
    }

    private fun shriek(session: PlaySession, position: BlockPosition) {
        val type = type(session, SHRIEK) ?: return
        repeat(10) { delay ->
            insert(session, type, position.center, MVec3d(), ShriekParticleData(delay * 5, type))
        }
        val state = session.world[position]
        if (state?.getOrNull(BlockProperties.WATERLOGGED) == true) return
        playSound(session, SOUNDS[3007]!!, position.center)
    }

    private fun brush(session: PlaySession, position: BlockPosition, data: Int) {
        val state = session.registries.blockState.getOrNull(data) ?: return
        val sound = when (state.block.identifier) {
            minecraft("suspicious_sand") -> minecraft("item.brush.brushing.sand")
            minecraft("suspicious_gravel") -> minecraft("item.brush.brushing.gravel")
            else -> null
        }
        if (sound != null) playSound(session, sound, SoundCategories.PLAYER, position.center, 1.0f, 1.0f)
        destroyParticles(session, position, state)
    }

    private fun flame(data: Int): ResourceLocation = when (data) {
        0 -> FLAME
        1 -> SOUL_FIRE_FLAME
        2 -> throw IllegalStateException("Invalid trial flame data $data")
        else -> FLAME
    }

    private fun trialSpawnParticles(session: PlaySession, position: BlockPosition, data: Int, sound: ResourceLocation?) {
        if (sound != null) playSound(session, sound, SoundCategories.BLOCK, position.center, 1.0f, 1.0f + 0.2f * session.world.random.triangle(), true)
        val flame = flame(data)
        val smoke = type(session, SMOKE) ?: return
        val flameType = type(session, flame) ?: return
        val random = session.world.random
        val p = Vec3d.EMPTY
        repeat(20) {
            val x = position.x + 0.5 + (random.nextDouble() - 0.5) * 2.0
            val y = position.y + 0.5 + (random.nextDouble() - 0.5) * 2.0
            val z = position.z + 0.5 + (random.nextDouble() - 0.5) * 2.0
            val point = Vec3d(x, y, z)
            insert(session, smoke, point, MVec3d())
            insert(session, flameType, point, MVec3d())
        }
    }

    /** 3013/3019 particle count, in 32-bit signed arithmetic. */
    fun trialDetectionCount(data: Int): Int = 30 + 5 * minOf(data, 10)

    private fun trialDetection(session: PlaySession, position: BlockPosition, data: Int, particle: ResourceLocation, sound: ResourceLocation) {
        playSound(session, sound, SoundCategories.BLOCK, position.center, 1.0f, 1.0f + 0.2f * session.world.random.triangle(), true)
        val type = type(session, particle) ?: return
        val random = session.world.random
        val count = trialDetectionCount(data)
        repeat(count) {
            val xOffset = random.nextFloat()
            val zOffset = random.nextFloat()
            val yOffset = random.nextFloat()
            val x = position.x + 0.5 + 0.65 * (2.0 * xOffset - 1.0)
            val z = position.z + 0.5 + 0.65 * (2.0 * zOffset - 1.0)
            val y = position.y + 0.1 + 0.8 * yOffset
            insert(session, type, Vec3d(x, y, z), MVec3d())
        }
    }

    private fun trialEject(session: PlaySession, position: BlockPosition, sound: Boolean) {
        if (sound) playSound(session, minecraft("block.trial_spawner.eject_item"), SoundCategories.BLOCK, position.center, 1.0f, 1.0f + 0.2f * session.world.random.triangle(), true)
        val small = type(session, SMALL_FLAME) ?: return
        val smoke = type(session, SMOKE) ?: return
        val random = session.world.random
        repeat(20) {
            val x = position.x + 0.4 + 0.2 * random.nextDouble()
            val y = position.y + 0.4 + 0.2 * random.nextDouble()
            val z = position.z + 0.4 + 0.2 * random.nextDouble()
            val gx = random.nextGaussian()
            val gy = random.nextGaussian()
            val gz = random.nextGaussian()
            insert(session, small, Vec3d(x, y, z), MVec3d(0.02 * gx, 0.02 * gy, 0.005 * gz))
            insert(session, smoke, Vec3d(x, y, z), MVec3d(0.02 * gx, 0.02 * gy, 0.02 * gz))
        }
    }

    private fun vault(session: PlaySession, position: BlockPosition, data: Int) {
        val vault = session.world.getBlockEntityOrNull(position) as? org.libreblock.data.entities.block.vault.VaultBlockEntity ?: return
        val random = session.world.random
        val state = session.world[position]
        val facing = state?.getFacingOrNull() ?: Directions.NORTH
        val keyhole = Vec3d(position.x + 0.5 + 0.5 * facing.x, position.y + 1.75, position.z + 0.5 + 0.5 * facing.z)
        val type = type(session, VAULT_CONNECTION)
        if (type != null) {
            for (uuid in vault.shared.connectedPlayers) {
                val player = session.world.entities[uuid] as? PlayerEntity ?: continue
                val playerPosition = player.physics.position
                val blockPosition = player.physics.positionInfo.position
                val dx = (blockPosition.x - position.x).toDouble()
                val dy = (blockPosition.y - position.y).toDouble()
                val dz = (blockPosition.z - position.z).toDouble()
                val range = vault.shared.range
                if (dx * dx + dy * dy + dz * dz > range * range) continue
                val aabb = player.physics.aabb ?: continue
                val halfHeight = ((aabb.max.y - aabb.min.y).toFloat() / 2.0f).toDouble()
                val target = Vec3d(playerPosition.x, playerPosition.y + halfHeight, playerPosition.z)
                repeat(2 + random.nextInt(4)) {
                    val jx = random.nextFloat()
                    val jy = random.nextFloat()
                    val jz = random.nextFloat()
                    val velocity = MVec3d(target.x - keyhole.x + (jx - 0.5), target.y - keyhole.y + (jy - 0.5), target.z - keyhole.z + (jz - 0.5))
                    insert(session, type, keyhole, velocity)
                }
            }
        }
        val smoke = type(session, SMOKE)
        val flameType = type(session, if (data == 0) SMALL_FLAME else SOUL_FIRE_FLAME)
        if (smoke != null && flameType != null) {
            repeat(20) {
                val x = position.x + (random.nextDouble() * 0.8 + 0.1)
                val y = position.y + (random.nextDouble() * 0.5 + 0.25)
                val z = position.z + (random.nextDouble() * 0.8 + 0.1)
                val point = Vec3d(x, y, z)
                insert(session, smoke, point, MVec3d())
                insert(session, flameType, point, MVec3d())
            }
        }
        playSound(session, minecraft("block.vault.activate"), SoundCategories.BLOCK, position.center, 1.0f, 1.0f + 0.2f * session.world.random.triangle(), true)
    }

    private fun vaultDeactivate(session: PlaySession, position: BlockPosition, data: Int) {
        val type = type(session, if (data == 0) SMALL_FLAME else SOUL_FIRE_FLAME) ?: return
        val random = session.world.random
        repeat(20) {
            val x = position.x + (random.nextDouble() * (0.6 - 0.4) + 0.4)
            val y = position.y + (random.nextDouble() * (0.6 - 0.4) + 0.4)
            val z = position.z + (random.nextDouble() * (0.6 - 0.4) + 0.4)
            val gx = random.nextGaussian()
            val gy = random.nextGaussian()
            val gz = random.nextGaussian()
            insert(session, type, Vec3d(x, y, z), MVec3d(0.02 * gx, 0.02 * gy, 0.02 * gz))
        }
        playSound(session, minecraft("block.vault.deactivate"), SoundCategories.BLOCK, position.center, 1.0f, 1.0f + 0.2f * session.world.random.triangle(), true)
    }

    private fun poof(session: PlaySession, position: BlockPosition) {
        val type = type(session, POOF) ?: return
        val random = session.world.random
        repeat(10) {
            val gx = random.nextGaussian()
            val gy = random.nextGaussian()
            val gz = random.nextGaussian()
            val x = position.x + random.nextDouble()
            val y = position.y + random.nextDouble()
            val z = position.z + random.nextDouble()
            insert(session, type, Vec3d(x, y, z), MVec3d(0.02 * gx, 0.02 * gy, 0.02 * gz))
        }
        playSound(session, minecraft("block.cobweb.place"), SoundCategories.BLOCK, position.center, 1.0f, 1.0f + 0.2f * session.world.random.triangle(), true)
    }

    private fun ominousActivate(session: PlaySession, position: BlockPosition, data: Int) {
        playSound(session, minecraft("block.trial_spawner.ominous_activate"), SoundCategories.BLOCK, position.center, if (data == 0) 0.3f else 1.0f, 1.0f + 0.2f * session.world.random.triangle(), true)
        val detection = type(session, TRIAL_DETECTION_OMINOUS)
        val random = session.world.random
        if (detection != null) repeat(30) {
            val xOffset = random.nextFloat()
            val zOffset = random.nextFloat()
            val yOffset = random.nextFloat()
            val x = position.x + 0.5 + 0.65 * (2.0 * xOffset - 1.0)
            val z = position.z + 0.5 + 0.65 * (2.0 * zOffset - 1.0)
            val y = position.y + 0.1 + 0.8 * yOffset
            insert(session, detection, Vec3d(x, y, z), MVec3d())
        }
        val omen = type(session, TRIAL_OMEN) ?: return
        val flame = type(session, SOUL_FIRE_FLAME) ?: return
        repeat(20) {
            val x = position.x + 0.5 + (random.nextDouble() - 0.5) * 2.0
            val y = position.y + 0.5 + (random.nextDouble() - 0.5) * 2.0
            val z = position.z + 0.5 + (random.nextDouble() - 0.5) * 2.0
            val gx = random.nextGaussian()
            val gy = random.nextGaussian()
            val gz = random.nextGaussian()
            val point = Vec3d(x, y, z)
            val velocity = MVec3d(0.02 * gx, 0.02 * gy, 0.02 * gz)
            insert(session, omen, point, velocity)
            insert(session, flame, point, velocity)
        }
    }

    private fun destroyParticles(session: PlaySession, position: BlockPosition, state: BlockState) {
        if (state.isAir() || state.block.identifier in NO_TERRAIN) return
        val type = type(session, minecraft("block")) ?: return
        val boxes = boxes(outline(session, position, state))
        for (box in unionBoxes(boxes)) {
            val wx = (box.max.x - box.min.x).coerceAtMost(1.0)
            val wy = (box.max.y - box.min.y).coerceAtMost(1.0)
            val wz = (box.max.z - box.min.z).coerceAtMost(1.0)
            val nx = maxOf(2, ceil(wx / 0.25).toInt())
            val ny = maxOf(2, ceil(wy / 0.25).toInt())
            val nz = maxOf(2, ceil(wz / 0.25).toInt())
            for (x in 0 until nx) for (y in 0 until ny) for (z in 0 until nz) {
                val ax = (x + 0.5) / nx
                val ay = (y + 0.5) / ny
                val az = (z + 0.5) / nz
                val particlePosition = Vec3d(position.x + (ax * wx + box.min.x), position.y + (ay * wy + box.min.y), position.z + (az * wz + box.min.z))
                insert(session, type, particlePosition, MVec3d(ax - 0.5, ay - 0.5, az - 0.5), BlockParticleData(state, type), direct = true)
            }
        }
    }

    private fun unionBoxes(boxes: List<AABB>): List<AABB> {
        if (boxes.isEmpty()) return emptyList()
        val xs = boxes.flatMap { listOf(it.min.x, it.max.x) }.distinct().sorted()
        val ys = boxes.flatMap { listOf(it.min.y, it.max.y) }.distinct().sorted()
        val zs = boxes.flatMap { listOf(it.min.z, it.max.z) }.distinct().sorted()
        val covered = Array(xs.size - 1) { Array(ys.size - 1) { BooleanArray(zs.size - 1) } }
        fun full(x: Int, y: Int, z: Int): Boolean {
            val cx = (xs[x] + xs[x + 1]) / 2.0
            val cy = (ys[y] + ys[y + 1]) / 2.0
            val cz = (zs[z] + zs[z + 1]) / 2.0
            return boxes.any { cx > it.min.x && cx < it.max.x && cy > it.min.y && cy < it.max.y && cz > it.min.z && cz < it.max.z }
        }
        val result = mutableListOf<AABB>()
        for (y in 0 until ys.size - 1) for (x in 0 until xs.size - 1) for (z in 0 until zs.size - 1) {
            if (covered[x][y][z] || !full(x, y, z)) continue
            var z2 = z
            while (z2 + 1 < zs.size - 1 && !covered[x][y][z2 + 1] && full(x, y, z2 + 1)) z2++
            var x2 = x
            widen@ while (x2 + 1 < xs.size - 1) {
                for (zz in z..z2) if (covered[x2 + 1][y][zz] || !full(x2 + 1, y, zz)) break@widen
                x2++
            }
            var y2 = y
            grow@ while (y2 + 1 < ys.size - 1) {
                for (xx in x..x2) for (zz in z..z2) if (covered[xx][y2 + 1][zz] || !full(xx, y2 + 1, zz)) break@grow
                y2++
            }
            for (xx in x..x2) for (yy in y..y2) for (zz in z..z2) covered[xx][yy][zz] = true
            result += AABB(xs[x], ys[y], zs[z], xs[x2 + 1], ys[y2 + 1], zs[z2 + 1])
        }
        return result
    }

    /** Inserts an ordinary particle through the shared particle insertion rules. */
    fun insertParticle(session: PlaySession, type: ParticleType, position: Vec3d, velocity: MVec3d) = insert(session, type, position, velocity)

    /** Inserts a particle a predicted use spawns; a forced one (campfire douse smoke) is shown whatever the particle setting and distance. */
    fun insertParticle(session: PlaySession, particle: BucketBehavior.SpawnedParticle) {
        val type = session.registries.particleType[particle.type] ?: return
        insert(session, type, particle.position, MVec3d(particle.velocity.x, particle.velocity.y, particle.velocity.z), alwaysVisible = particle.forced, override = if (particle.forced) true else null)
    }

    internal fun insert(
        session: PlaySession,
        type: ParticleType,
        position: Vec3d,
        velocity: MVec3d,
        data: ParticleData = type.default(),
        alwaysVisible: Boolean = false,
        direct: Boolean = false,
        create: Boolean = true,
        override: Boolean? = null,
        configure: ((Particle) -> Unit)? = null,
    ): Particle? {
        val renderer = session.world.particle ?: return null
        if (!direct && !AbstractParticleRenderer.admit(session, type, position, alwaysVisible, override == true, !alwaysVisible || override != null)) return null
        return if (create) renderer.spawn(session, type, position, velocity, data, configure) else null
    }

    internal fun type(session: PlaySession, identifier: ResourceLocation): ParticleType? = session.registries.particleType[identifier]

    private fun outline(session: PlaySession, position: BlockPosition, state: BlockState): Shape {
        val block = state.block
        if (block is OutlinedBlock) {
            val context = ShapeContext.EMPTY.with(session.world.getBlockEntityOrNull(position))
            val shape = BlockShapes[block.identifier]?.outline(state.shapeProperties(), position, context, offset = true) ?: block.getOutlineShape(state)
            if (shape != null) return shape
        }
        return org.libreblock.data.registries.shapes.EmptyShape
    }

    private fun boxes(shape: Shape): List<AABB> = when (shape) {
        is AABB -> listOf(shape)
        is AABBList -> shape.aabbs.toList()
        else -> emptyList()
    }

    private fun maxY(session: PlaySession, position: BlockPosition, state: BlockState): Double =
        boxes(outline(session, position, state)).maxOfOrNull { it.max.y } ?: Double.NEGATIVE_INFINITY
}
