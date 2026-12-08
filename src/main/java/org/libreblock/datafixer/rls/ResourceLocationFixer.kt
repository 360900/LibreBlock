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

package org.libreblock.datafixer.rls

import de.bixilon.kutil.cast.CastUtil.unsafeNull
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.util.InputStreamUtil.readJson
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.datafixer.Fixer

abstract class ResourceLocationFixer(private val path: ResourceLocation) : Fixer {
    private val renames: Map<ResourceLocation, ResourceLocation> = unsafeNull()


    override fun load() {
        this::renames.forceSet(IntegratedAssets.DEFAULT[this.path.fixer()].readJson())
    }

    open fun fix(identifier: ResourceLocation): ResourceLocation {
        return renames[identifier] ?: identifier
    }


    companion object {

        private fun ResourceLocation.fixer(): ResourceLocation {
            return this.prefix("fixer/").suffix(".json")
        }
    }
}
