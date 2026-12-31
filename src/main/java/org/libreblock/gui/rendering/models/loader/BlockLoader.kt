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

package org.libreblock.gui.rendering.models.loader

import de.bixilon.kutil.collections.iterator.AsyncIteration.async
import de.bixilon.kutil.collections.map.LockMap
import de.bixilon.kutil.concurrent.pool.ThreadPool
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.minecraft.MinecraftPackFormat
import org.libreblock.assets.pack.DefinitionAssets
import org.libreblock.data.registries.blocks.properties.BlockProperty
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.chunk.breaking.BreakingOverlayLogic
import org.libreblock.gui.rendering.models.block.BlockModel
import org.libreblock.gui.rendering.models.block.BlockModelPrototype
import org.libreblock.gui.rendering.models.block.state.DirectBlockModel
import org.libreblock.gui.rendering.models.block.state.apply.BlockStateApply
import org.libreblock.gui.rendering.models.block.state.apply.SingleBlockStateApply
import org.libreblock.gui.rendering.models.loader.ModelFixer.fixPrefix
import org.libreblock.gui.rendering.models.loader.ModelLoader.Companion.model
import org.libreblock.gui.rendering.models.loader.legacy.CustomModel
import org.libreblock.protocol.versions.Version
import org.libreblock.util.KUtil.toResourceLocation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference

class BlockLoader(private val loader: ModelLoader) {
    private val cache: MutableMap<ResourceLocation, BlockModel> = LockMap(HashMap())
    private val prototypes = ConcurrentHashMap<Block, BlockModelPrototype>()
    private var baked: Set<Block> = emptySet()
    /** The models that block states use directly, by id. */
    private val used = ConcurrentHashMap<ResourceLocation, BlockModel>()
    var assets: AssetsManager = loader.context.environment.assets
    private var definitions: DefinitionAssets? = null
    private var source: DefinitionAssets.Source? = null

    /** Loads the plain definitions, whose models and parents are plain ones too. */
    private var plain: BlockLoader? = null
    lateinit var version: Version
    val missing by lazy { SingleBlockStateApply(BlockModel.MISSING).apply { load(loader.context.textures) }.bake() }

    fun loadUsed(name: ResourceLocation) = loadBlock(name)?.also { model -> model.id?.let { used[it] = model } }

    /** What the used models ask for and do not find, those of the plain definitions apart. */
    fun problems(): List<Map<ResourceLocation, ModelTextureProblems>> =
        listOf(used.mapValues { (_, model) -> ModelTextureProblems.of(model, model.bakedTextures, loader.context.textures.atlases) }) + (plain?.problems() ?: emptyList())

    private fun source() = source ?: DefinitionAssets.Source(assets)

    /** The loader of the plain definitions if [file] has to come from them. */
    private fun plain(file: ResourceLocation) = plain?.takeIf { definitions?.isReplaced(file) == true }

    fun loadBlock(name: ResourceLocation): BlockModel? = (plain(name.blockModel()) ?: this).loadModel(name)

    private fun loadModel(name: ResourceLocation): BlockModel? {
        val file = name.blockModel()
        cache[file]?.let { return if (it === FAILED_MODEL) null else it }
        val content = source().read(file)
        if (content.isSuccess && content.getOrNull() == null) {
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Can not find block model $name" }
            return BlockModel.MISSING
        }
        val loading = LOADING.get()
        if (!loading.add(file)) {
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Block model $name has a parent loop" }
            cache[file] = FAILED_MODEL
            return null
        }

        val model = try {
            val data = content.getOrThrow()!!
            val parentName = data["parent"]?.toString()?.toResourceLocation()
            val parent = if (parentName == null) null else loadModel(parentName)
            if (parentName != null && parent == null) {
                cache[file] = FAILED_MODEL
                return null
            }
            BlockModel.deserialize(parent, data).apply { id = name.blockId() }
        } catch (error: Exception) {
            // like a missing file: only what uses this model is affected, not the whole block
            Log.log(LogMessageType.LOADING, LogLevels.ERROR) { "Can not read block model $name: $error" }
            BlockModel.MISSING.copy()
        } finally {
            loading.remove(file)
        }
        cache[file] = model
        return model
    }

    /** Merges [file] of all packs, the lowest first; an unreadable copy is skipped, the other packs still apply. */
    fun loadState(block: Block, file: ResourceLocation): BlockModelPrototype? {
        plain(file)?.let { return it.loadState(block, file) }
        val copies = source().copies(file)
        if (copies.isEmpty()) return null
        val models = ArrayList<DirectBlockModel>(copies.size)
        for (copy in copies.asReversed()) {
            try {
                models += DirectBlockModel.deserialize(this, block, copy.getOrThrow())
            } catch (error: Exception) {
                Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Skipping a copy of block state $file: $error" }
            }
        }
        if (models.isEmpty()) return BlockModelPrototype(MissingBlockModel)
        return DirectBlockModel.merge(models).load(loader.context.textures)
    }

    fun loadState(block: Block): BlockModelPrototype? {
        if (block is CustomModel) {
            return block.loadModel(this, version) // TODO: assets version
        }
        val prototype = loadState(block, block.identifier.blockState())
        if (prototype != null || !BreakingOverlayLogic.model(block.identifier)) return prototype
        return BlockModelPrototype(MissingBlockModel)
    }

    /** Everything loaded from now on comes from [definitions] */
    fun use(definitions: DefinitionAssets) {
        this.definitions = definitions
        source = definitions.own
        plain = definitions.plain?.let { source -> BlockLoader(loader).also { it.source = source; it.version = version } }
    }

    fun load(definitions: DefinitionAssets, latch: AbstractLatch?, active: () -> Boolean = { true }) {
        use(definitions)
        load(latch, active)
    }

    /** Prototypes stay off the blocks: on a live reload, meshing threads still read the baked models. The rest is left out once it is not [active] any more. */
    fun load(latch: AbstractLatch?, active: () -> Boolean = { true }) {
        val failure = AtomicReference<Throwable>()
        loader.context.requireSession().registries.block.async(priority = ThreadPool.Priorities.HIGH) {
            if (!active() || failure.get() != null) return@async
            if (it.model != null && it !in baked) return@async // set by the block itself
            val prototype = try {
                loadState(it) ?: return@async
            } catch (error: Exception) {
                Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not load block model for block $it: $error" }
                Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { error }
                BlockModelPrototype(MissingBlockModel)
            } catch (error: Throwable) {
                failure.compareAndSet(null, error)
                return@async
            }

            prototypes[it] = prototype
        }
        failure.get()?.let { throw it }
    }

    fun bake(latch: AbstractLatch?, active: () -> Boolean = { true }) {
        val context = loader.context
        for (block in baked) if (!prototypes.containsKey(block)) {
            block.model = null
            for (state in block.states) state.model = null
        }
        baked = HashSet(prototypes.keys)
        val failure = AtomicReference<Throwable>()
        prototypes.entries.async(priority = ThreadPool.Priorities.HIGH) { (block, prototype) ->
            if (!active() || failure.get() != null) return@async
            try {
                block.model = null
                prototype.bake(context, block)
            } catch (error: Throwable) {
                failure.compareAndSet(null, error)
            }
        }
        prototypes.clear()
        failure.get()?.let { throw it }
    }

    fun unload() {
        baked = emptySet()
    }

    /** Everything is loaded: what the block states do not use is not needed to bake */
    fun release() {
        cache.clear()
        definitions = null
        source = null
        plain?.release()
    }

    private object MissingBlockModel : DirectBlockModel {
        override fun choose(properties: Map<BlockProperty<*>, Any>, unconditional: Boolean): BlockStateApply? = null
    }

    fun cleanup() {
        cache.clear()
        used.clear()
        prototypes.clear()
        definitions = null
        source = null
        plain = null
    }

    fun fixTexturePath(name: ResourceLocation): ResourceLocation {
        return ResourceLocation(name.namespace, name.path.fixPrefix(loader.packFormat, MinecraftPackFormat.FLATTENING, "blocks/", "block/"))
    }

    private fun ResourceLocation.blockId() = if (path.startsWith("block/")) this else blockId(loader.packFormat)

    private fun ResourceLocation.blockModel() = blockId().model()

    companion object {

        private val FAILED_MODEL = BlockModel(elements = null, textures = null)
        private val LOADING = ThreadLocal.withInitial { HashSet<ResourceLocation>() }

        /** The id of the model a block state of [packFormat] names. */
        fun ResourceLocation.blockId(packFormat: Int) = if (packFormat >= MinecraftPackFormat.FLATTENING) this else prefix("block/")

        fun ResourceLocation.blockState(): ResourceLocation {
            return ResourceLocation(this.namespace, "blockstates/" + this.path + ".json")
        }
    }
}
