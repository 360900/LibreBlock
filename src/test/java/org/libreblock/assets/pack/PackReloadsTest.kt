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

package org.libreblock.assets.pack

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.concurrent.thread

class PackReloadsTest {
    private val metadata = PackMetadata("d", FormatRange(PackFormat.GAME, PackFormat.GAME))
    private val vanilla = PackSources.vanilla { throw UnsupportedOperationException() }
    private val a = Pack("file/a.zip", "a", PackSource.FOLDER, false, PackPosition.TOP, false, null, metadata) { throw UnsupportedOperationException() }

    private class Hooks(var failures: Int) : ReloadHooks {
        val events = mutableListOf<String>()
        override fun apply(packs: List<Pack>) {
            events += "apply ${packs.joinToString(",")}"
            if (failures-- > 0) throw IllegalStateException("broken")
        }

        override fun succeeded() {
            events += "succeeded"
        }

        override fun recoverServerPacks() {
            events += "recover"
        }

        override fun serverRecoveryFailed() {
            events += "recovery failed"
        }

        override fun clearOptions() {
            events += "clear"
        }

        override fun toast(title: String, message: String?) {
            events += "toast $title $message"
        }

        override fun abort() {
            events += "abort"
        }

        override fun crash(error: Throwable) {
            events += "crash"
        }
    }

    private fun repository(vararg packs: Pack) = PackRepository(listOf(PackSourceProvider { consumer -> packs.forEach(consumer) })).apply { refresh() }

    @Test
    fun `a join does not wait for a reload that waits for the render thread`() {
        lateinit var reloads: PackReloads
        var waited = true
        reloads = PackReloads(repository(vanilla), object : ReloadHooks {
            override fun apply(packs: List<Pack>) {
                val render = thread(isDaemon = true) { reloads.loaded(listOf("vanilla")) }
                render.join(10_000)
                waited = render.isAlive
            }

            override fun crash(error: Throwable) = throw error
        })
        reloads.reload()
        assertFalse(waited)
    }

    @Test
    fun `a selection is outdated until it is loaded or being opened`() {
        val repository = repository(vanilla, a)
        repository.select(listOf("vanilla"))
        val during = mutableListOf<Boolean>()
        lateinit var reloads: PackReloads
        reloads = PackReloads(repository, object : ReloadHooks {
            override fun apply(packs: List<Pack>) {
                during += reloads.outdated
                repository.select(listOf("vanilla", "file/a.zip")) // while the others are opened
                during += reloads.outdated
            }
        })
        assertTrue(reloads.outdated) // not known yet
        reloads.reload()
        assertEquals(listOf(false, true), during)
        assertTrue(reloads.outdated)
        reloads.reload()
        assertFalse(reloads.outdated)
        reloads.loaded(listOf("vanilla", "file/a.zip", "${PackSources.SERVER_PREFIX}x"))
        assertFalse(reloads.outdated)
        reloads.loaded(listOf("vanilla", "file/a.zip", "file/deleted.zip"))
        assertTrue(reloads.outdated)
    }

    @Test
    fun `packs that failed to load are not those in use`() {
        val repository = repository(vanilla, a)
        repository.select(listOf("vanilla", "file/a.zip"))
        val reloads = PackReloads(repository, Hooks(1))
        reloads.reload()
        assertFalse(reloads.outdated)
        repository.select(listOf("vanilla", "file/a.zip"))
        assertTrue(reloads.outdated)
    }

    @Test
    fun `failed reload drops the user's packs`() {
        val repository = repository(vanilla, a)
        repository.select(listOf("vanilla", "file/a.zip"))
        val hooks = Hooks(1)
        PackReloads(repository, hooks).reload()
        assertEquals(listOf("apply vanilla,file/a.zip", "recover", "clear", "apply vanilla", "succeeded", "toast resourcePack.load_fail null"), hooks.events)
        assertEquals(listOf("vanilla"), repository.selectedIds)
    }

    @Test
    fun `every reload is recorded with its reason, packs and recovery failure`() {
        val repository = repository(vanilla, a)
        repository.select(listOf("vanilla", "file/a.zip"))
        val records = mutableListOf<String>()
        val broken = IllegalStateException("broken")
        val reloads = PackReloads(repository, object : ReloadHooks {
            override fun reloading(manual: Boolean, packs: List<Pack>, recovery: Throwable?) {
                records += "$manual ${packs.joinToString(",") { it.id }} ${recovery?.message}"
            }

            override fun apply(packs: List<Pack>) {
                if (packs.size > 1) throw broken
            }
        })
        reloads.reload(manual = true)
        reloads.reload()
        assertEquals(listOf("true vanilla,file/a.zip null", "false vanilla broken", "false vanilla null"), records)
    }

    @Test
    fun `an interrupted apply is no pack failure`() {
        val repository = repository(vanilla, a)
        repository.select(listOf("vanilla", "file/a.zip"))
        val events = mutableListOf<String>()
        val reloads = PackReloads(repository, object : ReloadHooks {
            override fun apply(packs: List<Pack>) = throw InterruptedException()
            override fun recoverServerPacks() {
                events += "recover"
            }
        })
        assertThrows(InterruptedException::class.java) { reloads.reload() }
        assertTrue(Thread.interrupted())
        assertEquals(emptyList<String>(), events)
        assertEquals(listOf("vanilla", "file/a.zip"), repository.selectedIds)
    }

    @Test
    fun `a failure reported from outside recovers like a failed reload`() {
        val repository = repository(vanilla, a)
        repository.select(listOf("vanilla", "file/a.zip"))
        val hooks = Hooks(0)
        PackReloads(repository, hooks).failed(IllegalStateException("bake"))
        assertEquals(listOf("recover", "clear", "apply vanilla", "succeeded", "toast resourcePack.load_fail null"), hooks.events)
        assertEquals(listOf("vanilla"), repository.selectedIds)
    }

    @Test
    fun `a failure of packs that are already dropped is over`() {
        val repository = repository(vanilla, a)
        repository.select(listOf("vanilla", "file/a.zip"))
        val hooks = Hooks(0)
        val reloads = PackReloads(repository, hooks)
        repeat(2) { reloads.failed(IllegalStateException("shader"), listOf("vanilla", "file/a.zip")) }
        assertEquals(listOf("recover", "clear", "apply vanilla", "succeeded", "toast resourcePack.load_fail null"), hooks.events)
    }

    /** Fails with [oom] while more than [fits] packs are selected, [world] ones besides a world; [taken] is whether there is a main loop. */
    private class Exhausted(private val oom: OutOfMemoryError, private val fits: Int, private val world: Int? = null, private val taken: Boolean = true) : ReloadHooks {
        val events = mutableListOf<String>()
        private var playing = world != null

        override fun apply(packs: List<Pack>) {
            events += "apply ${packs.joinToString(",") { it.id }}"
            if (packs.size > (if (playing) world!! else fits)) throw oom
        }

        override fun freeMemory(): Boolean {
            events += "free"
            return playing.also { playing = false }
        }

        override fun abort() {
            events += "abort"
        }

        override fun crash(error: Throwable) {
            assertSame(oom, error)
            events += "crash"
        }

        override fun outOfMemory(error: OutOfMemoryError): Boolean {
            assertSame(oom, error)
            events += "out of memory"
            return taken
        }

        override fun toast(title: String, message: String?) {
            events += "toast $title"
        }
    }

    @Test
    fun `packs that do not fit into the memory are dropped like any that fail`() {
        val oom = PackMemoryError("models")
        val repository = repository(vanilla, a).apply { select(listOf("vanilla", "file/a.zip")) }
        val hooks = Exhausted(oom, 1)
        PackReloads(repository, hooks).reload()
        assertEquals(listOf("apply vanilla,file/a.zip", "apply vanilla", "toast resourcePack.load_fail"), hooks.events)
        assertEquals(listOf("vanilla"), repository.selectedIds)

        repository.select(listOf("vanilla", "file/a.zip"))
        val outside = Exhausted(oom, 1)
        PackReloads(repository, outside).failed(oom)
        assertEquals(listOf("apply vanilla", "toast resourcePack.load_fail"), outside.events)
    }

    @Test
    fun `terrain that does not fit brings back the packs that worked before, then none, then ends the world`() {
        val b = Pack("file/b.zip", "b", PackSource.FOLDER, false, PackPosition.TOP, false, null, metadata) { throw UnsupportedOperationException() }
        val server = Pack(PackSources.serverId(0, java.util.UUID(0, 1)), "s", PackSource.SERVER, true, PackPosition.TOP, true, null, metadata) { throw UnsupportedOperationException() }
        val oom = TerrainPackError(null, null)
        val hooks = Exhausted(oom, Int.MAX_VALUE)
        val packs = mutableListOf(vanilla, a, b)
        val repository = PackRepository(listOf(PackSourceProvider { consumer -> packs.forEach(consumer) })).apply { refresh(); select(listOf("vanilla", "file/a.zip")) }
        val reloads = PackReloads(repository, hooks)
        reloads.loaded(repository.selectedIds) // at the start
        repository.select(listOf("vanilla", "file/a.zip", "file/b.zip"))
        reloads.reload()
        val failed = repository.selectedIds
        repository.select(listOf("vanilla")) // a pack screen is open
        hooks.events.clear()

        reloads.terrainFailure(oom, failed)
        assertEquals(listOf("apply vanilla,file/a.zip", "toast resourcePack.load_fail"), hooks.events)
        assertEquals(listOf("vanilla", "file/a.zip"), repository.selectedIds)
        hooks.events.clear()
        reloads.terrainFailure(oom, repository.selectedIds) // not the ones that failed before
        assertEquals(listOf("apply vanilla", "toast resourcePack.load_fail"), hooks.events)

        packs += server
        reloads.reload()
        hooks.events.clear()
        reloads.terrainFailure(oom, repository.selectedIds)
        assertEquals(listOf("abort", "toast resourcePack.load_fail"), hooks.events) // no reload, which would bring it back

        packs -= server
        reloads.reload()
        hooks.events.clear()
        reloads.terrainFailure(oom, repository.selectedIds)
        assertEquals(listOf("out of memory"), hooks.events)
    }

    @Test
    fun `running out of memory without a pack to drop goes to the main loop`() {
        val oom = OutOfMemoryError("atlas")
        val alone = Exhausted(oom, 0)
        PackReloads(repository(vanilla), alone).run { reload(); failed(oom) }
        assertEquals(listOf("apply vanilla", "out of memory", "out of memory"), alone.events)

        val recovering = Exhausted(oom, 0)
        PackReloads(repository(vanilla, a).apply { select(listOf("vanilla", "file/a.zip")) }, recovering).reload()
        assertEquals(listOf("apply vanilla,file/a.zip", "free", "apply vanilla,file/a.zip", "apply vanilla", "out of memory"), recovering.events)
    }

    @Test
    fun `without a main loop that takes it, running out of memory counts as any failure`() {
        val oom = OutOfMemoryError("atlas")
        val alone = Exhausted(oom, 0, taken = false)
        PackReloads(repository(vanilla), alone).reload()
        assertEquals(listOf("apply vanilla", "out of memory", "crash"), alone.events)

        val recovering = Exhausted(PackMemoryError("models"), 0, taken = false)
        val repository = repository(vanilla, a).apply { select(listOf("vanilla", "file/a.zip")) }
        PackReloads(repository, recovering).reload()
        assertEquals(listOf("apply vanilla,file/a.zip", "apply vanilla", "out of memory", "abort", "toast resourcePack.load_fail"), recovering.events)
        assertEquals(listOf("vanilla"), repository.selectedIds)
    }

    @Test
    fun `a world that filled the memory is left and the packs stay selected`() {
        val oom = OutOfMemoryError("Java heap space")
        val repository = repository(vanilla, a).apply { select(listOf("vanilla", "file/a.zip")) }
        val hooks = Exhausted(oom, 2, world = 0)
        PackReloads(repository, hooks).reload()
        assertEquals(listOf("apply vanilla,file/a.zip", "free", "apply vanilla,file/a.zip", "toast libreblock:packs.memory.title"), hooks.events)
        assertEquals(listOf("vanilla", "file/a.zip"), repository.selectedIds)

        val outside = Exhausted(oom, 2, world = 0)
        PackReloads(repository, outside).failed(oom)
        assertEquals(listOf("free", "apply vanilla,file/a.zip", "toast libreblock:packs.memory.title"), outside.events)
        assertEquals(listOf("vanilla", "file/a.zip"), repository.selectedIds)
    }

    @Test
    fun `packs that run out of memory once more after everything else was freed are dropped`() {
        val repository = repository(vanilla, a).apply { select(listOf("vanilla", "file/a.zip")) }
        val hooks = Exhausted(OutOfMemoryError("Java heap space"), 1, world = 0)
        PackReloads(repository, hooks).reload()
        assertEquals(listOf("apply vanilla,file/a.zip", "free", "apply vanilla,file/a.zip", "apply vanilla", "toast resourcePack.load_fail"), hooks.events)
        assertEquals(listOf("vanilla"), repository.selectedIds)
    }

    @Test
    fun `a reload rescans the packs once the earlier overlay is gone`() {
        val found = mutableListOf(vanilla)
        val repository = PackRepository(listOf(PackSourceProvider { consumer -> found.forEach(consumer) })).apply { refresh() }
        val events = mutableListOf<String>()
        PackReloads(repository, object : ReloadHooks {
            override fun awaitOverlay() {
                events += "overlay gone"
                found += a
            }

            override fun started(recovery: Boolean): () -> Unit {
                events += "overlay"
                return {}
            }

            override fun apply(packs: List<Pack>) {
                events += "apply"
            }
        }).reload()
        assertEquals(listOf("overlay gone", "overlay", "apply"), events)
        assertEquals(a, repository["file/a.zip"])
    }

    @Test
    fun `failed reload of vanilla alone crashes`() {
        val hooks = Hooks(1)
        PackReloads(repository(vanilla), hooks).reload()
        assertEquals(listOf("apply vanilla", "crash"), hooks.events)
    }

    @Test
    fun `failed recovery aborts`() {
        val repository = repository(vanilla, a)
        repository.select(listOf("file/a.zip"))
        val hooks = Hooks(2)
        PackReloads(repository, hooks).reload()
        assertEquals(listOf("apply vanilla,file/a.zip", "recover", "clear", "apply vanilla", "recovery failed", "abort", "toast resourcePack.load_fail null"), hooks.events)
    }

    @Test
    fun `every reload shows the loading overlay, a recovery without fade in`() {
        val repository = repository(vanilla, a)
        repository.select(listOf("vanilla", "file/a.zip"))
        val events = mutableListOf<String>()
        var failures = 1
        PackReloads(repository, object : ReloadHooks {
            override fun started(recovery: Boolean): () -> Unit {
                events += "overlay recovery=$recovery"
                return { events += "done" }
            }

            override fun apply(packs: List<Pack>) {
                events += "apply"
                if (failures-- > 0) throw IllegalStateException("broken")
            }
        }).reload()
        assertEquals(listOf("overlay recovery=false", "apply", "done", "overlay recovery=true", "apply", "done"), events)
    }

    @Test
    fun `an inactive hook fence stops failure handling`() {
        val repository = repository(vanilla, a)
        repository.select(listOf("file/a.zip"))
        val events = mutableListOf<String>()
        var active = true
        PackReloads(repository, object : ReloadHooks {
            override fun active() = active
            override fun apply(packs: List<Pack>) {
                events += "apply"
                active = false
                throw IllegalStateException("broken")
            }
            override fun abort() { events += "abort" }
            override fun toast(title: String, message: String?) { events += "toast" }
            override fun crash(error: Throwable) { events += "crash" }
        }).reload()
        assertEquals(listOf("apply"), events)
    }

    @Test
    fun `finished runs once when the hook becomes inactive after started`() {
        val repository = repository(vanilla, a)
        repository.select(listOf("vanilla", "file/a.zip"))
        val events = mutableListOf<String>()
        var active = true
        PackReloads(repository, object : ReloadHooks {
            override fun active() = active
            override fun started(recovery: Boolean): () -> Unit {
                events += "started"
                active = false
                return { events += "finished" }
            }

            override fun apply(packs: List<Pack>) {
                events += "apply"
            }
        }).reload()
        assertEquals(listOf("started", "finished"), events)
    }

    @Test
    fun `recovery stops before mutating repository when the hook becomes inactive`() {
        val repository = repository(vanilla, a)
        repository.select(listOf("vanilla", "file/a.zip"))
        val events = mutableListOf<String>()
        var active = true
        var failures = 1
        PackReloads(repository, object : ReloadHooks {
            override fun active() = active
            override fun apply(packs: List<Pack>) {
                events += "apply"
                if (failures-- > 0) throw IllegalStateException("broken")
            }

            override fun recoverServerPacks() {
                events += "recover"
                active = false
            }

            override fun clearOptions() {
                events += "clear"
            }

            override fun abort() {
                events += "abort"
            }

            override fun toast(title: String, message: String?) {
                events += "toast"
            }
        }).reload()
        assertEquals(listOf("apply", "recover"), events)
        assertEquals(listOf("vanilla", "file/a.zip"), repository.selectedIds)
    }

    @Test
    fun `reload progress follows finished listeners`() {
        val repository = repository(vanilla, a)
        repository.select(listOf("vanilla", "file/a.zip"))
        lateinit var reloads: PackReloads
        val seen = mutableListOf<Double>()
        reloads = PackReloads(repository, object : ReloadHooks {
            override fun listeners() = 2
            override fun apply(packs: List<Pack>) {
                seen += reloads.progress
                reloads.steps.prepared()
                seen += reloads.progress
                reloads.steps.prepared()
            }
        })
        reloads.reload()
        assertEquals(1.0, reloads.progress, 1.0e-9)
        assertTrue(seen.first() < seen.last())
    }

    @Test
    fun progress() {
        assertEquals(0.15, PackReloads.progress(0.0, 1.0, 1.0), 1.0E-9)
        assertEquals(1.0, PackReloads.progress(0.9, 2.0, 100.0), 1.0E-9)
        assertEquals(0.5, PackReloads.actualProgress(1, 0, 1, 2, 0, 2), 1.0E-9)
    }

    @Test
    fun `a shader runtime failure recovers, aborts or crashes`() {
        val server = Pack(PackSources.serverId(0, java.util.UUID(0, 1)), "s", PackSource.SERVER, true, PackPosition.TOP, true, null, metadata) { throw UnsupportedOperationException() }

        val repository = repository(vanilla, a)
        repository.select(listOf("vanilla", "file/a.zip"))
        val recovering = Hooks(0)
        PackReloads(repository, recovering).runtimeFailure(IllegalStateException("shader"))
        assertEquals(listOf("recover", "clear", "apply vanilla", "succeeded", "toast resourcePack.load_fail resourcePack.runtime_failure"), recovering.events)

        val aborting = Hooks(0)
        val served = repository(vanilla, server)
        PackReloads(served, aborting).runtimeFailure(IllegalStateException("shader"))
        assertEquals(listOf("recovery failed", "abort", "toast resourcePack.load_fail null"), aborting.events)
        assertEquals(2, served.selected.size)

        val crashing = Hooks(0)
        PackReloads(repository(vanilla), crashing).runtimeFailure(IllegalStateException("shader"))
        assertEquals(listOf("crash"), crashing.events)
    }

    @Test
    fun `reload progress counts prepared listeners and main-thread steps`() {
        val progress = ReloadProgress()
        val seen = mutableListOf<Double>()
        progress.start(4)
        repeat(2) { seen += progress.actual }
        repeat(4) { progress.prepared() }
        repeat(4) { progress.step { seen += progress.actual } }
        // Preparing: nothing prepared of 4 listeners. Then step i of 4 runs: (2 i + 4) / (2 (i + 1) + 4).
        val expected = listOf(0.0, 0.0, 4.0 / 6.0, 6.0 / 8.0, 8.0 / 10.0, 10.0 / 12.0)
        assertEquals(expected.size, seen.size)
        for ((index, value) in expected.withIndex()) assertEquals(value, seen[index], 1.0E-9)
        assertEquals(1.0, progress.actual, 1.0E-9)
        progress.start(0)
        assertEquals(0.0, progress.actual)
        progress.start(2)
        progress.task { assertEquals(0.0, progress.actual) }
        assertEquals(0.5, progress.actual)
    }
}
