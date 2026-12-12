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

package org.libreblock.config.profile.profiles.block

import org.libreblock.config.profile.ProfileLock
import org.libreblock.config.profile.ProfileType
import org.libreblock.config.profile.delegate.primitive.IntDelegate
import org.libreblock.config.profile.profiles.Profile
import org.libreblock.config.profile.profiles.block.lod.LodC
import org.libreblock.config.profile.profiles.block.outline.OutlineC
import org.libreblock.config.profile.profiles.block.rendering.RenderingC
import org.libreblock.config.profile.storage.ProfileStorage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.world.World
import org.libreblock.protocol.network.session.play.settings.ClientSettingsManager
import org.kordamp.ikonli.Ikon
import org.kordamp.ikonli.fontawesome5.FontAwesomeSolid

/**
 * Profile for block rendering
 */
class BlockProfile(
    override var storage: ProfileStorage? = null,
) : Profile {
    override val lock = ProfileLock()

    /**
     * The block view distance in chunks.
     * The own chunk get loaded at 0 view distance. Every value above 1 shows 1 extra ring of chunks
     * Total chunks is calculated as (viewDistance * 2 + 1)^2
     * Must not be negative or exceed 128
     *
     * Other profiles (like entities, ...) also have view distance, but this value is the only one that gets sent to the server.
     * The server may limit the other view distances according to this value
     */
    var viewDistance by IntDelegate(this, DEFAULT_VIEW_DISTANCE, arrayOf(ClientSettingsManager.MIN_VIEW_DISTANCE..ClientSettingsManager.maxViewDistance()))

    /**
     * Ticking (entity, block, particle) is just applied in this distance.
     *
     * Starting from 1.18 the server can set this value per session.
     * The lower value will be used in that case
     * For calculation see viewDistance
     * @see viewDistance
     */
    var simulationDistance by IntDelegate(this, 12, arrayOf(0..World.MAX_VIEW_DISTANCE))

    val outline = OutlineC(this)
    val rendering = RenderingC(this)
    val lod = LodC(this)


    override fun toString(): String {
        return storage?.toString() ?: super.toString()
    }

    companion object : ProfileType<BlockProfile> {
        const val DEFAULT_VIEW_DISTANCE = 12

        override val identifier = libreblock("block")
        override val clazz = BlockProfile::class.java
        override val icon: Ikon get() = FontAwesomeSolid.CUBES

        override fun create(storage: ProfileStorage?) = BlockProfile(storage)
    }
}
