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

package org.libreblock.data.world.environment

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.world.environment.AttributeModifier.Override
import org.libreblock.util.KUtil.toResourceLocation
import org.libreblock.data.world.environment.EnvironmentAttributes as A

enum class SkyBox { NONE, OVERWORLD, END }

/** The dimension type's sky box, ceiling, constant attributes and timelines (rendering/sky, rules 5, 7 and 19). */
data class DimensionEnvironment(
    val identifier: ResourceLocation? = null,
    val skybox: SkyBox = SkyBox.OVERWORLD,
    val hasCeiling: Boolean = false,
    val attributes: Map<EnvironmentAttribute<*>, AttributeModifier> = emptyMap(),
    val timelines: List<Timeline> = emptyList(),
) {

    companion object {
        val OVERWORLD = minecraft("overworld")
        val OVERWORLD_CAVES = minecraft("overworld_caves")
        val NETHER = minecraft("the_nether")
        val END = minecraft("the_end")

        private val CAVE_MOOD = AmbientSounds(mood = AmbientMood(minecraft("ambient.cave"), 6000, 8, 2.0))
        private val OVERWORLD_MUSIC = BackgroundMusic(
            default = MusicTrack(minecraft("music.game"), 12000, 24000, false),
            creative = MusicTrack(minecraft("music.creative"), 12000, 24000, false),
        )
        private val END_MUSIC = BackgroundMusic(default = MusicTrack(minecraft("music.end"), 6000, 24000, true))

        private fun overworld() = mapOf<EnvironmentAttribute<*>, AttributeModifier>(
            A.FOG_COLOR to Override(EnvColor.rgb(0xc0d8ff)),
            A.SKY_COLOR to Override(EnvColor.rgb(0x78a7ff)),
            A.CLOUD_COLOR to Override(EnvColor.argb(0xccffffff.toInt())),
            A.AMBIENT_LIGHT_COLOR to Override(EnvColor.rgb(0x0a0a0a)),
            A.HAS_SKY_OCCLUDER to Override(true),
            A.AMBIENT_SOUNDS to Override(CAVE_MOOD),
            A.BACKGROUND_MUSIC to Override(OVERWORLD_MUSIC),
        )

        val SHIPPED: Map<ResourceLocation, DimensionEnvironment> = mapOf(
            OVERWORLD to DimensionEnvironment(OVERWORLD, SkyBox.OVERWORLD, false, overworld(), Timelines.IN_OVERWORLD),
            OVERWORLD_CAVES to DimensionEnvironment(OVERWORLD_CAVES, SkyBox.OVERWORLD, true, overworld(), Timelines.IN_OVERWORLD),
            NETHER to DimensionEnvironment(
                NETHER, SkyBox.NONE, true, mapOf(
                    A.FOG_START to Override(10.0f),
                    A.FOG_END to Override(96.0f),
                    A.AMBIENT_LIGHT_COLOR to Override(EnvColor.rgb(0x302821)),
                    A.SKY_LIGHT_COLOR to Override(EnvColor.rgb(0x7a7aff)),
                    A.SKY_LIGHT_FACTOR to Override(0.0f),
                    A.SKY_LIGHT_LEVEL to Override(4.0f),
                    A.WATER_EVAPORATES to Override(true),
                    A.PIGLINS_ZOMBIFY to Override(false),
                    A.DEFAULT_DRIPSTONE_PARTICLE to Override(minecraft("dripping_dripstone_lava")),
                )
            ),
            END to DimensionEnvironment(
                END, SkyBox.END, false, mapOf(
                    A.FOG_COLOR to Override(EnvColor.rgb(0x181318)),
                    A.AMBIENT_LIGHT_COLOR to Override(EnvColor.rgb(0x3f473f)),
                    A.SKY_LIGHT_COLOR to Override(EnvColor.rgb(0xac60cd)),
                    A.SKY_LIGHT_FACTOR to Override(0.0f),
                    A.AMBIENT_SOUNDS to Override(CAVE_MOOD),
                    A.BACKGROUND_MUSIC to Override(END_MUSIC),
                )
            ),
        )

        private fun shippedTimelines(data: Any?): List<Timeline>? = when (data) {
            null -> null
            is String -> Timelines[data.removePrefix("#").toResourceLocation()]
            is Collection<*> -> data.flatMap { shippedTimelines(it) ?: emptyList() }.distinct()
            else -> null
        }

        private fun serverTimelines(data: Any?, registries: Registries): List<Timeline> {
            val entries = when (data) {
                null -> return emptyList()
                is String -> listOf(data)
                is Collection<*> -> data.map { it as? String ?: throw IllegalArgumentException("Invalid timeline reference $it") }
                else -> throw IllegalArgumentException("Invalid timeline holder set $data")
            }
            for (entry in entries) {
                val id = ResourceLocation.of(entry.removePrefix("#"))
                if (entry.startsWith("#")) require(id in registries.timelineTags) { "Unbound tag reference #$id in minecraft:timeline" }
                else requireNotNull(registries.timelines[id]) { "Unbound reference $id in minecraft:timeline" }
            }
            return if (entries.any { it.startsWith("#") }) TaggedTimelines(entries, registries) else entries.map { registries.timelines[ResourceLocation.of(it)]!! }
        }

        fun deserialize(identifier: ResourceLocation?, data: Map<String, Any>, registries: Registries? = null): DimensionEnvironment {
            val shipped = identifier?.let { SHIPPED[it] }
            val skybox = data["skybox"]?.toString()?.let { name -> SkyBox.entries.firstOrNull { it.name.equals(name.removePrefix("minecraft:"), true) } }
            val attributes = (data["attributes"] as? Map<*, *>)?.let { AttributeModifier.parseMap(it) }
            val timelines = if (registries != null && minecraft("timeline") in registries.syncedData) serverTimelines(data["timelines"], registries)
            else shippedTimelines(data["timelines"]) ?: shipped?.timelines ?: emptyList()
            return DimensionEnvironment(
                identifier = identifier,
                skybox = skybox ?: shipped?.skybox ?: SkyBox.OVERWORLD,
                hasCeiling = (data["has_ceiling"] as? Boolean) ?: (data["has_ceiling"] as? Number)?.let { it.toInt() != 0 } ?: shipped?.hasCeiling ?: false,
                attributes = attributes ?: shipped?.attributes ?: emptyMap(),
                timelines = timelines,
            )
        }
    }
}

/** Timelines of a holder set naming tags, resolved against the registries' current timeline tags (a missing tag is empty). */
private class TaggedTimelines(private val entries: List<String>, private val registries: Registries) : AbstractList<Timeline>() {
    @Volatile private var resolved: Pair<Map<ResourceLocation, List<ResourceLocation>>, List<Timeline>>? = null

    private fun resolve(): List<Timeline> {
        val tags = registries.timelineTags
        resolved?.let { (bound, timelines) -> if (bound === tags) return timelines }
        val timelines = entries.flatMap { entry -> if (entry.startsWith("#")) tags[ResourceLocation.of(entry.removePrefix("#"))].orEmpty() else listOf(ResourceLocation.of(entry)) }.mapNotNull { registries.timelines[it] }
        resolved = tags to timelines
        return timelines
    }

    override val size get() = resolve().size
    override fun get(index: Int) = resolve()[index]
    override fun iterator() = resolve().iterator()
}
