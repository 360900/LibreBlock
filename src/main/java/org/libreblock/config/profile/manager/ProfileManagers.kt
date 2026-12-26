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

package org.libreblock.config.profile.manager

import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.worker.unconditional.UnconditionalWorker
import de.bixilon.kutil.file.watcher.FileWatcherService
import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.client.server.LauncherImport
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.profiles.account.AccountProfileManager
import org.libreblock.config.profile.profiles.audio.AudioProfileManager
import org.libreblock.config.profile.profiles.block.BlockProfileManager
import org.libreblock.config.profile.profiles.controls.ControlsProfileManager
import org.libreblock.config.profile.profiles.entity.EntityProfileManager
import org.libreblock.config.profile.profiles.eros.ErosProfileManager
import org.libreblock.config.profile.profiles.gui.GUIProfileManager
import org.libreblock.config.profile.profiles.other.OtherProfileManager
import org.libreblock.config.profile.profiles.particle.ParticleProfileManager
import org.libreblock.config.profile.profiles.rendering.RenderingProfileManager
import org.libreblock.config.profile.profiles.resources.ResourcesProfileManager
import org.libreblock.config.profile.profiles.session.SessionProfileManager
import org.libreblock.config.profile.storage.ProfileIOManager
import org.libreblock.config.profile.storage.StorageProfileManager
import org.libreblock.data.registries.factory.DefaultFactory
import org.libreblock.singleplayer.SingleplayerProfileManager

object ProfileManagers : DefaultFactory<StorageProfileManager<*>>(
    ErosProfileManager,
    ParticleProfileManager,
    AudioProfileManager,
    EntityProfileManager,
    ResourcesProfileManager,
    AccountProfileManager,
    RenderingProfileManager,
    BlockProfileManager,
    SessionProfileManager,
    GUIProfileManager,
    ControlsProfileManager,
    OtherProfileManager,
    SingleplayerProfileManager.INSTANCE,
) {

    /** [ready] runs once all profiles are loaded; a process starts the thread that saves them only once. */
    fun load(latch: AbstractLatch?, ready: () -> Unit = ProfileIOManager::init) {
        StorageProfileManager.unmoved = ProfileLayoutMigration(ProfileOptions.path, map { it.identifier }).migrate()
        if (ProfileOptions.hotReloading) {
            DefaultThreadPool += { FileWatcherService.start() }
        }
        val worker = UnconditionalWorker()
        var first: Throwable? = null
        for (manager in ProfileManagers) {
            worker += {
                try {
                    manager.start()
                } catch (error: Throwable) {
                    error.printStackTrace()
                    if (first == null) {
                        first = error
                    }
                }
            }
        }
        worker.work(latch)
        first?.let { throw it }

        LauncherImport.run()
        ready()

        //   runLater(5000) {
        //       for (i in 0 until 1000) {
        //           AccountProfileManager.selected.entries[i.toString()] = OfflineAccount(i.toString() + "00", AccountProfileManager.selected.storage)
        //       }
        //   }
    }
}
