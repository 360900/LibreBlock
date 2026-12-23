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

package org.libreblock.data.registries.entities

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.json.JsonUtil.toJsonObject
import de.bixilon.kutil.primitive.BooleanUtil.toBoolean
import de.bixilon.kutil.primitive.IntUtil.toInt
import de.bixilon.kutil.unsafe.UnsafeUtil.setUnsafeAccessible
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.language.LanguageUtil.translation
import org.libreblock.data.language.translate.Translatable
import org.libreblock.data.registries.effects.attributes.AttributeType
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.registries.registries.registry.codec.IdentifierCodec
import org.libreblock.datafixer.rls.EntityAttributeFixer.fixEntityAttribute
import org.libreblock.datafixer.rls.EntityTypeFixer.fixEntityType
import org.libreblock.gui.rendering.entities.factory.RegisteredEntityModelFactory
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.KUtil.toResourceLocation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.libreblock.util.nbt.tag.NBTUtil.get
import java.lang.reflect.Modifier
import java.util.*
import kotlin.reflect.KProperty1
import kotlin.reflect.full.companionObject
import kotlin.reflect.jvm.javaField

class EntityType(
    override val identifier: ResourceLocation,
    override val translationKey: ResourceLocation?,
    val width: Float,
    val height: Float,
    val attributes: Map<AttributeType, Double> = emptyMap(),
    val factory: EntityFactory<out Entity>,
    spawnEgg: Item? = null,
    val eyeHeight: Float = height * 0.85f,
    val category: SpawnCategory = SpawnCategory.MISC,
    val fireImmunity: FireImmunity = FireImmunity.VULNERABLE,
    val trackingRange: Int = 5,
    val updateInterval: Int = 3,
    val peaceful: Boolean = true,
    val summonable: Boolean = true,
    val tracksVelocity: Boolean = true,
    val babySize: EntityTypeSize? = null,
    val spawnEggItem: ResourceLocation? = null,
) : RegistryItem(), Translatable {
    var spawnEgg: Item? = spawnEgg
    var modelFactory: RegisteredEntityModelFactory<*>? = null

    fun copy(
        identifier: ResourceLocation = this.identifier,
        translationKey: ResourceLocation? = this.translationKey,
        width: Float = this.width,
        height: Float = this.height,
        attributes: Map<AttributeType, Double> = this.attributes,
        factory: EntityFactory<out Entity> = this.factory,
        spawnEgg: Item? = this.spawnEgg,
        modelFactory: RegisteredEntityModelFactory<*>? = this.modelFactory,
        eyeHeight: Float = this.eyeHeight,
        category: SpawnCategory = this.category,
        fireImmunity: FireImmunity = this.fireImmunity,
        trackingRange: Int = this.trackingRange,
        updateInterval: Int = this.updateInterval,
        peaceful: Boolean = this.peaceful,
        summonable: Boolean = this.summonable,
        tracksVelocity: Boolean = this.tracksVelocity,
        babySize: EntityTypeSize? = this.babySize,
        spawnEggItem: ResourceLocation? = this.spawnEggItem,
    ) = EntityType(
        identifier, translationKey, width, height, attributes, factory, spawnEgg,
        eyeHeight = eyeHeight, category = category, fireImmunity = fireImmunity, trackingRange = trackingRange,
        updateInterval = updateInterval, peaceful = peaceful, summonable = summonable, tracksVelocity = tracksVelocity, babySize = babySize,
        spawnEggItem = spawnEggItem,
    ).also { it.modelFactory = modelFactory }

    fun build(session: PlaySession, position: Vec3d, rotation: EntityRotation, entityData: EntityData?, uuid: UUID?): Entity? {
        return factory.build(session, this, entityData ?: EntityData(session), position, rotation, uuid)
    }

    override fun postInit(registries: Registries) {
        spawnEgg = registries.item[spawnEggItem]
    }

    override fun toString() = identifier.toString()

    companion object : IdentifierCodec<EntityType> {
        override fun deserialize(registries: Registries?, identifier: ResourceLocation, data: Map<String, Any>): EntityType? {
            check(registries != null) { "Registries is null!" }
            val factory = DefaultEntityFactories[identifier.fixEntityType()]

            data["meta", "data"]?.toJsonObject()?.let {
                val fields: MutableMap<String, EntityDataField> = mutableMapOf()
                val dataClass = DefaultEntityFactories.ABSTRACT_ENTITY_DATA_CLASSES[identifier]?.companionObject ?: if (factory != null) factory::class else null
                if (dataClass == null) {
                    Log.log(LogMessageType.LOADING, LogLevels.VERBOSE) { "Can not find entity data class for $identifier, fields $it" }
                    return@let
                }
                for (member in dataClass.members) {
                    if (member !is KProperty1<*, *>) {
                        continue
                    }
                    val field = member.javaField ?: continue
                    if (!Modifier.isStatic(field.modifiers)) {
                        continue
                    }
                    field.setUnsafeAccessible()
                    if (field.type != EntityDataField::class.java) {
                        continue
                    }
                    val dataField = field.get(null) as EntityDataField
                    for (name in dataField.names) {
                        fields[name] = dataField
                    }
                }
                for ((fieldName, index) in it) {
                    val fieldType = fields[fieldName]
                    if (fieldType == null) {
                        Log.log(LogMessageType.LOADING, LogLevels.VERBOSE) { "Can not find entity data $fieldName for $identifier" }
                        continue
                    }
                    registries.entityDataIndexMap[fieldType] = index.toInt()
                }
            }
            if (data["width"] == null) {
                // abstract entity
                return null
            }

            if (factory == null) {
                Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Entity $identifier is not implemented" }
                return null
            }

            val attributes: MutableMap<AttributeType, Double> = mutableMapOf()

            data["attributes"]?.toJsonObject()?.let {
                for ((name, value) in it) {
                    val type = MinecraftAttributes[name.toResourceLocation().fixEntityAttribute()]
                    if (type == null) {
                        Log.log(LogMessageType.LOADING, LogLevels.VERBOSE) { "Can not get entity attribute type: $name" }
                        continue
                    }
                    attributes[type] = (value as Number).toDouble()
                }
            }

            val height = (data["height"] as Number).toFloat()
            return EntityType(
                identifier = identifier,
                translationKey = data["translation_key"]?.toResourceLocation() ?: identifier.translation("entity"),
                width = (data["width"] as Number).toFloat(),
                height = height,
                attributes = attributes,
                factory = factory,
                eyeHeight = (data["eye_height"] as? Number)?.toFloat() ?: (height * 0.85f),
                category = data["category"]?.toString()?.let { SpawnCategory[it] } ?: SpawnCategory.MISC,
                fireImmunity = when (data["fire_immune"]) {
                    true -> FireImmunity.IMMUNE
                    false -> FireImmunity.VULNERABLE
                    "state" -> FireImmunity.BY_STATE
                    else -> FireImmunity.VULNERABLE
                },
                trackingRange = data["tracking_range"]?.toInt() ?: 5,
                updateInterval = data["update_interval"]?.toInt() ?: 3,
                peaceful = data["peaceful"]?.toBoolean() ?: true,
                summonable = data["summonable"]?.toBoolean() ?: true,
                tracksVelocity = data["tracks_velocity"]?.toBoolean() ?: true,
                babySize = data["baby"]?.toJsonObject()?.let {
                    EntityTypeSize((it["width"] as Number).toFloat(), (it["height"] as Number).toFloat(), (it["eye"] as Number).toFloat())
                },
                spawnEggItem = data["spawn_egg_item"]?.toResourceLocation(),
            )
        }
    }
}
