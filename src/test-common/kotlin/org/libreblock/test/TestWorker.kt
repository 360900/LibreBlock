/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.test

import de.bixilon.kutil.file.PathUtil.div
import org.libreblock.assets.util.AssetsOptions
import org.libreblock.terminal.RunConfiguration
import java.nio.file.Path

/** One of several test JVMs that run at the same time: each has files of its own, only the downloaded game data is shared. */
object TestWorker {
    /** Differs between the JVMs of a run; none outside of Gradle. */
    private val id: String? = System.getProperty("org.gradle.test.worker")

    /** The folder of this JVM in [folder] */
    fun own(folder: Path) = if (id == null) folder else folder / "worker-$id"

    /** Has to run before anything reads the home. */
    fun separate() {
        val assets = RunConfiguration.home / "assets"
        RunConfiguration.home = own(RunConfiguration.home)
        AssetsOptions.path = assets
    }
}
