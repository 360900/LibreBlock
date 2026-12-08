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
package org.libreblock.data.registries.particle

import de.bixilon.kutil.json.JsonUtil.toJsonObject
import de.bixilon.kutil.primitive.BooleanUtil.toBoolean
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.registries.registries.registry.codec.IdentifierCodec
import org.libreblock.gui.rendering.particle.DefaultParticleFactory
import org.libreblock.gui.rendering.particle.ParticleFactory
import org.libreblock.gui.rendering.particle.types.Particle
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.util.KUtil.toResourceLocation
import org.libreblock.util.nbt.tag.NBTUtil.listCast

data class ParticleType(
    override val identifier: ResourceLocation,
    val textures: List<ResourceLocation>,
    val overrideLimiter: Boolean = false,
    val factory: ParticleFactory<out Particle>? = null,
) : RegistryItem() {
    var loadedTextures: Array<Texture> = emptyArray()

    fun default(): ParticleData {
        return ParticleData(this)
    }

    override fun toString() = identifier.toString()

    companion object : IdentifierCodec<ParticleType> {

        override fun deserialize(registries: Registries?, identifier: ResourceLocation, data: Map<String, Any>): ParticleType {
            val textures: MutableList<ResourceLocation> = mutableListOf()
            data["render"]?.toJsonObject()?.get("textures")?.listCast<String>()?.let {
                for (texture in it) {
                    textures += texture.toResourceLocation().prefix("particle/").texture()
                }
            }
            val factory = DefaultParticleFactory[identifier]
            return ParticleType(
                identifier = identifier,
                textures = textures,
                overrideLimiter = data["override_limiter"]?.toBoolean() ?: false,
                factory = factory,
            )
        }
    }
}
