/*
 * LibreBlock
 * Copyright (C) 2020-2022 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.bossbar

import de.bixilon.kutil.collections.map.LockMap
import de.bixilon.kutil.concurrent.lock.LockUtil.acquired
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import de.bixilon.kutil.observer.map.MapObserver.Companion.observeMap
import de.bixilon.kutil.observer.map.MapObserver.Companion.observedMap
import java.util.*

class BossbarManager {
    private val _bossbar: LockMap<UUID, Bossbar> = LockMap(LinkedHashMap())
    val bossbars by observedMap(_bossbar)
    var darkSky by observed(false)
    var fog by observed(false)

    init {
        this::bossbars.observeMap(this) {
            for ((_, bossbar) in it.adds) {
                processFlags(bossbar.flags, ignoreRecalculate = true)
                bossbar::flags.observe(this) { flags -> processFlags(flags) }
            }
        }
    }

    /** The bars in arrival order by UUID; a bar added again under a known UUID keeps its place (ui/hud statement 45). */
    fun ordered(): List<Bossbar> = _bossbar.lock.acquired { _bossbar.unsafe.values.toList() }

    private fun processFlags(flags: BossbarFlags, ignoreRecalculate: Boolean = false) {
        var recalculate = false
        if (flags.darkSky) {
            this.darkSky = true
        } else if (this.darkSky) {
            recalculate = true
        }
        if (flags.fog) {
            this.fog = true
        } else if (this.fog) {
            recalculate = true
        }
        if (!ignoreRecalculate && recalculate) {
            calculateFlags()
        }
    }

    private fun calculateFlags() {
        _bossbar.lock.acquire()
        var darkSky = false
        var fog = false
        for (bossbar in _bossbar.values) {
            if (bossbar.flags.darkSky) {
                darkSky = true
            }
            if (bossbar.flags.fog) {
                fog = true
            }
        }
        _bossbar.lock.release()
        this.darkSky = darkSky
        this.fog = fog
    }
}
