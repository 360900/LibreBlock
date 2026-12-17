/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.entities.data.types.registry

import org.libreblock.data.entities.data.types.EntityDataType
import org.libreblock.data.registries.entities.variants.CatVariant
import org.libreblock.data.registries.entities.variants.FrogVariant
import org.libreblock.data.registries.entities.variants.MobVariant
import org.libreblock.data.registries.entities.variants.WolfVariant
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.AbstractRegistry
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer

class VariantsEntityDataType {

    private class VariantType<T>(private val registry: (Registries) -> AbstractRegistry<T>) : RegistryEntityDataType<T> {
        override fun read(buffer: PlayInByteBuffer): T? = read(buffer, registry(buffer.session.registries))
    }

    object CatVariantType : RegistryEntityDataType<CatVariant> by VariantType({ it.catVariants })
    object FrogVariantType : RegistryEntityDataType<FrogVariant> by VariantType({ it.frogVariants })
    object CowVariantType : RegistryEntityDataType<MobVariant> by VariantType({ it.cowVariants })
    object PigVariantType : RegistryEntityDataType<MobVariant> by VariantType({ it.pigVariants })
    object ChickenVariantType : RegistryEntityDataType<MobVariant> by VariantType({ it.chickenVariants })
    object ZombieNautilusVariantType : RegistryEntityDataType<MobVariant> by VariantType({ it.zombieNautilusVariants })
    object WolfVariantType : RegistryEntityDataType<WolfVariant> by VariantType({ it.wolfVariants })

    class SoundVariantType(private val registry: ResourceLocation) : EntityDataType<Int> {
        override fun read(buffer: PlayInByteBuffer): Int {
            val id = buffer.readVarInt()
            val size = buffer.session.registries.synced[registry]?.size ?: 0
            require(id in 0 until size) { "Unknown $registry id $id" }
            return id
        }
    }

    object CatSoundVariantType : EntityDataType<Int> by SoundVariantType(minecraft("cat_sound_variant"))
    object CowSoundVariantType : EntityDataType<Int> by SoundVariantType(minecraft("cow_sound_variant"))
    object WolfSoundVariantType : EntityDataType<Int> by SoundVariantType(minecraft("wolf_sound_variant"))
    object PigSoundVariantType : EntityDataType<Int> by SoundVariantType(minecraft("pig_sound_variant"))
    object ChickenSoundVariantType : EntityDataType<Int> by SoundVariantType(minecraft("chicken_sound_variant"))
}
