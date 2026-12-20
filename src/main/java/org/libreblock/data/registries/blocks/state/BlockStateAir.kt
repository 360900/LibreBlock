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

package org.libreblock.data.registries.blocks.state

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.contract

private val AIR = minecraft("air")

val ResourceLocation.isCanonicalAir: Boolean
    get() = this == AIR

/** Null and every block whose base is air (also cave and void air). */
@OptIn(ExperimentalContracts::class)
fun BlockState?.isAir(): Boolean {
    contract { returns(false) implies (this@isAir != null) }
    return this == null || block.base.air
}

val BlockState?.isCanonicalAir: Boolean
    get() = this == null || block.identifier.isCanonicalAir

/** Only canonical air becomes null; cave and void air stay. */
fun BlockState?.normalizeAir(): BlockState? = if (this == null || block.identifier.isCanonicalAir) null else this
