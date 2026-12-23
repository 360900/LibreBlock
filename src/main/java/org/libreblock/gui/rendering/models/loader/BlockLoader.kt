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
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.registries.blocks.properties.BlockProperty
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.identified.ResourceLocation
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
    lateinit var version: Version
    val missing by lazy { SingleBlockStateApply(BlockModel.MISSING).apply { load(loader.context.textures) }.bake() }

    fun loadUsed(name: ResourceLocation) = loadBlock(name)?.also { model -> model.id?.let { used[it] = model } }

    /** What the used models ask for and do not find. */
    fun problems() = used.mapValues { (_, model) -> ModelTextureProblems.of(model, model.bakedTextures, loader.context.textures.atlases) }

    fun loadBlock(name: ResourceLocation): BlockModel? {
        val file = name.blockModel()
        cache[file]?.let { return if (it === FAILED_MODEL) null else it }
        val stream = assets.getOrNull(file)
        if (stream == null) {
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Can not find block model $name" }
            return BlockModel.MISSING
        }
        val loading = LOADING.get()
        if (!loading.add(file)) {
            stream.close()
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Block model $name has a parent loop" }
            cache[file] = FAILED_MODEL
            return null
        }

        val model = try {
            val data = stream.readJsonObject()
            val parentName = data["parent"]?.toString()?.toResourceLocation()
            val parent = if (parentName == null) null else loadBlock(parentName)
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
        val streams = assets.getAllOrNull(file) ?: return null
        val models = ArrayList<DirectBlockModel>(streams.size)
        for (stream in streams.asReversed()) {
            try {
                models += DirectBlockModel.deserialize(this, block, stream.readJsonObject())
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
        return loadState(block, block.identifier.blockState())
    }

    /** Prototypes stay off the blocks: on a live reload, meshing threads still read the baked models. */
    fun load(latch: AbstractLatch?) {
        loader.context.requireSession().registries.block.async(priority = ThreadPool.Priorities.HIGH) {
            if (it.model != null && it !in baked) return@async // set by the block itself
            val prototype = try {
                loadState(it) ?: return@async
            } catch (error: Exception) {
                Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not load block model for block $it: $error" }
                Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { error }
                BlockModelPrototype(MissingBlockModel)
            }

            prototypes[it] = prototype
        }
    }

    fun bake(latch: AbstractLatch?) {
        val context = loader.context
        for (block in baked) if (!prototypes.containsKey(block)) {
            block.model = null
            for (state in block.states) state.model = null
        }
        baked = HashSet(prototypes.keys)
        val failure = AtomicReference<Throwable>()
        prototypes.entries.async(priority = ThreadPool.Priorities.HIGH) { (block, prototype) ->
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

    private object MissingBlockModel : DirectBlockModel {
        override fun choose(properties: Map<BlockProperty<*>, Any>, unconditional: Boolean): BlockStateApply? = null
    }

    fun cleanup() {
        cache.clear()
        used.clear()
        prototypes.clear()
    }

    fun fixTexturePath(name: ResourceLocation): ResourceLocation {
        return ResourceLocation(name.namespace, name.path.fixPrefix(loader.packFormat, MinecraftPackFormat.FLATTENING, "blocks/", "block/"))
    }

    private fun ResourceLocation.blockId() = if (path.startsWith("block/") || loader.packFormat >= MinecraftPackFormat.FLATTENING) this else prefix("block/")

    private fun ResourceLocation.blockModel() = blockId().model()


    companion object {

        private val FAILED_MODEL = BlockModel(elements = null, textures = null)
        private val LOADING = ThreadLocal.withInitial { HashSet<ResourceLocation>() }

        fun ResourceLocation.blockState(): ResourceLocation {
            return ResourceLocation(this.namespace, "blockstates/" + this.path + ".json")
        }
    }
}
