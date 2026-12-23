/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.singleplayer.creation

import org.libreblock.data.registries.FeatureFlags
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.gamerule.GameRules
import org.libreblock.singleplayer.CreationSettings
import org.libreblock.singleplayer.SingleplayerWorld
import org.libreblock.singleplayer.WorldRecreation

/** The choices of the Create New World screen and their effective values (spec ui/world-create statements 3, 15, 16, 19 to 23, 66 and 76 to 85). */
class WorldCreation(defaultName: String, recreation: WorldRecreation? = null, private val random: () -> Long = WorldSeed::random) {
    enum class Mode(val key: String) { SURVIVAL("survival"), HARDCORE("hardcore"), CREATIVE("creative") }

    /** The overworld generator of the selected dimensions. */
    sealed interface Overworld {
        data class Noise(val preset: ResourceLocation) : Overworld
        data class Flat(val settings: FlatSettings) : Overworld
        data class Fixed(val biome: ResourceLocation) : Overworld
        data object Debug : Overworld
        data object Custom : Overworld
    }

    /** Enabled and disabled pack ids and the enabled features (statement 2). */
    data class DataConfiguration(val enabled: List<String>, val disabled: List<String>, val features: Set<ResourceLocation>)

    /** The world types the button cycles through: [normal], or [extended] while Alt is held. */
    data class Types(val normal: List<ResourceLocation>, val extended: List<ResourceLocation>) {
        fun list(alternate: Boolean) = if (alternate) extended else normal

        companion object {
            val DEFAULT = Types(DEFAULT_TYPES, ALTERNATE_TYPES)
        }
    }

    var types = Types.DEFAULT
        private set
    val recreated = recreation != null
    var name = recreation?.name ?: defaultName
    var mode = when (recreation?.gameMode) {
        "hardcore" -> Mode.HARDCORE
        "creative" -> Mode.CREATIVE
        else -> Mode.SURVIVAL
    }
    var difficulty = recreation?.difficulty?.takeIf { it in DIFFICULTIES } ?: "normal"
    var allowCommandsChoice: Boolean? = recreation?.allowCommands
    var seedText = recreation?.seed ?: ""
        set(value) {
            field = value
            seed = WorldSeed.parse(value, random)
        }
    var seed = WorldSeed.parse(seedText, random)
        private set
    var generateStructures = recreation?.generateStructures ?: true
    var bonusChest = recreation?.bonusChest ?: false

    /** The loaded `minecraft:flat` preset's own settings object, shared by every choice of Superflat (statement 39). */
    var flatPreset = FlatSettings.default()
        private set
    var worldType: ResourceLocation? = NORMAL
        private set
    var worldTypeIndex = 0
        private set
    private var storedDimensions: Map<String, Map<*, *>> = emptyMap()

    /** The dimensions of the flat and single biome presets the packs replace. */
    private var presets: Map<ResourceLocation, Map<String, Map<*, *>>> = emptyMap()
    var overworld: Overworld = Overworld.Noise(NORMAL)

    /** The selected dimensions, ordered overworld, nether, end, then others. */
    val dimensions: Map<String, Map<*, *>>
        get() {
            val current = overworld
            if (current is Overworld.Custom) return ordered(storedDimensions)
            val existing = storedDimensions[OVERWORLD] ?: return ordered(storedDimensions)
            val result = LinkedHashMap(storedDimensions)
            when (current) {
                is Overworld.Flat -> result[OVERWORLD] = existing + ("generator" to mapOf("type" to "minecraft:flat", "settings" to current.settings.data()))
                is Overworld.Fixed -> result[OVERWORLD] = existing + ("generator" to mapOf(
                    "type" to "minecraft:noise",
                    "settings" to "minecraft:overworld",
                    "biome_source" to mapOf("type" to "minecraft:fixed", "biome" to current.biome.toString()),
                ))
                else -> return ordered(storedDimensions)
            }
            return ordered(result)
        }

    var configuration = recreation?.let { DataConfiguration(it.enabledPacks, it.disabledPacks, it.features.map { feature -> ResourceLocation.of(feature) }.toSet().ifEmpty { setOf(FeatureFlags.VANILLA) }) } ?: DEFAULT_CONFIGURATION

    /** The creation game rules, defaults of every enabled rule (statement 3) or the old world's (statement 84). */
    var rules: Map<GameRules.Rule, Any> = GameRules.enabled(configuration.features).associateWith { rule -> recreation?.gameRules?.get(rule.identifier.toString())?.let { rule.value(it) } ?: rule.default }

    init {
        recreation?.let { applyRecreation(it) }
    }

    private fun applyRecreation(recreation: WorldRecreation) {
        val generator = recreation.generator
        val saved = recreation.dimensions
        when (generator?.get("type")) {
            "minecraft:flat" -> {
                worldType = FLAT
                storedDimensions = saved
                overworld = Overworld.Flat(flat(generator["settings"] as? Map<*, *>))
            }
            "minecraft:debug" -> selectWorldType(DEBUG)
            "minecraft:noise" -> selectWorldType(NORMAL)
            else -> {
                worldType = null
                storedDimensions = saved
                overworld = Overworld.Custom
            }
        }
        worldTypeIndex = types.normal.indexOf(worldType)
    }

    val debug get() = overworld == Overworld.Debug
    val hardcore get() = !debug && mode == Mode.HARDCORE

    /** Statement 15. */
    val shownMode get() = if (debug) "spectator" else mode.key
    val effectiveDifficulty get() = if (hardcore) "hard" else difficulty
    val allowCommands get() = when {
        debug -> true
        hardcore -> false
        else -> allowCommandsChoice ?: (mode == Mode.CREATIVE)
    }
    val effectiveStructures get() = !debug && generateStructures
    val effectiveBonusChest get() = !debug && !hardcore && bonusChest

    /** Statements 16, 18, 20 and 22. */
    val modeActive get() = !debug
    val difficultyActive get() = !hardcore
    val allowCommandsActive get() = !debug && !hardcore
    val structuresActive get() = !debug
    val bonusChestActive get() = !debug && !hardcore
    val worldTypeActive get() = worldType != null
    val customizeActive get() = !debug && (worldType == FLAT || worldType == SINGLE_BIOME)

    fun nextMode(back: Boolean = false) = Mode.entries[Math.floorMod(mode.ordinal + if (back) -1 else 1, Mode.entries.size)]

    fun cycleMode(back: Boolean) {
        mode = nextMode(back)
    }

    fun nextDifficulty(back: Boolean = false) = DIFFICULTIES[Math.floorMod(DIFFICULTIES.indexOf(effectiveDifficulty) + if (back) -1 else 1, DIFFICULTIES.size)]

    fun cycleDifficulty(back: Boolean) {
        difficulty = nextDifficulty(back)
    }

    fun toggleAllowCommands() {
        allowCommandsChoice = !allowCommands
    }

    fun toggleStructures() {
        generateStructures = !effectiveStructures
    }

    fun toggleBonusChest() {
        bonusChest = !effectiveBonusChest
    }

    /** Moves the stored index by one in the normal list, or in the extended list while Alt is held. */
    fun cycleWorldType(back: Boolean, alternate: Boolean) {
        val list = types.list(alternate)
        if (list.isEmpty()) return
        worldTypeIndex = Math.floorMod(worldTypeIndex + if (back) -1 else 1, list.size)
        selectWorldType(list[worldTypeIndex])
    }

    /** The world type one forward step would choose. */
    fun nextWorldType(alternate: Boolean): ResourceLocation? {
        val list = types.list(alternate)
        if (list.isEmpty()) return worldType
        return list[Math.floorMod(worldTypeIndex + 1, list.size)]
    }

    /** Statement 21. */
    fun selectWorldType(type: ResourceLocation) {
        worldType = type
        storedDimensions = presets[type].orEmpty()
        overworld = when (type) {
            FLAT -> Overworld.Flat(flatPreset)
            SINGLE_BIOME -> Overworld.Fixed(fixedBiome(storedDimensions[OVERWORLD]) ?: FlatSettings.PLAINS)
            DEBUG -> Overworld.Debug
            else -> Overworld.Noise(type)
        }
    }

    /** Statement 34: the settings the superflat screen edits. */
    fun flatSettings() = (overworld as? Overworld.Flat)?.settings ?: FlatSettings.default()

    /** Statement 50: the current overworld's biome, else plains. */
    fun biome() = (overworld as? Overworld.Fixed)?.biome ?: FlatSettings.PLAINS

    /** Statement 66: the rules adjusted to the current features. */
    fun adjustedRules(): Map<GameRules.Rule, Any> = GameRules.enabled(configuration.features).associateWith { rules[it] ?: it.default }

    /** The [types] and [flat] preset of the packs the screen opened with; the world type stays. */
    fun loaded(types: Types, flat: FlatSettings = FlatSettings.default(), presets: Map<ResourceLocation, Map<String, Map<*, *>>> = emptyMap()) {
        flatPreset = flat
        this.presets = presets
        if (types == this.types) return
        this.types = types
        worldTypeIndex = types.normal.indexOf(worldType)
    }

    /** The world type after a pack reload, the first of the new [types] when they lack it; flat, single biome and custom keep their dimensions. */
    fun reloaded(configuration: DataConfiguration, types: Types = Types.DEFAULT, flat: FlatSettings = FlatSettings.default(), presets: Map<ResourceLocation, Map<String, Map<*, *>>> = emptyMap()) {
        this.configuration = configuration
        this.presets = presets
        this.types = types
        flatPreset = flat
        rules = adjustedRules()
        val type = worldType ?: return
        worldTypeIndex = types.normal.indexOf(type).takeIf { it >= 0 } ?: types.extended.indexOf(type)
        if (worldTypeIndex < 0) {
            worldTypeIndex = 0
            types.normal.firstOrNull()?.let { selectWorldType(it) }
        } else if (type != FLAT && type != SINGLE_BIOME) {
            selectWorldType(type)
        }
    }

    /** The selected dimensions with the enabled data packs' own dimension definitions overriding them. */
    fun finalDimensions(packs: CreationPacks?): Map<String, Map<*, *>> {
        val merged = LinkedHashMap(dimensions)
        packs?.dimensions(configuration.enabled)?.let { merged.putAll(it) }
        return ordered(merged)
    }

    /** Statement 78. */
    fun warns(unstable: Boolean) = unstable || (recreated && !configuration.features.all { it == FeatureFlags.VANILLA })

    /** Statements 80 to 83: the store entry the server creates the world from; [name] is the stored name, trimmed. */
    fun world(directory: String, extraPacks: List<String> = emptyList()): SingleplayerWorld {
        val level = name.trim { it <= ' ' }
        if (debug) return SingleplayerWorld(
            name = level, seed = seed.toString(), gameMode = "Spectator", difficulty = "Peaceful", hardcore = false, allowCommands = true, directory = directory,
            creation = CreationSettings(DEBUG.toString(), "", false, false, listOf(VANILLA), emptyList(), mapOf(ADVANCE_TIME to false), dimensions),
        )
        val (type, generator) = when (val overworld = overworld) {
            is Overworld.Noise -> overworld.preset.toString() to ""
            is Overworld.Flat -> FLAT.toString() to overworld.settings.json()
            is Overworld.Fixed -> SINGLE_BIOME.toString() to ""
            else -> NORMAL.toString() to ""
        }
        val rules = adjustedRules().filter { (rule, value) -> value != rule.default }.entries.associate { (rule, value) -> rule.identifier.toString() to value }
        val dimensions = (overworld as? Overworld.Fixed)?.takeIf { OVERWORLD !in dimensions }?.let { CreationFiles.singleBiome(it.biome) } ?: dimensions
        return SingleplayerWorld(
            name = level, seed = seed.toString(), gameMode = if (mode == Mode.CREATIVE) "Creative" else "Survival", difficulty = effectiveDifficulty.replaceFirstChar { it.uppercase() },
            hardcore = hardcore, allowCommands = allowCommands, directory = directory,
            creation = CreationSettings(type, generator, effectiveStructures, effectiveBonusChest, configuration.enabled + extraPacks, configuration.disabled, rules, dimensions, configuration.features.map { it.toString() }),
        )
    }

    companion object {
        const val VANILLA = "vanilla"
        const val OVERWORLD = "minecraft:overworld"
        const val NETHER = "minecraft:the_nether"
        const val END = "minecraft:the_end"
        val NORMAL = minecraft("normal")
        val FLAT = minecraft("flat")
        val LARGE_BIOMES = minecraft("large_biomes")
        val AMPLIFIED = minecraft("amplified")
        val SINGLE_BIOME = minecraft("single_biome_surface")
        val DEBUG = minecraft("debug_all_block_states")
        val ADVANCE_TIME = minecraft("advance_time").toString()
        val DIFFICULTIES = listOf("peaceful", "easy", "normal", "hard")

        /** Statement 19: tags `#minecraft:normal` and `#minecraft:extended` of 26.4. */
        val DEFAULT_TYPES = listOf(NORMAL, FLAT, LARGE_BIOMES, AMPLIFIED, SINGLE_BIOME)
        val ALTERNATE_TYPES = DEFAULT_TYPES + DEBUG

        val FEATURE_PACKS = listOf("minecart_improvements", "redstone_experiments", "trade_rebalance")
        val DEFAULT_CONFIGURATION = DataConfiguration(listOf(VANILLA), FEATURE_PACKS, setOf(FeatureFlags.VANILLA))

        /** Statement 20. */
        fun typeKey(type: ResourceLocation?) = if (type == null) "generator.custom" else "generator.${type.namespace}.${type.path}"

        private fun fixedBiome(dimension: Map<*, *>?): ResourceLocation? {
            val source = (dimension?.get("generator") as? Map<*, *>)?.get("biome_source") as? Map<*, *> ?: return null
            return if (source["type"] == "minecraft:fixed") FlatSettings.readIdentifier(source["biome"]) else null
        }

        /** The dimensions ordered overworld, nether, end, then others. */
        private fun ordered(dimensions: Map<String, Map<*, *>>): Map<String, Map<*, *>> {
            val result = LinkedHashMap<String, Map<*, *>>()
            for (key in listOf(OVERWORLD, NETHER, END)) dimensions[key]?.let { result[key] = it }
            for ((key, value) in dimensions) if (key !in result) result[key] = value
            return result
        }

        /** Whether the dimensions are vanilla-like; any other key is never vanilla-like. */
        fun vanillaLike(dimensions: Map<String, Map<*, *>>): Boolean {
            if (dimensions.keys.any { it !in setOf(OVERWORLD, NETHER, END) }) return false
            val overworld = dimensions[OVERWORLD] ?: return false
            val type = overworld["type"]
            if (type != "minecraft:overworld" && type != "minecraft:overworld_caves") return false
            val overworldGenerator = overworld["generator"] as? Map<*, *> ?: return false
            val overworldSource = overworldGenerator["biome_source"] as? Map<*, *>
            if (overworldSource?.get("type") == "minecraft:multi_noise" && overworldSource["preset"] != "minecraft:overworld") return false
            val nether = dimensions[NETHER] ?: return false
            if (nether["type"] != "minecraft:the_nether") return false
            val netherGenerator = nether["generator"] as? Map<*, *> ?: return false
            if (netherGenerator["type"] != "minecraft:noise" || netherGenerator["settings"] != "minecraft:nether") return false
            val netherSource = netherGenerator["biome_source"] as? Map<*, *> ?: return false
            if (netherSource["type"] != "minecraft:multi_noise" || netherSource["preset"] != "minecraft:nether") return false
            val end = dimensions[END] ?: return false
            if (end["type"] != "minecraft:the_end") return false
            val endGenerator = end["generator"] as? Map<*, *> ?: return false
            if (endGenerator["type"] != "minecraft:noise" || endGenerator["settings"] != "minecraft:end") return false
            val endSource = endGenerator["biome_source"] as? Map<*, *> ?: return false
            return endSource["type"] == "minecraft:the_end"
        }

        /** Reads the flat generator settings the screen can edit. */
        fun flat(settings: Map<*, *>?, onUnreadable: () -> Unit = {}): FlatSettings {
            settings ?: return FlatSettings.default()

            fun unreadable(): Nothing? {
                onUnreadable()
                return null
            }

            fun <T : Any> read(value: Any?, decode: (Any) -> T?): T? {
                if (value == null) return null
                return decode(value) ?: unreadable()
            }

            fun structure(value: Any?) = read(value) {
                val name = it as? String ?: return@read null
                val id = FlatSettings.readIdentifier(name.removePrefix("#")) ?: return@read null
                if (name.startsWith('#')) "#$id" else id.toString()
            }

            fun flag(value: Any?) = read(value) {
                when (it) {
                    is Boolean -> it
                    is Number -> it.toInt() == 1
                    else -> null
                }
            } ?: false

            val layers = read(settings["layers"]) { it as? List<*> }.orEmpty().mapNotNull { layer ->
                val map = layer as? Map<*, *> ?: return@mapNotNull unreadable()
                val block = FlatSettings.readIdentifier(map["block"]) ?: return@mapNotNull unreadable()
                val height = (map["height"] as? Number)?.toInt() ?: return@mapNotNull unreadable()
                FlatLayer(block, height)
            }
            val structures = when (val sets = settings["structure_overrides"]) {
                is List<*> -> sets.mapNotNull(::structure)
                else -> structure(sets)?.let { listOf(it) }
            }
            val biome = read(settings["biome"], FlatSettings::readIdentifier) ?: FlatSettings.PLAINS
            return FlatSettings(layers.toMutableList(), biome, structures, flag(settings["features"]), flag(settings["lakes"]))
        }
    }
}
