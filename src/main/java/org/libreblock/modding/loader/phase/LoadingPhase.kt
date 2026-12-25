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

package org.libreblock.modding.loader.phase

import de.bixilon.kutil.concurrent.worker.unconditional.UnconditionalWorker
import de.bixilon.kutil.file.PathUtil.div
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.latch.AbstractLatch.Companion.child
import de.bixilon.kutil.latch.ParentLatch
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import org.libreblock.modding.loader.ModList
import org.libreblock.modding.loader.ModLoader
import org.libreblock.modding.loader.ModLoadingUtil.construct
import org.libreblock.modding.loader.ModLoadingUtil.postInit
import org.libreblock.modding.loader.ModLoadingUtil.validate
import org.libreblock.modding.loader.ModOptions
import org.libreblock.modding.loader.error.DuplicateModError
import org.libreblock.modding.loader.error.DuplicateProvidedError
import org.libreblock.modding.loader.error.MissingDependencyError
import org.libreblock.modding.loader.mod.LibreBlockMod
import org.libreblock.modding.loader.mod.source.ModSource
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.TreeMap


class LoadingPhase(val name: String) {
    private val path = (ModOptions.path / name.lowercase()).toFile()

    private var latch = SimpleLatch(1)
    var state by observed(PhaseStates.WAITING)
        private set

    private fun inject(list: ModList, source: ModSource, latch: AbstractLatch) {
        val mod = LibreBlockMod(source, this, ParentLatch(4, latch))
        Log.log(LogMessageType.MOD_LOADING, LogLevels.VERBOSE) { "Injecting $source" }
        try {
            source.process(mod)
            val manifest = mod.manifest!!
            val name = manifest.name

            if (name in ModOptions.ignoreMods) {
                mod.latch.count = 0
                return
            }
            if (name in list || name in ModLoader.mods) {
                throw DuplicateModError(name)
            }
            manifest.packages?.provides?.let {
                // ToDO: possible race condition?
                for (providedName in it) {
                    val provided = list[providedName] ?: ModLoader.mods[providedName]
                    if (provided != null) {
                        throw DuplicateProvidedError(mod, provided, providedName)
                    }
                }
            }
            list += mod
            mod.latch.dec()
        } catch (exception: Throwable) {
            Log.log(LogMessageType.MOD_LOADING, LogLevels.WARN) { "Error injecting mod: $source" }
            exception.printStackTrace()
            mod.latch.count = 0
        }
    }

    /** Runs [step] for the [mods] still in the list, one after the other: a mod can count on those it depends on, and is refused when one of them was. */
    private inline fun ModList.each(mods: List<LibreBlockMod>, step: (LibreBlockMod) -> Unit) {
        for (mod in mods) {
            val name = mod.manifest!!.name
            if (this.mods[name] !== mod) continue
            try {
                mod.validate(this)
                step(mod)
                mod.latch.dec()
            } catch (error: Throwable) {
                mod.latch.count = 0
                Log.log(LogMessageType.MOD_LOADING, LogLevels.WARN) { "Can not load mod $name from ${mod.source}: $error" }
                if (error !is MissingDependencyError) error.printStackTrace()
                this -= mod
            }
        }
    }

    fun load(latch: AbstractLatch? = null) {
        if (this.latch.count == 0) throw IllegalStateException("Phase is already loaded!")
        if (ModOptions.disabled || this.name in ModOptions.ignorePhases) {
            this.latch.dec()
            return
        }
        Log.log(LogMessageType.MOD_LOADING, LogLevels.VERBOSE) { "Starting mod load: ${this.name}" }

        val inner = latch.child(1)
        this.state = PhaseStates.LISTING
        if (!path.exists()) {
            path.mkdirs()
            Log.log(LogMessageType.MOD_LOADING, LogLevels.VERBOSE) { "Created mod folders: $path" }
        }

        val files = path.listFiles() ?: emptyArray()
        val additionalSources: Set<ModSource> = ModOptions.additional[this.name] ?: emptySet()
        if (files.isEmpty() && additionalSources.isEmpty()) {
            // no mods to load
            state = PhaseStates.COMPLETE
            inner.dec(); this.latch.dec()
            return
        }
        val list = ModList(TreeMap()) // by name: they are read in parallel, and every start loads them in the same order

        state = PhaseStates.INJECTING
        val worker = UnconditionalWorker()
        for (file in files) {
            worker += add@{ inject(list, ModSource.detect(file) ?: return@add, inner) }
        }
        for (source in additionalSources) {
            worker += add@{ inject(list, source, inner) }
        }
        worker.work(inner)

        state = PhaseStates.VALIDATING
        val sorted = list.sorted()
        list.each(sorted) { it.link(list) }

        state = PhaseStates.CONSTRUCTING
        list.each(sorted) { it.construct() }

        state = PhaseStates.POST_INIT
        list.each(sorted) { it.postInit() }

        ModLoader.mods += list
        state = PhaseStates.COMPLETE
        inner.dec()
        this.latch.dec()
    }

    fun await() {
        if (ModOptions.disabled) return
        latch.await()
    }
}
