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
package org.libreblock.data.registries.registries

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.concurrent.worker.tree.TaskTreeBuilder
import de.bixilon.kutil.concurrent.worker.tree.TreeTask
import de.bixilon.kutil.concurrent.worker.tree.TreeWorker
import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.JsonUtil.asJsonObject
import de.bixilon.kutil.json.JsonUtil.toJsonObject
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.latch.ParentLatch
import de.bixilon.kutil.time.TimeUtil.now
import de.bixilon.kutil.unit.UnitFormatter.format
import org.libreblock.data.builtin.BuiltinRegistries
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemDefaults
import org.libreblock.data.entities.EntityAnimations
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.data.EntityDataIndices
import org.libreblock.data.entities.data.types.EntityDataTypes
import org.libreblock.data.registries.Motif
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.blocks.entites.BlockEntityType
import org.libreblock.data.registries.blocks.registry.BlockRegistry
import org.libreblock.data.registries.blocks.registry.BlockStateRegistry
import org.libreblock.data.registries.chat.ChatMessageType
import org.libreblock.data.registries.containers.ContainerType
import org.libreblock.data.registries.dimension.Dimension
import org.libreblock.data.registries.effects.IntegratedStatusEffects
import org.libreblock.data.registries.effects.PixlyzerStatusEffectType
import org.libreblock.data.registries.effects.StatusEffectType
import org.libreblock.data.registries.enchantment.Enchantment
import org.libreblock.data.registries.enchantment.IntegratedEnchantments
import org.libreblock.data.registries.enchantment.PixLyzerEnchantment
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.entities.damage.DamageType
import org.libreblock.data.registries.entities.variants.CatVariant
import org.libreblock.data.registries.entities.variants.FrogVariant
import org.libreblock.data.registries.entities.variants.MobVariant
import org.libreblock.data.registries.entities.variants.WolfVariant
import org.libreblock.data.registries.entities.villagers.VillagerProfession
import org.libreblock.data.registries.fluid.FluidRegistry
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.ItemRegistry
import org.libreblock.data.registries.jukebox.JukeboxSongRegistry
import org.libreblock.data.registries.materials.Material
import org.libreblock.data.registries.misc.MiscData
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.registries.registry.*
import org.libreblock.data.registries.registries.registry.enums.EnumRegistry
import org.libreblock.data.registries.registries.synced.SyncedEntry
import org.libreblock.data.registries.registries.synced.SyncedRegistries
import org.libreblock.data.registries.shapes.ShapeRegistry
import org.libreblock.data.registries.statistics.Statistic
import org.libreblock.data.world.environment.Timeline
import org.libreblock.datafixer.enumeration.EntityDataTypesFixer
import org.libreblock.datafixer.rls.BlockEntityFixer
import org.libreblock.datafixer.rls.ContainerTypeFixer
import org.libreblock.datafixer.rls.EntityTypeFixer
import org.libreblock.datafixer.rls.MotifFixer
import org.libreblock.datafixer.rls.RegistryFixer.fixRegistry
import org.libreblock.protocol.packets.c2s.play.entity.EntityActionC2SP
import org.libreblock.protocol.versions.Version
import org.libreblock.recipes.RecipeRegistry
import org.libreblock.util.KUtil.toResourceLocation
import org.libreblock.util.RegistriesUtil
import org.libreblock.util.RegistriesUtil.postInit
import org.libreblock.util.RegistriesUtil.setParent
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.libreblock.util.nbt.tag.NBTUtil.get
import kotlin.reflect.KProperty0


class Registries(
    val cleanup: Boolean = true,
    val version: Version,
) : Parentable<Registries> {
    val registries: MutableMap<ResourceLocation, AbstractRegistry<*>> = mutableMapOf()

    val shape = ShapeRegistry()

    val motif: Registry<Motif> = register("motif", Registry(codec = Motif, fixer = MotifFixer)).also { register("painting_variant", it) }
    val block = register("block", BlockRegistry())
    val item: ItemRegistry = register("item", ItemRegistry())
    val enchantment: Registry<Enchantment> = register("enchantment", Registry(codec = PixLyzerEnchantment, integrated = IntegratedEnchantments))
    val particleType: Registry<ParticleType> = register("particle_type", Registry(codec = ParticleType))
    val statusEffect: Registry<StatusEffectType> = register("mob_effect", Registry(codec = PixlyzerStatusEffectType, integrated = IntegratedStatusEffects))
    val statistic: Registry<Statistic> = register("stat_type", Registry(codec = Statistic))
    val customStatistic: ResourceLocationRegistry = register("custom_stat", ResourceLocationRegistry())
    val biome: Registry<Biome> = register("biome", Registry(codec = Biome))
    val dimension: Registry<Dimension> = register("dimension", Registry(codec = Dimension))

    @Deprecated("pixlyzer only")
    val material: Registry<Material> = register("material", Registry(codec = Material))
    val fluid: FluidRegistry = register("fluid", FluidRegistry())
    val soundEvent: ResourceLocationRegistry = register("sound_event", ResourceLocationRegistry())
    val recipes = RecipeRegistry()
    val recipeDisplay: ResourceLocationRegistry = ResourceLocationRegistry()
    val slotDisplay: ResourceLocationRegistry = ResourceLocationRegistry()

    val villagerProfession: Registry<VillagerProfession> = register("villager_profession", Registry(codec = VillagerProfession))
    val villagerType: ResourceLocationRegistry = register("villager_type", ResourceLocationRegistry())

    val catVariants: Registry<CatVariant> = register("cat_variant", Registry(codec = CatVariant))
    val frogVariants: Registry<FrogVariant> = register("frog_variant", Registry(codec = FrogVariant))
    val cowVariants: Registry<MobVariant> = register("cow_variant", Registry(codec = MobVariant))
    val pigVariants: Registry<MobVariant> = register("pig_variant", Registry(codec = MobVariant))
    val chickenVariants: Registry<MobVariant> = register("chicken_variant", Registry(codec = MobVariant))
    val zombieNautilusVariants: Registry<MobVariant> = register("zombie_nautilus_variant", Registry(codec = MobVariant))
    val wolfVariants: Registry<WolfVariant> = register("wolf_variant", Registry(codec = WolfVariant))

    val equipmentSlot: EnumRegistry<EquipmentSlots> = EnumRegistry(values = EquipmentSlots)

    val entityDataTypes: EnumRegistry<EntityDataTypes> = EnumRegistry(values = EntityDataTypes, fixer = EntityDataTypesFixer)


    val entityAnimation: EnumRegistry<EntityAnimations> = EnumRegistry(values = EntityAnimations)
    val entityActions: EnumRegistry<EntityActionC2SP.EntityActions> = EnumRegistry(values = EntityActionC2SP.EntityActions)

    val blockState = BlockStateRegistry()

    val entityDataIndexMap = EntityDataIndices()
    val entityType: Registry<EntityType> = register("entity_type", Registry(codec = EntityType, fixer = EntityTypeFixer))
    val damageType: Registry<DamageType> = register("damage_type", Registry(codec = DamageType))

    val blockEntityType: Registry<BlockEntityType<*>> = register("block_entity_type", Registry(codec = BlockEntityType, fixer = BlockEntityFixer))

    val containerType: Registry<ContainerType> = Registry(codec = ContainerType, fixer = ContainerTypeFixer)
    val gameEvent: ResourceLocationRegistry = ResourceLocationRegistry()
    val worldEvent: ResourceLocationRegistry = ResourceLocationRegistry()
    val jukeboxSong: JukeboxSongRegistry = register("jukebox_song", JukeboxSongRegistry())
    val vibrationSource: ResourceLocationRegistry = ResourceLocationRegistry()

    /** `minecraft:game_event`, the events vibrations carry; [gameEvent] has the ids of the game event packet. */
    val vibrationEvent: ResourceLocationRegistry = register("game_event", ResourceLocationRegistry())
    val pointOfInterestType: ResourceLocationRegistry = register("point_of_interest_type", ResourceLocationRegistry())

    val argumentType: ResourceLocationRegistry = ResourceLocationRegistry()
    val dataComponentType: ResourceLocationRegistry = register("data_component_type", ResourceLocationRegistry())
    val attribute: ResourceLocationRegistry = register("attribute", ResourceLocationRegistry())
    val worldClock: ResourceLocationRegistry = register("world_clock", ResourceLocationRegistry())
    val bannerPattern: ResourceLocationRegistry = register("banner_pattern", ResourceLocationRegistry())
    /** Numeric ids are only the received entries; names also find the client's own chat, system and game types. */
    val messageType: Registry<ChatMessageType> = register("chat_type", object : Registry<ChatMessageType>(codec = ChatMessageType) {
        override val size get() = valueIdMap.size
        override fun getOrNull(id: Int): ChatMessageType? = idValueMap[id]
    })
    val potion: ResourceLocationRegistry = register("potion", ResourceLocationRegistry())

    /** Entries of every received synchronized registry, in registry id order: entry name and its element. */
    val synced: MutableMap<ResourceLocation, List<Pair<ResourceLocation, JsonObject?>>> = mutableMapOf()

    /** Counts received registry data, standing in for the identity of the registry set. */
    var revision = 0
        private set

    /** The item defaults bound to these registries, kept here so they end with the registries. */
    @Volatile
    var itemDefaults: ItemDefaults.Bound? = null

    val misc = MiscData()

    /** Decoded data of each synchronized registry entry, by registry and entry. */
    val syncedData: MutableMap<ResourceLocation, Map<ResourceLocation, Any?>> = HashMap()

    /** Decoded `minecraft:timeline` entries by identifier, and the members of each timeline tag. */
    var timelines: Map<ResourceLocation, Timeline> = emptyMap()
    var timelineTags: Map<ResourceLocation, List<ResourceLocation>> = emptyMap()

    /** Receives failures of synchronized data evaluated after configuration; the session disconnects. */
    var onSyncedDataError: (Throwable) -> Unit = { throw it }

    /** The result of [block], or null once its failure went to [onSyncedDataError]. */
    inline fun <T : Any> evaluateSynced(block: () -> T): T? = try {
        block()
    } catch (error: Throwable) {
        onSyncedDataError(error)
        null
    }

    init {
        for (id in SyncedRegistries.IDS) {
            if (syncedRegistry(id) == null) registries[id] = Registry(codec = SyncedEntry)
        }
    }

    var state = RegistriesStates.UNLOADED
        private set


    override var parent: Registries? = null
        set(value) {
            field = value
            this.setParent(value)
            fluid.updateWaterLava()
        }

    /** Every read of entity data asks for one. */
    fun getEntityDataIndex(field: EntityDataField): Int? {
        var registries = this
        while (true) {
            val index = registries.entityDataIndexMap.index(field)
            if (index >= 0) return index
            registries = registries.parent ?: return null
        }
    }

    fun load(pixlyzerData: Map<String, Any>, latch: AbstractLatch) {
        val worker = TaskTreeBuilder()
        val stopwatch = now()
        // enums
        worker += TreeTask(this::shape.i) { this.shape.load(pixlyzerData["shapes"]?.toJsonObject()) }

        worker += TreeTask(this::equipmentSlot.i) { equipmentSlot.initialize(pixlyzerData["equipment_slots"]) }

        worker += TreeTask(this::entityDataTypes.i) { entityDataTypes.initialize(pixlyzerData["entity_data_data_types"]) }

        worker += TreeTask(this::entityAnimation.i) { entityAnimation.initialize(pixlyzerData["entity_animations"]) }
        worker += TreeTask(this::entityActions.i) { entityActions.initialize(pixlyzerData["entity_actions"]) }

        // id stuff
        // id resource location stuff
        worker += TreeTask(this::containerType.i) { containerType.updatePixlyzer(pixlyzerData["container_types", "container_type"]?.toJsonObject(), version, this) }
        worker += TreeTask(this::recipeDisplay.i) { recipeDisplay.updatePixlyzer(pixlyzerData["recipe_display"]?.toJsonObject(), version, this) }
        worker += TreeTask(this::slotDisplay.i) { slotDisplay.updatePixlyzer(pixlyzerData["slot_display"]?.toJsonObject(), version, this) }
        worker += TreeTask(this::attribute.i) { attribute.updatePixlyzer(pixlyzerData["attributes"]?.toJsonObject(), version, this) }
        worker += TreeTask(this::gameEvent.i) { gameEvent.updatePixlyzer(pixlyzerData["game_events"]?.toJsonObject(), version, this) }
        worker += TreeTask(this::worldEvent.i) { worldEvent.updatePixlyzer(pixlyzerData["world_events"]?.toJsonObject(), version, this) }
        worker += TreeTask(this::vibrationSource.i) { vibrationSource.updatePixlyzer(pixlyzerData["vibration_source"]?.toJsonObject(), version, this) }
        worker += TreeTask(this::vibrationEvent.i) { vibrationEvent.updatePixlyzer(pixlyzerData["vibration_events"]?.toJsonObject(), version, this) }
        worker += TreeTask(this::pointOfInterestType.i) { pointOfInterestType.updatePixlyzer(pixlyzerData["point_of_interest_types"]?.toJsonObject(), version, this) }
        worker += TreeTask(this::argumentType.i) { argumentType.updatePixlyzer(pixlyzerData["argument_type"]?.toJsonObject(), version, this) }
        worker += TreeTask(this::dataComponentType.i) { dataComponentType.updatePixlyzer(pixlyzerData["data_component_types"]?.toJsonObject(), version, this) }
        worker += TreeTask(this::potion.i) { potion.updatePixlyzer(pixlyzerData["potions"]?.toJsonObject(), version, this) }
        worker += TreeTask(this::messageType.i) { messageType.updatePixlyzer(pixlyzerData["message_types"]?.toJsonObject(), version, this) }


        worker += TreeTask(this::entityType.i) { entityType.updatePixlyzer(pixlyzerData["entities"]?.toJsonObject(), version, this) }

        worker += TreeTask(this::motif.i) { motif.updatePixlyzer(pixlyzerData["motives", "motif"]?.toJsonObject(), version, this) }
        worker += TreeTask(this::soundEvent.i) { soundEvent.updatePixlyzer(pixlyzerData["sound_events"]?.toJsonObject(), version, null) }
        worker += TreeTask(this::particleType.i) { particleType.updatePixlyzer(pixlyzerData["particles", "particle_type"]?.toJsonObject(), version, this) }
        worker += TreeTask(this::material.i) { material.updatePixlyzer(pixlyzerData["materials"]?.toJsonObject(), version, this) }
        worker += TreeTask(this::enchantment.i) { enchantment.updatePixlyzer(pixlyzerData["enchantments"]?.toJsonObject(), version, this) }
        worker += TreeTask(this::statusEffect.i) { statusEffect.updatePixlyzer(pixlyzerData["status_effects"]?.toJsonObject(), version, this) }
        worker += TreeTask(this::biome.i) { biome.updatePixlyzer(pixlyzerData["biomes"]?.toJsonObject(), version, this) }
        worker += TreeTask(this::dimension.i) { dimension.updatePixlyzer(pixlyzerData["dimensions"]?.toJsonObject(), version, this) }
        worker += TreeTask(this::fluid.i) { fluid.updatePixlyzer(pixlyzerData["fluids"]?.toJsonObject(), version, this) }
        worker += TreeTask(this::block.i, dependencies = arrayOf(this::material.i, this::fluid.i, this::shape.i, this::particleType.i)) { block.updatePixlyzer(pixlyzerData["blocks"]?.toJsonObject(), version, this) }
        worker += TreeTask(this::item.i, dependencies = arrayOf(this::material.i, this::block.i, this::entityType.i, this::fluid.i, this::statusEffect.i, this::soundEvent.i)) { item.updatePixlyzer(pixlyzerData["items"]?.toJsonObject(), version, this) }

        worker += TreeTask(this::blockEntityType.i, dependencies = arrayOf(this::block.i)) { blockEntityType.updatePixlyzer(pixlyzerData["block_entities"]?.toJsonObject(), version, this); org.libreblock.data.registries.blocks.entites.BlockEntityType.registerDefaults(blockEntityType) }

        worker += TreeTask(this::villagerProfession.i) { villagerProfession.updatePixlyzer(pixlyzerData["villager_professions"]?.toJsonObject(), version, this) }
        worker += TreeTask(this::villagerType.i) { villagerType.updatePixlyzer(pixlyzerData["villager_types"]?.toJsonObject(), version, null) }


        worker += TreeTask(this::catVariants.i) { catVariants.updatePixlyzer(pixlyzerData["variant/cat"]?.toJsonObject(), version, this) }
        worker += TreeTask(this::frogVariants.i) { frogVariants.updatePixlyzer(pixlyzerData["variant/frog"]?.toJsonObject(), version, this) }

        worker += TreeTask(this::statistic.i) { statistic.updatePixlyzer(pixlyzerData["statistics"]?.toJsonObject(), version, this) }
        worker += TreeTask(this::customStatistic.i) { customStatistic.updatePixlyzer(pixlyzerData["custom_statistics"]?.toJsonObject(), version, null) }
        worker += TreeTask(this::misc.i, dependencies = arrayOf(this::item.i)) { misc.rawUpdate(pixlyzerData["misc"]?.toJsonObject(), this) }

        val inner = ParentLatch(1, latch)
        TreeWorker(worker.build()).work(latch)

        postInit(inner)

        inner.dec()
        inner.await()
        state = RegistriesStates.LOADED

        if (cleanup) {
            shape.cleanup()
        }
        fluid.updateWaterLava()
        Log.log(LogMessageType.LOADING, LogLevels.INFO) { "Registries for $version loaded in ${stopwatch.elapsedNow().format()}" }
    }

    operator fun <T : RegistryItem> get(type: Class<T>): Registry<T>? {
        return RegistriesUtil.getRegistry(this, type).unsafeCast()
    }

    private fun <T, R : AbstractRegistry<T>> register(name: String, registry: R): R {
        registries[name.toResourceLocation()] = registry

        return registry
    }

    operator fun get(name: ResourceLocation) = registries[name]

    /** The registry of synchronized registry [id], under the name this client keeps it. */
    fun syncedRegistry(id: ResourceLocation) = registries[id.fixRegistry()]

    /** Records the decoded entries of the rebuilt synchronized registry [id]. */
    fun putSynced(id: ResourceLocation, entries: List<Pair<ResourceLocation, Any?>>) {
        revision++
        synced[id] = entries.map { (name, data) -> name to data?.toJsonObject() }
        syncedData[id] = entries.toMap()
    }

    /** Registry data of the server; a built-in registry is never replaced (spec `data/sound-events`, rule 1). */
    fun updateNbt(version: Version, data: JsonObject) {
        revision++
        for ((name, value) in data) {
            val identifier = name.toResourceLocation()
            if (identifier.namespace == Namespaces.MINECRAFT && identifier.path in BuiltinRegistries.names) continue
            val fixedName = identifier.fixRegistry()
            val values: List<JsonObject> = if (value is List<*>) value.unsafeCast() else value.asJsonObject()["value"].unsafeCast()
            synced[fixedName] = values.map { (it["name"] ?: it["key"]).toString().toResourceLocation() to it["element"]?.toJsonObject() }
            val registry = this[fixedName]
            if (registry == null) {
                Log.log(LogMessageType.LOADING, LogLevels.VERBOSE) { "Can not find registry: $fixedName" }
                continue
            }
            registry.clear()


            try {
                registry.updateNbt(values, version, this)
            } catch (error: Throwable) {
                error.printStackTrace()
                Log.log(LogMessageType.NETWORK_IN, LogLevels.WARN) { "Can not update $fixedName registry: $error" }
            }
        }
    }

    private val KProperty0<*>.i get() = name
}

fun <T : RegistryItem> Registry<T>.resolveVariant(raw: Any?, default: ResourceLocation): T? =
    when (raw) {
        is Number -> getOrNull(raw.toInt())
        is Identified -> get(raw.identifier)
        else -> null
    } ?: get(default) ?: getOrNull(0)

fun Registries.resolveSoundVariant(registry: ResourceLocation, raw: Any?): ResourceLocation? {
    val entries = synced[registry]
    if (raw is Number) {
        entries?.getOrNull(raw.toInt())?.let { return it.first }
    }
    entries?.firstOrNull { it.first == minecraft("classic") }?.let { return it.first }
    entries?.getOrNull(0)?.let { return it.first }
    return minecraft("classic")
}
