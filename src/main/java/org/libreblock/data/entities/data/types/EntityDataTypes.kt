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

package org.libreblock.data.entities.data.types

import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum
import org.libreblock.data.entities.data.types.registry.MotifEntityDataType
import org.libreblock.data.entities.data.types.registry.VariantsEntityDataType

enum class EntityDataTypes(val type: EntityDataType<*>) {
    BYTE(ByteEntityDataType),
    SHORT(ShortEntityDataType),
    INTEGER(IntEntityDataType),
    VAR_INT(VarIntEntityDataType),
    LONG(LongEntityDataType),
    FLOAT(FloatEntityDataType),
    STRING(StringEntityDataType),
    TEXT_COMPONENT(ChatComponentEntityDataType),
    OPTIONAL_TEXT_COMPONENT(OptionalChatComponentEntityDataType),
    ITEM_STACK(ItemStackEntityDataType),
    BOOLEAN(BooleanEntityDataType),
    VEC3I(Vec3iEntityDataType),
    ROTATION(RotationsEntityDataType),
    OPTIONAL_VEC3I(OptionalVec3iEntityDataType),
    DIRECTION(DirectionEntityDataType),
    OPTIONAL_UUID(OptionalUUIDEntityDataType),
    BLOCK_STATE(BlockStateEntityDataType),
    OPTIONAL_BLOCK_STATE(OptionalBlockStateEntityDataType),
    NBT(NbtEntityDataType),
    PARTICLE(ParticleDataEntityDataType),
    VILLAGER_DATA(VillagerDataEntityDataType),
    POSE(PoseEntityDataType),
    OPTIONAL_INTEGER(OptionalIntEntityDataType),
    FIREWORK_DATA(OptionalIntEntityDataType),
    GLOBAL_POSITION(GlobalPositionEntityDataType),
    OPTIONAL_GLOBAL_POSITION(OptionalGlobalPositionEntityDataType),
    MOTIF(MotifEntityDataType),

    VEC3F(Vec3fEntityDataType),
    QUATERNIONF(QuaternionEntityDataType),

    CAT_VARIANT(VariantsEntityDataType.CatVariantType),
    FROG_VARIANT(VariantsEntityDataType.FrogVariantType),

    SNIFFER_STATE(SnifferStateEntityDataType),

    PARTICLES(ParticlesEntityDataType),
    RESOLVABLE_PROFILE(ResolvableProfileEntityDataType),

    CAT_SOUND_VARIANT(VariantsEntityDataType.CatSoundVariantType),
    COW_VARIANT(VariantsEntityDataType.CowVariantType),
    COW_SOUND_VARIANT(VariantsEntityDataType.CowSoundVariantType),
    WOLF_VARIANT(VariantsEntityDataType.WolfVariantType),
    WOLF_SOUND_VARIANT(VariantsEntityDataType.WolfSoundVariantType),
    PIG_VARIANT(VariantsEntityDataType.PigVariantType),
    PIG_SOUND_VARIANT(VariantsEntityDataType.PigSoundVariantType),
    CHICKEN_VARIANT(VariantsEntityDataType.ChickenVariantType),
    CHICKEN_SOUND_VARIANT(VariantsEntityDataType.ChickenSoundVariantType),
    ZOMBIE_NAUTILUS_VARIANT(VariantsEntityDataType.ZombieNautilusVariantType),
    ARMADILLO_STATE(BoundedEntityDataType(3)),
    COPPER_GOLEM_STATE(BoundedEntityDataType(4)),
    COPPER_OXIDATION_STATE(BoundedEntityDataType(3, clamp = true)),
    MAIN_ARM(BoundedEntityDataType(1)),
    DYE_COLOR(BoundedEntityDataType(15)),
    ;

    companion object : ValuesEnum<EntityDataTypes> {
        override val VALUES = values()
        override val NAME_MAP: Map<String, EntityDataTypes> = EnumUtil.getEnumValues(VALUES)
    }
}
