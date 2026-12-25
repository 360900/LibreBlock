/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.test

import de.bixilon.kutil.file.PathUtil.div
import org.libreblock.assets.AssetsLoader
import org.libreblock.assets.properties.version.AssetsVersionProperties
import org.libreblock.assets.util.AssetsOptions
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.singleplayer.process.DownloadLock
import org.testng.ISuite
import org.testng.ISuiteListener

/** Fetches the game data the tests share before the first test: only the first run in a build folder downloads it, and no test has to wait for that. */
class GameDataDownload : ISuiteListener {

    override fun onStart(suite: ISuite) {
        val versions = setOfNotNull(IT.VERSION, AssetsVersionProperties.latest)
        DownloadLock.acquire(AssetsOptions.path / "test-download.lock").use { // one test JVM downloads, the others find the files
            OfflineNetwork.download {
                for (version in versions) {
                    val assets = AssetsLoader.create(createProfiles().resources, version, packs = emptyList())
                    assets.load()
                    assets.unload()
                }
            }
        }
    }
}
