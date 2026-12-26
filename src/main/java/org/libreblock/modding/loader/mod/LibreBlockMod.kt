/*
 * LibreBlock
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

package org.libreblock.modding.loader.mod

import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.assets.AssetsManager
import org.libreblock.modding.loader.ModList
import org.libreblock.modding.loader.ModLoader
import org.libreblock.modding.loader.mod.manifest.ModManifest
import org.libreblock.modding.loader.mod.source.ModSource
import org.libreblock.modding.loader.phase.LoadingPhase

class LibreBlockMod(
    val source: ModSource,
    val phase: LoadingPhase,
    val latch: AbstractLatch,
) {
    val classLoader = ModClassLoader()
    var manifest: ModManifest? = null
    var assetsManager: AssetsManager? = null
    var main: ModMain? = null


    fun unload() {
        try {
            main = null
            classLoader.clear()
            assetsManager?.unload()
        } catch (error: Throwable) {
            error.printStackTrace()
        }
    }

    /** Lets the classes of this mod use those of the mods it declares in `depends`; [phase]: the mods of the phase it is loaded in, those of finished phases count too. */
    fun link(phase: ModList) {
        val mods = manifest!!.packages?.depends.orEmpty().mapNotNullTo(LinkedHashSet()) { phase[it] ?: ModLoader.mods[it] } - this
        classLoader.dependencies = mods.map { it.classLoader }
    }

    /** Whether this mod wants [other] loaded first. */
    internal fun loadsAfter(other: LibreBlockMod): Boolean {
        val load = manifest!!.load
        val packages = manifest!!.packages
        val name = other.manifest!!.name
        val provides = other.manifest!!.packages?.provides ?: emptySet()
        if ((packages?.depends.orEmpty() + load?.after.orEmpty()).any { it == name || it in provides }) return true
        return this.manifest!!.name in other.manifest!!.load?.before.orEmpty()
    }
}
