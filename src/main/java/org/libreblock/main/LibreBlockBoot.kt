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

package org.libreblock.main

import de.bixilon.kutil.concurrent.pool.ThreadPool
import de.bixilon.kutil.concurrent.worker.tree.TaskTreeBuilder
import de.bixilon.kutil.concurrent.worker.tree.TreeTask
import de.bixilon.kutil.latch.CallbackLatch
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.properties.version.AssetsVersionProperties
import org.libreblock.config.profile.manager.ProfileManagers
import org.libreblock.data.entities.event.EntityEvents
import org.libreblock.data.registries.fallback.FallbackRegistries
import org.libreblock.data.registries.fallback.tags.FallbackTags
import org.libreblock.datafixer.DataFixer
import org.libreblock.modding.loader.phase.DefaultModPhases
import org.libreblock.protocol.versions.VersionLoader
import org.libreblock.terminal.cli.CLI
import org.libreblock.updater.UpdateKey
import org.libreblock.util.logging.LogOptions
import org.libreblock.util.yggdrasil.YggdrasilUtil
import kotlin.system.exitProcess

object LibreBlockBoot {
    val LATCH = CallbackLatch(1)

    fun register(tree: TaskTreeBuilder) {
        tree += TreeTask(identifier = BootTasks.VERSIONS, priority = ThreadPool.Priorities.HIGHER, executor = { latch ->
            try {
                VersionLoader.load(latch)
            } catch (error: Throwable) {
                LogOptions.async = false
                error.printStackTrace()
                exitProcess(-7)
            }
        })
        tree += TreeTask(identifier = BootTasks.PROFILES, dependencies = arrayOf(BootTasks.VERSIONS), priority = ThreadPool.Priorities.HIGHEST, executor = ProfileManagers::load) // servers might have a version set

        tree += TreeTask(identifier = BootTasks.ASSETS_PROPERTIES, dependencies = arrayOf(BootTasks.VERSIONS), executor = AssetsVersionProperties::load)
        tree += TreeTask(identifier = BootTasks.DEFAULT_REGISTRIES, dependencies = arrayOf(BootTasks.VERSIONS), executor = { FallbackTags.load(); FallbackRegistries.load(); EntityEvents.load() })


        tree += TreeTask(identifier = BootTasks.KEYS, executor = { YggdrasilUtil.load(); UpdateKey.load() })

        tree += TreeTask(identifier = BootTasks.ASSETS_OVERRIDE, executor = { latch -> IntegratedAssets.OVERRIDE.load(latch) })
        tree += TreeTask(identifier = BootTasks.MODS, executor = { DefaultModPhases.BOOT.load(it) })
        tree += TreeTask(identifier = BootTasks.DATA_FIXER, executor = { DataFixer.load() })
        tree += TreeTask(identifier = BootTasks.CLI, priority = ThreadPool.Priorities.LOW, executor = CLI::startThread)
    }
}
