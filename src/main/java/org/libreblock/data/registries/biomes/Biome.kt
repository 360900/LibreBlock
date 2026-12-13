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
package org.libreblock.data.registries.biomes

import de.bixilon.kutil.json.JsonUtil.toJsonObject
import de.bixilon.kutil.primitive.BooleanUtil.toBoolean
import de.bixilon.kutil.primitive.FloatUtil.toFloat
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.util.KUtil.toResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.registries.registries.registry.codec.IdentifierCodec
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.environment.AttributeMap
import org.libreblock.data.world.environment.AttributeModifier
import org.libreblock.data.world.environment.EnvColor
import org.libreblock.data.world.environment.EnvironmentAttribute
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.data.world.environment.ShippedBiomes
import org.libreblock.gui.rendering.tint.TintManager.Companion.jsonTint
import org.libreblock.gui.rendering.tint.item.ItemTintSource
import org.libreblock.gui.rendering.tint.tints.ColorMapTint

data class Biome(
    override val identifier: ResourceLocation,
    val temperature: Float,
    val downfall: Float,
    val skyColor: RGBColor? = null,
    val fogColor: RGBColor? = null,
    val waterColor: RGBColor? = null,
    val waterFogColor: RGBColor? = null,
    val grassColor: RGBColor? = null,
    val foliageColor: RGBColor? = null,
    val dryFoliageColor: RGBColor? = null,
    val grassModifier: GrassColorModifiers = GrassColorModifiers.BIOME_MAP[identifier] ?: GrassColorModifiers.NONE,
    val precipitation: BiomePrecipitation? = null,
    val waterEvaporates: Boolean? = null,
    val defaultDripstoneParticle: ResourceLocation? = null,
    val attributes: AttributeMap = emptyMap(),
    val hasPrecipitation: Boolean = precipitation != null,
    val frozen: Boolean = false,
) : RegistryItem() {
    val temperatureIndex = ColorMapTint.getIndex(temperature)
    val downfallIndex = ColorMapTint.getIndex(downfall * temperature)
    private var container: Array<Biome?>? = null

    /** A container of [size] entries that all hold this biome, shared by every section of only this biome: biome containers are replaced, never written to. */
    fun container(size: Int): Array<Biome?> = container?.takeIf { it.size == size } ?: arrayOfNulls<Biome>(size).also { it.fill(this); container = it }

    override fun toString() = identifier.toString()

    companion object : IdentifierCodec<Biome> {
        private val HEX = Regex("#[0-9a-fA-F]{6}")

        /** A biome effect color: `#RRGGBB` and 3 floats decode opaque, a packed integer keeps its alpha (rendering/item-glint-dye, rule 15; world/biome-blending, Edge cases 3). */
        fun parseColor(value: Any): RGBColor = when (value) {
            is String -> RGBColor((0xFF shl 24) or value.also { require(HEX.matches(it)) { "Invalid biome color: $it" } }.substring(1).toInt(16))
            else -> RGBColor(ItemTintSource.parseRgb(value))
        }

        override fun deserialize(registries: Registries?, identifier: ResourceLocation, data: Map<String, Any>): Biome {
            val effects = data["effects"].toJsonObject() // nbt data
            val attributes = data["attributes"].toJsonObject()
            fun attribute(name: String) = attributes?.get("minecraft:$name") ?: attributes?.get("minecraft:visual/$name")
            fun effect(name: String) = effects?.get(name)?.let { parseColor(it) } ?: data[name]?.jsonTint()
            val skyColor = (data["sky_color"] ?: effects?.get("sky_color") ?: attribute("sky_color"))?.jsonTint()
            val fogColor = (data["fog_color"] ?: effects?.get("fog_color") ?: attribute("fog_color"))?.jsonTint()
            val waterColor = effect("water_color") ?: attribute("water_color")?.jsonTint()
            val waterFogColor = (data["water_fog_color"] ?: effects?.get("water_fog_color") ?: attribute("water_fog_color"))?.jsonTint()
            val grassModifier = (effects?.get("grass_color_modifier") ?: data["grass_color_modifier"])?.let { GrassColorModifiers.parse(it) }

            return Biome(
                identifier = identifier,
                temperature = data["temperature"]?.toFloat() ?: 0.0f,
                downfall = data["downfall"]?.toFloat() ?: 0.0f,
                skyColor = skyColor,
                fogColor = fogColor,
                waterColor = waterColor,
                waterFogColor = waterFogColor,
                grassColor = effect("grass_color"),
                foliageColor = effect("foliage_color"),
                dryFoliageColor = effect("dry_foliage_color"),
                grassModifier = grassModifier ?: if (effects != null) GrassColorModifiers.NONE else GrassColorModifiers.BIOME_MAP[identifier] ?: GrassColorModifiers.NONE,
                precipitation = data["precipitation"]?.let { if (it is Int) BiomePrecipitation.getOrNull(it - 1) else if (it.toString().lowercase() == "none") null else BiomePrecipitation[it] }
                    ?: data["has_precipitation"]?.toBoolean()?.takeIf { it }?.let { if ((data["temperature"]?.toFloat() ?: 0.0f) >= 0.15f) BiomePrecipitation.RAIN else BiomePrecipitation.SNOW },
                waterEvaporates = attribute("gameplay/water_evaporates")?.toBoolean(),
                defaultDripstoneParticle = attribute("visual/default_dripstone_particle")?.toString()?.toResourceLocation(),
                attributes = if (attributes != null) AttributeModifier.parseMap(attributes) else ShippedBiomes[identifier] + legacyAttributes(skyColor, fogColor, waterFogColor),
                hasPrecipitation = data["has_precipitation"]?.toBoolean() ?: data["precipitation"]?.let { it != 0 && it.toString().lowercase() != "none" } ?: false,
                frozen = data["temperature_modifier"]?.toString()?.removePrefix("minecraft:") == "frozen",
            )
        }

        private fun legacyAttributes(sky: RGBColor?, fog: RGBColor?, waterFog: RGBColor?): AttributeMap {
            val result = LinkedHashMap<EnvironmentAttribute<*>, AttributeModifier>()
            sky?.let { result[EnvironmentAttributes.SKY_COLOR] = AttributeModifier.Override(EnvColor.rgb(it.rgb)) }
            fog?.let { result[EnvironmentAttributes.FOG_COLOR] = AttributeModifier.Override(EnvColor.rgb(it.rgb)) }
            waterFog?.let { result[EnvironmentAttributes.WATER_FOG_COLOR] = AttributeModifier.Override(EnvColor.rgb(it.rgb)) }
            return result
        }
    }
}
