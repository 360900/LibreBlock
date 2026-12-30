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

package org.libreblock.gui.rendering.models.loader

import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.time.DateUtil
import de.bixilon.kutil.time.TimeUtil.now
import de.bixilon.kutil.unit.UnitFormatter.format
import org.libreblock.assets.pack.DefinitionAssets
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.identified.ResourceLocationUtil.extend
import org.libreblock.gui.rendering.PlayCode
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.DefaultBlockEntityModels
import org.libreblock.gui.rendering.entities.factory.DefaultEntityModels
import org.libreblock.gui.rendering.entities.model.code.SessionModels
import org.libreblock.gui.rendering.entities.model.code.SyncedEntityModels
import org.libreblock.gui.rendering.entities.renderer.decoration.ItemFrameRenderer
import org.libreblock.gui.rendering.entities.renderer.living.mount.MountEquipment
import org.libreblock.gui.rendering.models.block.state.baked.BakedFaceArrays
import org.libreblock.gui.rendering.reload.ReloadFrames
import org.libreblock.gui.rendering.textures.atlas.ParallelLoad
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class ModelLoader(
    val context: RenderContext,
) {
    val packFormat get() = context.environment.assets.properties.pack.format
    val fluids = FluidModelLoader(this)
    val block = BlockLoader(this)
    val item = ItemLoader(this)
    val skeletal = SkeletalLoader(this)
    val synced = SyncedEntityModels(this)

    /** The code models of the attached session, or of the one being attached */
    @Volatile
    var code = SessionModels()
        private set
    private var cleanupPending = false
    private val lock = Any()
    /** Rises with every [unload] */
    private val loads = AtomicInteger()

    /** The equipment layer uses of this session's entity models, which a resource reload gives the models of new assets. */
    val equipment: MutableSet<MountEquipment.Use> = ConcurrentHashMap.newKeySet()

    /** Whether chests take their Christmas look, chosen when the models load and kept until the next resource reload. */
    var christmas = DateUtil.christmas
        private set

    fun loadRegistry(latch: AbstractLatch) {
        val start = now()
        cleanupPending = true
        christmas = DateUtil.christmas
        block.version = context.requireSession().version

        fluids.load(latch)
        MountEquipment.clear()
        loadDefinitions(latch) { loadEntities(latch) }

        val time = now() - start

        Log.log(LogMessageType.LOADING, LogLevels.VERBOSE) { "Loaded all registry models in ${time.format()}!" }
    }

    private fun loadEntities(latch: AbstractLatch?) {
        DefaultBlockEntityModels.load(this, latch)
        DefaultEntityModels.load(this, latch)
        MountEquipment.registerFound(this)
    }

    /** Drops what a failed [loadRegistry] loaded. The renderers of the entities stay for the whole session, so they are registered again: the failure stopped them half way. */
    internal fun forgetRegistry(latch: AbstractLatch?) {
        cleanupRegistry()
        skeletal.cleanup()
        equipment.clear()
        MountEquipment.clear()
        synced.unload() // each registers its source again
        loadEntities(latch)
    }

    /** Blocks, items and the [entities], some of which draw block models, share the parsed files; the loaders keep them until [cleanupRegistry]. */
    private fun loadDefinitions(latch: AbstractLatch?, active: () -> Boolean = { true }, entities: () -> Unit = {}) {
        val definitions = DefinitionAssets(context.environment.assets)
        block.use(definitions)
        ParallelLoad.run({ block.load(latch, active) }, { item.load(definitions, latch, active) }, entities)
    }

    /** After the renderers registered theirs too */
    fun loadDynamic(latch: AbstractLatch) {
        val start = now()

        skeletal.load(latch)

        val time = now() - start

        Log.log(LogMessageType.LOADING, LogLevels.VERBOSE) { "Loaded all dynamic models in ${time.format()}!" }
    }

    fun bake(latch: AbstractLatch) {
        val start = now()

        block.release()
        ParallelLoad.run({ block.bake(latch) }, { item.bake(latch) }, { skeletal.bake(latch) })
        ModelTextureProblems.log(block.problems() + item.problems)

        val time = now() - start

        Log.log(LogMessageType.LOADING, LogLevels.VERBOSE) { "Baked models in ${time.format()}!" }
    }

    fun upload() {
        skeletal.upload()
    }

    /** The models of the attached session for a reload; what it does for another one is left out. Its [run] and [unload] exclude each other. */
    inner class Reload(private val loads: Int = this@ModelLoader.loads.get()) {
        val active get() = loads == this@ModelLoader.loads.get()

        /** Runs [action] unless the session was detached */
        fun run(action: () -> Unit): Boolean = synchronized(lock) { active.also { if (it) action() } }
    }

    /** Rebakes block, item and item frame models from the current assets, after their textures were rebuilt; only the textures new to this stack need the render thread. */
    fun reload(frames: ReloadFrames, reload: Reload = Reload()) {
        try {
            frames.work("model load") {
                reload.run {
                    christmas = DateUtil.christmas
                    cleanupPending = true
                    loadDefinitions(null, { reload.active })
                    if (reload.active) ItemFrameRenderer.register(this)
                }
            }
            // Baked faces store atlas UVs, so textures new to this stack need their layers first.
            context.textures.static.placeLate(frames)
            frames.work("model bake") {
                reload.run {
                    block.release()
                    block.bake(null) { reload.active }
                    if (reload.active) item.bake(null)
                    if (reload.active) ModelTextureProblems.log(block.problems() + item.problems)
                }
            }
        } finally {
            reload.run { cleanupRegistry(); cleanupPending = false }
        }
    }

    private fun cleanupRegistry() {
        BakedFaceArrays.clear()
        block.cleanup()
        item.cleanup()
    }

    fun cleanup() {
        cleanupRegistry()
        skeletal.cleanup()
        cleanupPending = false
    }

    /** The render thread waits here for what a reload just loads or bakes, so that stops first */
    fun unload() = release().forEach { it() }

    /** [unload], but the buffers of the entity models stay until the returned slices ran */
    fun release(): List<() -> Unit> {
        loads.incrementAndGet()
        return synchronized(lock) { clear() }
    }

    private fun clear(): List<() -> Unit> {
        // A cancelled or failed attach can skip the final upload step. Cached block models
        // still hold this session's textures, even after their array layers are released.
        if (cleanupPending) cleanup()
        val meshes = skeletal.release()
        code = SessionModels()
        synced.unload()
        equipment.clear()
        block.unload()
        item.unload()
        return meshes
    }

    fun updateEnvironment() {
        block.assets = context.environment.assets
    }

    companion object {
        private val classes by lazy {
            // an error is thrown again where the classes are used
            Thread({
                ignoreAll { PlayCode.load() }
                ignoreAll { DefaultEntityModels.hashCode() }
            }, "model-classes").apply { isDaemon = true }.also { it.start() }
        }

        /** Loads the many classes of the entity models and of a world once in the background, the first join would wait for them */
        fun loadClasses(): Thread = classes

        fun ResourceLocation.model(): ResourceLocation {
            return this.extend(prefix = "models/", suffix = ".json")
        }
    }
}
