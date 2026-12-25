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

package org.libreblock.gui.rendering.entities

import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.collections.map.LockMap
import de.bixilon.kutil.collections.spliterator.async.ConcurrentSpliterator
import de.bixilon.kutil.concurrent.lock.LockUtil.acquired
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.kutil.concurrent.lock.RWLock
import de.bixilon.kutil.concurrent.pool.ThreadPool
import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import de.bixilon.kutil.observer.set.SetObserver.Companion.observeSet
import org.libreblock.data.entities.entities.Entity
import org.libreblock.gui.rendering.entities.factory.EntityModelFactory
import org.libreblock.gui.rendering.entities.factory.RegisteredEntityModelFactory
import org.libreblock.gui.rendering.entities.renderer.DummyEntityRenderer
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class EntityRendererManager(val renderer: EntitiesRenderer) : Iterable<EntityRenderer<*>> {
    val lock = RWLock.rwlock()
    private val renderers: LockMap<Entity, EntityRenderer<*>> = LockMap(LinkedHashMap(), lock)


    val size: Int get() = renderers.size

    fun init() {
        renderer.session.world.entities::entities.observeSet(this) {
            renderer.queue.add {
                for (entity in it.adds) {
                    this += entity
                }
                for (entity in it.removes) {
                    this -= entity
                }
            }
        }
        val entities = renderer.session.world.entities.snapshot()
        for (entity in entities) {
            this += entity
        }
    }

    /** Entities that joined before the entity model factories were loaded got a dummy renderer; they get their own once the factories exist. */
    fun postInit() {
        for (entity in renderer.session.world.entities.snapshot()) {
            if (entity.renderer !is DummyEntityRenderer || entity.type.modelFactory == null) continue
            val previous = renderers.lock.locked {
                val next = ignoreAll { entity.createRenderer() } ?: return@locked null
                entity.renderer = next
                renderers.unsafe.put(entity, next)
            } ?: continue
            unload(previous)
        }
    }

    private fun Entity.createRenderer() = when {
        this is EntityModelFactory<*> -> create(this@EntityRendererManager.renderer)
        type.modelFactory != null -> type.modelFactory?.nullCast<RegisteredEntityModelFactory<Entity>>()?.create(this@EntityRendererManager.renderer, this)
        else -> DummyEntityRenderer(this@EntityRendererManager.renderer, this)
    }

    /** A renderer of [entity] that this manager does not track, such as the private renderer of a GUI portrait. */
    fun create(entity: Entity): EntityRenderer<*>? = ignoreAll { entity.createRenderer() }

    operator fun plusAssign(entity: Entity) = add(entity)
    fun add(entity: Entity): Unit = renderers.lock.locked {
        val renderer = ignoreAll { entity.createRenderer() } ?: return@locked
        entity.renderer?.let { onReplace(it) }
        entity.renderer = renderer
        this.renderers.unsafe.put(entity, renderer)?.let { onReplace(it) }
    }

    @Deprecated("That should never ever happen!")
    private fun onReplace(renderer: EntityRenderer<*>) {
        Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Entity renderer of ${renderer.entity} just got replaced???" }
        unload(renderer)
    }

    operator fun minusAssign(entity: Entity) = remove(entity)
    fun remove(entity: Entity) {
        renderers.lock.lock()
        val previous = renderers.unsafe.remove(entity)
        entity.renderer = null
        renderers.lock.unlock()
        previous?.let { unload(it) }
    }


    fun unload(renderer: EntityRenderer<*>) {
        this.renderer.queue += { renderer.unload() }
    }

    /** Render thread: unloads every renderer. */
    fun unloadAll() {
        val renderers = lock.locked { renderers.unsafe.values.toList().also { renderers.unsafe.clear() } }
        for (renderer in renderers) {
            renderer.entity.renderer = null
            renderer.unload()
        }
    }

    override fun iterator(): Iterator<EntityRenderer<*>> {
        return renderers.unsafe.values.iterator()
    }

    /** Updates all renderers in parallel, runs [updated], then collects those that passed the update in insertion order. */
    fun iterate(update: (EntityRenderer<*>) -> Boolean, updated: () -> Unit = {}, collect: (EntityRenderer<*>) -> Unit) = lock.acquired {
        val entries = renderers.unsafe.values
        ConcurrentSpliterator(entries.spliterator(), priority = ThreadPool.Priorities.HIGHER).iterate {
            it.readyToCollect = update(it)
        }
        updated()
        for (renderer in entries) {
            if (renderer.readyToCollect) collect(renderer)
        }
    }
}
