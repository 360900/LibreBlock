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

package org.libreblock.gui.rendering.gui.hud.elements.other.debug

import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.kutil.exception.ExceptionUtil.catchAll
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import org.libreblock.config.KeptFiles
import org.libreblock.config.ParseErrors
import org.libreblock.config.SaveQueue
import org.libreblock.config.SettingsNotices
import org.libreblock.config.profile.storage.ProfileMerge
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.environment.EnvironmentAttribute
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.util.KUtil.toResourceLocation
import org.libreblock.util.json.Jackson
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.File
import java.io.IOException
import java.nio.file.NoSuchFileException

enum class DebugEntryStatus(val serialized: String) {
    ALWAYS_ON("alwaysOn"),
    IN_OVERLAY("inOverlay"),
    NEVER("never"),
    ;

    companion object {
        fun of(name: String) = entries.find { it.serialized == name }
    }
}

/** The registered debug entries of spec ui/debug-overlay, Behavior 1, 4 and 7. */
object DebugEntries {
    val GAME_VERSION = minecraft("game_version")
    val FPS = minecraft("fps")
    val TPS = minecraft("tps")
    val MEMORY = minecraft("memory")
    val DETAILED_MEMORY = minecraft("detailed_memory")
    val SYSTEM_SPECS = minecraft("system_specs")
    val LOOKING_AT_BLOCK_STATE = minecraft("looking_at_block_state")
    val LOOKING_AT_BLOCK_TAGS = minecraft("looking_at_block_tags")
    val LOOKING_AT_FLUID_STATE = minecraft("looking_at_fluid_state")
    val LOOKING_AT_FLUID_TAGS = minecraft("looking_at_fluid_tags")
    val LOOKING_AT_ENTITY = minecraft("looking_at_entity")
    val LOOKING_AT_ENTITY_TAGS = minecraft("looking_at_entity_tags")
    val CHUNK_RENDER_STATS = minecraft("chunk_render_stats")
    val CHUNK_GENERATION_STATS = minecraft("chunk_generation_stats")
    val CHUNK_SOURCE_STATS = minecraft("chunk_source_stats")
    val ENTITY_RENDER_STATS = minecraft("entity_render_stats")
    val PARTICLE_RENDER_STATS = minecraft("particle_render_stats")
    val CHUNK_SECTION_STATUS = minecraft("chunk_section_status")
    val CHUNK_LOAD_STATUS = minecraft("chunk_load_status")
    val PLAYER_POSITION = minecraft("player_position")
    val PLAYER_SECTION_POSITION = minecraft("player_section_position")
    val PLAYER_SPEED = minecraft("player_speed")
    val LIGHT_LEVELS = minecraft("light_levels")
    val LIGHTMAP_TEXTURE = minecraft("lightmap_texture")
    val HEIGHTMAP = minecraft("heightmap")
    val BIOME = minecraft("biome")
    val LOCAL_DIFFICULTY = minecraft("local_difficulty")
    val DAY_COUNT = minecraft("day_count")
    val ENTITY_SPAWN_COUNTS = minecraft("entity_spawn_counts")
    val SOUND_MOOD = minecraft("sound_mood")
    val SOUND_CACHE = minecraft("sound_cache")
    val POST_EFFECTS = minecraft("post_effects")
    val GPU_UTILIZATION = minecraft("gpu_utilization")
    val SIMPLE_PERFORMANCE_IMPACTORS = minecraft("simple_performance_impactors")
    val ENVIRONMENT_ATTRIBUTE = minecraft("environment_attribute")

    val ENTITY_HITBOXES = minecraft("entity_hitboxes")
    val CHUNK_BORDERS = minecraft("chunk_borders")
    val CROSSHAIR_3D = minecraft("3d_crosshair")
    val CHUNK_SECTION_PATHS = minecraft("chunk_section_paths")
    val CHUNK_SECTION_OCTREE = minecraft("chunk_section_octree")
    val CHUNK_SECTION_VISIBILITY = minecraft("chunk_section_visibility")
    val VISUALIZE_ENVIRONMENT_ATTRIBUTE = minecraft("visualize_environment_attribute")
    val STRUCTURES = minecraft("structures")

    val REDUCED = setOf(GAME_VERSION, FPS, TPS, MEMORY, DETAILED_MEMORY, SYSTEM_SPECS, CHUNK_RENDER_STATS, CHUNK_SOURCE_STATS, ENTITY_RENDER_STATS, LIGHTMAP_TEXTURE, SOUND_CACHE, GPU_UTILIZATION, SIMPLE_PERFORMANCE_IMPACTORS, PLAYER_SECTION_POSITION)
    val RENDERERS = listOf(
        ENTITY_HITBOXES, CHUNK_BORDERS, CROSSHAIR_3D, CHUNK_SECTION_PATHS, CHUNK_SECTION_OCTREE,
        minecraft("visualize_water_levels"), minecraft("visualize_heightmap"), minecraft("visualize_collision_boxes"), minecraft("visualize_entity_supporting_blocks"),
        minecraft("visualize_block_light_levels"), minecraft("visualize_sky_light_levels"), minecraft("visualize_solid_faces"), minecraft("visualize_chunks_on_server"),
        minecraft("visualize_sky_light_sections"), CHUNK_SECTION_VISIBILITY, VISUALIZE_ENVIRONMENT_ATTRIBUTE, STRUCTURES,
    )

    val ALL: List<ResourceLocation> = (listOf(
        GAME_VERSION, FPS, TPS, MEMORY, DETAILED_MEMORY, SYSTEM_SPECS, LOOKING_AT_BLOCK_STATE, LOOKING_AT_BLOCK_TAGS, LOOKING_AT_FLUID_STATE, LOOKING_AT_FLUID_TAGS,
        LOOKING_AT_ENTITY, LOOKING_AT_ENTITY_TAGS, CHUNK_RENDER_STATS, CHUNK_GENERATION_STATS, CHUNK_SOURCE_STATS, ENTITY_RENDER_STATS, PARTICLE_RENDER_STATS,
        CHUNK_SECTION_STATUS, CHUNK_LOAD_STATUS, PLAYER_POSITION, PLAYER_SECTION_POSITION, PLAYER_SPEED, LIGHT_LEVELS, LIGHTMAP_TEXTURE, HEIGHTMAP, BIOME,
        LOCAL_DIFFICULTY, DAY_COUNT, ENTITY_SPAWN_COUNTS, SOUND_MOOD, SOUND_CACHE, POST_EFFECTS, GPU_UTILIZATION, SIMPLE_PERFORMANCE_IMPACTORS, ENVIRONMENT_ATTRIBUTE,
    ) + RENDERERS).sortedBy { it.toString() }

    val PRESETS: Map<String, Map<ResourceLocation, DebugEntryStatus>> = mapOf(
        "default" to listOf(CROSSHAIR_3D, GAME_VERSION, TPS, FPS, MEMORY, SYSTEM_SPECS, PLAYER_POSITION, PLAYER_SECTION_POSITION, SIMPLE_PERFORMANCE_IMPACTORS).associateWith { DebugEntryStatus.IN_OVERLAY },
        "performance" to mapOf(FPS to DebugEntryStatus.ALWAYS_ON) + listOf(TPS, GPU_UTILIZATION, MEMORY, SIMPLE_PERFORMANCE_IMPACTORS).associateWith { DebugEntryStatus.IN_OVERLAY },
    )

    fun allowed(entry: ResourceLocation, reduced: Boolean) = !reduced || entry in REDUCED
}

/** Entry statuses, presets and `debug-profile.json` of spec ui/debug-overlay, Behavior 1. */
class DebugEntryOptions(private val file: File? = null) {
    /** The file could not be read, or was damaged and could not be kept. */
    private var blocked = false
    private var damaged = false
    private var content: ByteArray? = null
    private val statuses: MutableMap<ResourceLocation, DebugEntryStatus> = mutableMapOf()
    var profile: String? = null
        private set
    var overlayVisible by observed(false)
    var reduced: () -> Boolean = { false }
    /** Currently selected attribute, null for none, of the environment attribute HUD entry and world visualizer. */
    @Volatile
    var selectedEnvironmentAttribute: EnvironmentAttribute<*>? = null
    var version by observed(0)
        private set

    init {
        if (file == null || !read(file)) load("default", save = damaged) // or the next start finds and reports the same file
    }

    operator fun get(entry: ResourceLocation) = statuses[entry]

    fun statuses(): Map<ResourceLocation, DebugEntryStatus> = statuses.toMap()

    fun isEnabled(entry: ResourceLocation): Boolean {
        val status = statuses[entry] ?: return false
        if (status != DebugEntryStatus.ALWAYS_ON && (status != DebugEntryStatus.IN_OVERLAY || !overlayVisible)) return false
        return DebugEntries.allowed(entry, reduced())
    }

    fun enabled() = DebugEntries.ALL.filter { isEnabled(it) }

    fun load(profile: String, save: Boolean = true) {
        val preset = DebugEntries.PRESETS[profile] ?: return
        statuses.clear()
        statuses += preset
        this.profile = profile
        changed(save)
    }

    operator fun set(entry: ResourceLocation, status: DebugEntryStatus) {
        statuses[entry] = status
        profile = null
        changed(true)
    }

    /** The 3-state shortcut toggle of Behavior 1.7; returns whether the entry is now active. */
    fun toggle(entry: ResourceLocation): Boolean {
        val next = when (statuses[entry]) {
            DebugEntryStatus.ALWAYS_ON -> DebugEntryStatus.NEVER
            DebugEntryStatus.IN_OVERLAY -> if (overlayVisible) DebugEntryStatus.NEVER else DebugEntryStatus.ALWAYS_ON
            DebugEntryStatus.NEVER -> if (overlayVisible) DebugEntryStatus.IN_OVERLAY else DebugEntryStatus.ALWAYS_ON
            null -> DebugEntryStatus.ALWAYS_ON
        }
        this[entry] = next
        return next != DebugEntryStatus.NEVER
    }

    /** The F3+4 lightmap rule of Behavior 5.2. */
    fun toggleLightmap() {
        if (isEnabled(DebugEntries.LIGHTMAP_TEXTURE)) {
            this[DebugEntries.LIGHTMAP_TEXTURE] = DebugEntryStatus.NEVER
            return
        }
        this[DebugEntries.LIGHTMAP_TEXTURE] = DebugEntryStatus.IN_OVERLAY
        overlayVisible = true
    }

    private fun changed(save: Boolean) {
        version++
        if (save) save()
    }

    fun json(): Map<String, Any> {
        profile?.let { return mapOf(DebugProfileFixer.DATA_VERSION to DebugProfileFixer.VERSION, "profile" to it) }
        return mapOf(DebugProfileFixer.DATA_VERSION to DebugProfileFixer.VERSION, "custom" to statuses.entries.sortedBy { it.key.toString() }.associate { it.key.toString() to it.value.serialized })
    }

    /** False when something in [json] is left out. */
    fun read(json: Map<String, Any?>): Boolean {
        statuses.clear()
        val profile = json["profile"] as? String
        if (profile != null && profile in DebugEntries.PRESETS) {
            load(profile, save = false)
            return true
        }
        this.profile = null
        var complete = json["profile"] == null && json["custom"].let { it == null || it is Map<*, *> }
        if (json["profile"] == null) for ((key, value) in json["custom"] as? Map<*, *> ?: emptyMap<Any, Any>()) {
            val status = DebugEntryStatus.of(value.toString())
            if (status == null) complete = false else statuses[key.toString().toResourceLocation()] = status
        }
        changed(false)
        return complete
    }

    private fun read(file: File): Boolean {
        val bytes = try {
            SaveQueue.instance.read(file.toPath())
        } catch (_: NoSuchFileException) {
            return false
        } catch (error: IOException) { // may be healthy
            blocked = true
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not read $file, changes to it are not saved: $error" }
            SettingsNotices += SettingsNotices.Notice(SettingsNotices.UNREADABLE, file.name)
            return false
        }
        content = bytes
        try {
            val complete = read(decode(bytes))
            if (!complete) keep(file, IOException("Some entries can not be read"), SettingsNotices.DROPPED)
            if (damaged) save() // or the next start finds and reports the same file
            return true
        } catch (error: Throwable) {
            keep(file, error, SettingsNotices.BROKEN)
            return false
        }
    }

    private fun keep(file: File, error: Throwable, notice: String) {
        val kept = catchAll { KeptFiles.copy(file.toPath(), ".corrupt") }
        blocked = kept == null
        damaged = kept != null
        Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not read $file. ${if (kept == null) "Changes to it are not saved" else "It was kept as $kept"}: ${ParseErrors.describe(error)}" }
        SettingsNotices += SettingsNotices.Notice(if (kept == null) SettingsNotices.UNREADABLE else notice, (kept ?: file.toPath()).fileName.toString())
    }

    fun save() {
        val file = file ?: return
        if (blocked) return
        try {
            file.parentFile?.mkdirs()
            val bytes = encode(json())
            SaveQueue.instance.save(file.toPath(), bytes, content, { base, own, other -> merge(file, base, own, other) }, done = { if (it != null) failed(it) })
            content = bytes
        } catch (error: Throwable) {
            failed(error)
        }
    }

    private fun encode(value: Map<String, Any>) = Jackson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsBytes(value)

    private fun decode(bytes: ByteArray) =
        Jackson.MAPPER.readValue(bytes, Map::class.java).entries.associateTo(LinkedHashMap<String, Any?>()) { it.key.toString() to it.value }
            .also { DebugProfileFixer.upgrade(it) }

    /** Expand a preset before comparing individual entries. */
    private fun entries(json: Map<String, Any?>): ObjectNode {
        val name = json["profile"] as? String
        val preset = DebugEntries.PRESETS[name]
        val custom = if (name == null) json["custom"] as? Map<*, *> else null
        return Jackson.MAPPER.valueToTree(preset?.mapKeys { it.key.toString() }?.mapValues { it.value.serialized } ?: custom ?: emptyMap<String, String>())
    }

    private fun merge(file: File, base: ByteArray?, own: ByteArray, other: ByteArray?): ByteArray {
        if (other == null) return own
        val theirs = try {
            decode(other)
        } catch (error: Exception) {
            val kept = KeptFiles.copy(file.toPath(), ".corrupt")
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not read $file. It was kept as $kept: ${ParseErrors.describe(error)}" }
            SettingsNotices += SettingsNotices.Notice(SettingsNotices.BROKEN, kept.fileName.toString())
            return own
        }
        val mine = decode(own)
        if ("profile" in mine) return own // choosing a preset replaces the profile
        val before = base?.let { catchAll { decode(it) } } ?: mapOf("profile" to "default")
        val merged = ProfileMerge.merge(entries(before), entries(mine), entries(theirs))
        return encode(mapOf(DebugProfileFixer.DATA_VERSION to DebugProfileFixer.VERSION, "custom" to merged))
    }

    private fun failed(error: Throwable) {
        Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not save $file: $error" }
    }
}
