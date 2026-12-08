/*
 * OpenBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.openblock.modding.loader.mod

import de.bixilon.kutil.latch.AbstractLatch
import org.openblock.assets.AssetsManager
import org.openblock.modding.loader.LoaderUtil.unloadAll
import org.openblock.modding.loader.mod.manifest.ModManifest
import org.openblock.modding.loader.mod.source.ModSource
import org.openblock.modding.loader.phase.LoadingPhase
import org.xeustechnologies.jcl.JarClassLoader

class OpenBlockMod(
    val source: ModSource,
    val phase: LoadingPhase,
    val latch: AbstractLatch,
) : Comparable<OpenBlockMod> {
    val classLoader = JarClassLoader()
    var manifest: ModManifest? = null
    var assetsManager: AssetsManager? = null
    var main: ModMain? = null


    fun unload() {
        try {
            main = null
            classLoader.unloadAll()
            assetsManager?.unload()
        } catch (error: Throwable) {
            error.printStackTrace()
        }
    }

    override fun compareTo(other: OpenBlockMod): Int {
        val manifest = manifest!!
        val otherManifest = other.manifest!!

        val depends: MutableSet<String> = mutableSetOf()
        manifest.packages?.depends?.let { depends += it }
        manifest.load?.after?.let { depends += it }

        if (otherManifest.name in depends) {
            return 1 // load before with higher priority than rest
        }

        manifest.load?.before?.let {
            if (otherManifest.name in it) {
                return -1 // after
            }
        }

        return 0
    }
}
