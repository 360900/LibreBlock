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

package org.libreblock.gui.rendering.chunk.entities.model

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.DecoratedPotBlockEntity
import org.libreblock.data.registries.blocks.properties.ChestTypes
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.models.block.state.render.BlockRender
import org.libreblock.gui.rendering.particle.ParticleLight
import org.libreblock.gui.rendering.system.base.settings.DefaultSettings
import org.libreblock.util.math.SineTable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** Pure formulas of rendering/block-entity-models, shared by renderers and tests. */
object BlockEntityRenderLogic {
    const val FULL_BRIGHT = 15728880
    const val NO_OVERLAY = 655360

    val DYE_TINTS = intArrayOf(
        -393218, -425955, -3715395, -12930086, -75715, -8337633, -816214, -12103854,
        -6447721, -15295332, -7785800, -12827478, -8170446, -10585066, -5231066, -14869215,
    )

    val BRIGHT_SIGN_COLORS = intArrayOf(
        -1, -38881, -65281, -6635315, -256, -4194560, -38476, -8355712, -2894893, -16711681,
        -6283024, -16776961, -7650029, -16711936, -65536, -16777216,
    )

    fun rgb(argb: Int) = RGBColor(argb and 0xFFFFFF)

    fun dyeTint(color: DyeColors?) = DYE_TINTS[color?.ordinal ?: 0]

    fun combineLight(first: LightLevel, second: LightLevel) = first.max(second)

    /** Packed light: block level times 16 plus sky level times 1048576. */
    fun packedLight(light: LightLevel) = light.block * 16 + light.sky * 1048576

    fun combineLight(first: Int, second: Int): Int {
        val block = maxOf(first shr 4 and 0xF, second shr 4 and 0xF)
        val sky = maxOf(first shr 20 and 0xF, second shr 20 and 0xF)
        return (block shl 4) or (sky shl 20)
    }

    /**
     * Crumbling texture coordinates of a block-space quad: the break texture projected along the quad normal, one texture per block,
     * moved into 0 to 1 per quad (a quad longer than a block is compressed to fit, as packed coordinates cannot repeat).
     */
    fun decalUVs(positions: FloatArray): FloatArray {
        val ax = positions[3] - positions[0]; val ay = positions[4] - positions[1]; val az = positions[5] - positions[2]
        val bx = positions[6] - positions[0]; val by = positions[7] - positions[1]; val bz = positions[8] - positions[2]
        val nx = abs(ay * bz - az * by)
        val ny = abs(az * bx - ax * bz)
        val nz = abs(ax * by - ay * bx)
        val uvs = FloatArray(8)
        for (vertex in 0 until 4) {
            val x = positions[vertex * 3]; val y = positions[vertex * 3 + 1]; val z = positions[vertex * 3 + 2]
            uvs[vertex * 2] = if (nx >= ny && nx >= nz) z else x
            uvs[vertex * 2 + 1] = if (ny > nx && ny >= nz) z else 1.0f - y
        }
        for (axis in 0 until 2) {
            var min = Float.MAX_VALUE
            var max = -Float.MAX_VALUE
            for (vertex in 0 until 4) { min = minOf(min, uvs[vertex * 2 + axis]); max = maxOf(max, uvs[vertex * 2 + axis]) }
            val start = floor(min)
            val span = maxOf(1.0f, kotlin.math.ceil(max - start))
            for (vertex in 0 until 4) uvs[vertex * 2 + axis] = (uvs[vertex * 2 + axis] - start) / span
        }
        return uvs
    }

    // chests

    enum class ChestMaterial(val path: String) {
        ENDER("ender"),
        CHRISTMAS("christmas"),
        TRAPPED("trapped"),
        COPPER("copper"),
        COPPER_EXPOSED("copper_exposed"),
        COPPER_WEATHERED("copper_weathered"),
        COPPER_OXIDIZED("copper_oxidized"),
        REGULAR("normal"),
    }

    fun chestMaterial(copper: String?, ender: Boolean, trapped: Boolean, christmas: Boolean): ChestMaterial = when {
        copper != null -> when (copper) {
            "exposed" -> ChestMaterial.COPPER_EXPOSED
            "weathered" -> ChestMaterial.COPPER_WEATHERED
            "oxidized" -> ChestMaterial.COPPER_OXIDIZED
            else -> ChestMaterial.COPPER
        }

        ender -> ChestMaterial.ENDER
        christmas -> ChestMaterial.CHRISTMAS
        trapped -> ChestMaterial.TRAPPED
        else -> ChestMaterial.REGULAR
    }

    fun chestSprite(material: ChestMaterial, type: ChestTypes): String {
        if (material == ChestMaterial.ENDER) return "entity/chest/ender"
        val suffix = when (type) {
            ChestTypes.LEFT -> "_left"
            ChestTypes.RIGHT -> "_right"
            else -> ""
        }
        return "entity/chest/${material.path}$suffix"
    }

    fun chestModel(type: ChestTypes): BlockEntityModel = when (type) {
        ChestTypes.LEFT -> BlockEntityModels.CHEST_LEFT
        ChestTypes.RIGHT -> BlockEntityModels.CHEST_RIGHT
        else -> BlockEntityModels.CHEST_SINGLE
    }

    fun chestFacingY(facing: Directions) = when (facing) {
        Directions.NORTH -> 180.0f
        Directions.WEST -> 90.0f
        Directions.EAST -> 270.0f
        else -> 0.0f
    }

    fun chestAngle(openness: Float, block: Boolean): Float {
        val smoothed = if (block) 1.0f - (1.0f - openness) * (1.0f - openness) * (1.0f - openness) else openness
        return -PI.toFloat() / 2 * smoothed
    }

    // shulker boxes

    fun shulkerSprite(color: DyeColors?): String = "entity/shulker/shulker" + (color?.let { "_" + it.name.lowercase() } ?: "")

    fun shulkerProgress(previous: Float, progress: Float, partial: Float) = previous + (progress - previous) * partial

    fun shulkerFacing(facing: Directions): Vec3f = when (facing) {
        Directions.DOWN -> Vec3f(180.0f, 0.0f, 0.0f)
        Directions.UP -> Vec3f(0.0f)
        Directions.NORTH -> Vec3f(90.0f, 0.0f, 180.0f)
        Directions.SOUTH -> Vec3f(90.0f, 0.0f, 0.0f)
        Directions.WEST -> Vec3f(90.0f, 0.0f, 90.0f)
        Directions.EAST -> Vec3f(90.0f, 0.0f, -90.0f)
    }.let { Vec3f(Math.toRadians(it.x.toDouble()).toFloat(), Math.toRadians(it.y.toDouble()).toFloat(), Math.toRadians(it.z.toDouble()).toFloat()) }

    // banners

    fun bannerAngle(segment: Int) = 22.5f * segment * PI.toFloat() / 180.0f

    fun bannerWallAngle(facing: Directions) = Math.toRadians(chestFacingY(facing).toDouble()).toFloat()

    /** Base color of a banner block from its id, such as `red_banner` or `red_wall_banner` (behavior 20). */
    fun bannerColor(path: String) = DyeColors.NAME_MAP[path.removeSuffix("_wall_banner").removeSuffix("_banner")]

    fun bannerPhase(blockX: Int, blockY: Int, blockZ: Int, gameTime: Long, partial: Float): Float {
        val sum = Math.floorMod(blockX * 7L + blockY * 9L + blockZ * 13L + gameTime, 100L)
        return (sum + partial) / 100.0f
    }

    fun bannerFlagXRotation(phase: Float) = PI.toFloat() * (-0.0125f + 0.01f * SineTable.cos((2 * PI.toFloat() * phase).toDouble()))

    // signs

    fun signLineY(line: Int, hanging: Boolean): Float {
        val height = if (hanging) 9.0f else 10.0f
        return line * height - 4 * height / 2
    }

    data class SignText(val color: Int, val outline: Int?, val fullBright: Boolean)

    /** Text fill color, optional outline and light kind of one sign side. */
    fun signText(dye: DyeColors, glowing: Boolean, outlineVisible: Boolean): SignText {
        val bright = BRIGHT_SIGN_COLORS[dye.ordinal]
        if (!glowing) return SignText(darkColor(bright), null, false)
        val outline = if (dye == DyeColors.BLACK) -988212 else if (outlineVisible) darkColor(bright) else null
        return SignText(bright, outline, true)
    }

    fun signOutlineVisible(distance2: Double) = distance2 < 256.0

    /** One draw of a sign line: an outline copy moved by ([dx], [dy]) shadow offsets in normal mode, or the fill in polygon offset mode. */
    data class SignPass(val color: Int, val dx: Int, val dy: Int, val outline: Boolean) {
        val polygonOffset get() = !outline
    }

    val SIGN_OUTLINE_OFFSETS = listOf(-1 to -1, -1 to 0, -1 to 1, 0 to -1, 0 to 1, 1 to -1, 1 to 0, 1 to 1)

    /** rendering/text statement 35: the eight outline copies in order, then the fill. */
    fun signPasses(text: SignText): List<SignPass> = text.outline?.let { color -> SIGN_OUTLINE_OFFSETS.map { SignPass(color, it.first, it.second, true) } }.orEmpty() + SignPass(text.color, 0, 0, false)

    fun signLineX(width: Int) = -(width / 2)

    fun darkColor(argb: Int): Int {
        val alpha = (argb ushr 24) and 0xFF
        val red = (((argb ushr 16) and 0xFF) * 0.4f).toInt()
        val green = (((argb ushr 8) and 0xFF) * 0.4f).toInt()
        val blue = ((argb and 0xFF) * 0.4f).toInt()
        return (alpha shl 24) or (red shl 16) or (green shl 8) or blue
    }

    // skulls

    fun skullGroundAngle(segment: Int) = 22.5f * segment * PI.toFloat() / 180.0f

    fun skullWallY(facing: Directions) = Math.toRadians(chestFacingY(facing.inverted).toDouble()).toFloat()

    fun dragonJaw(animation: Float) = 0.2f * (sin(0.2f * PI.toFloat() * animation) + 1.0f)

    fun piglinLeftEar(animation: Float) = -0.2f * (cos(0.24f * PI.toFloat() * animation) + 2.5f)

    fun piglinRightEar(animation: Float) = 0.2f * (cos(0.2f * PI.toFloat() * animation) + 2.5f)

    private val PLAYER_SKINS = arrayOf("alex", "ari", "efe", "kai", "makena", "noor", "steve", "sunny", "zuri")

    fun playerSkinIndex(most: Long, least: Long): Int {
        val folded = most xor least
        val h = (folded ushr 32 xor folded).toInt()
        return Math.floorMod(h, 18)
    }

    /** Default skin index of a resolvable profile given as NBT: its id, else the offline id of its name, else the all-zero id. */
    fun profileSkinIndex(profile: Any?): Int {
        val id = profileUuid(profile)
        return playerSkinIndex(id.mostSignificantBits, id.leastSignificantBits)
    }

    /** The id of a profile (block entity `id` or item component `uuid`), else the offline id of its name, else the all-zero id. */
    fun profileUuid(profile: Any?): java.util.UUID = when (profile) {
        is String -> offlineId(profile)
        is Map<*, *> -> profileId(profile["id"] ?: profile["uuid"]) ?: (profile["name"] as? String)?.let { offlineId(it) } ?: java.util.UUID(0L, 0L)
        else -> java.util.UUID(0L, 0L)
    }

    /** The texture file of the profile's `texture` skin override (item component key `body`), or null. */
    fun profileOverride(profile: Any?): String? = (profile as? Map<*, *>)?.let { it["texture"] ?: it["body"] }?.let { profileTextureOverride(it.toString()) }

    /** The signed `textures` property of a profile as value and signature, or null. */
    fun profileTextures(profile: Any?): Pair<String, String>? {
        val properties = (profile as? Map<*, *>)?.get("properties") as? List<*> ?: return null
        for (property in properties) {
            if (property !is Map<*, *> || property["name"] != "textures") continue
            return Pair(property["value"]?.toString() ?: continue, property["signature"]?.toString() ?: continue)
        }
        return null
    }

    fun offlineId(name: String): java.util.UUID = java.util.UUID.nameUUIDFromBytes("OfflinePlayer:$name".toByteArray(Charsets.UTF_8))

    /** A profile id given as UUID, four ints or text; null otherwise. */
    fun profileId(value: Any?): java.util.UUID? {
        val ints = when (value) {
            is java.util.UUID -> return value
            is IntArray -> value.toList()
            is List<*> -> value.map { (it as? Number)?.toInt() ?: return null }
            is String -> return runCatching { java.util.UUID.fromString(value) }.getOrNull()
            else -> return null
        }
        if (ints.size != 4) return null
        return java.util.UUID((ints[0].toLong() shl 32) or (ints[1].toLong() and 0xFFFFFFFFL), (ints[2].toLong() shl 32) or (ints[3].toLong() and 0xFFFFFFFFL))
    }

    const val DEFAULT_SKIN = 6

    fun skullTexture(kind: String) = when (kind) {
        "skeleton" -> "minecraft:textures/entity/skeleton/skeleton.png"
        "wither_skeleton" -> "minecraft:textures/entity/skeleton/wither_skeleton.png"
        "zombie" -> "minecraft:textures/entity/zombie/zombie.png"
        "creeper" -> "minecraft:textures/entity/creeper/creeper.png"
        "dragon" -> "minecraft:textures/entity/enderdragon/dragon.png"
        "piglin" -> "minecraft:textures/entity/piglin/piglin.png"
        else -> "minecraft:" + playerSkin(DEFAULT_SKIN)
    }

    /** The texture file of a profile `texture` override: textures/<path>.png in its namespace. */
    fun profileTextureOverride(texture: String): String {
        val namespace = if (':' in texture) texture.substringBefore(':') else "minecraft"
        return "$namespace:textures/${texture.substringAfter(':')}.png"
    }

    fun playerSkin(index: Int): String {
        val type = if (index < 9) "slim" else "wide"
        return "textures/entity/player/$type/${PLAYER_SKINS[index % 9]}.png"
    }

    // bells

    fun bellRotation(ticks: Float, direction: Directions?): Vec3f {
        if (direction == null) return Vec3f.EMPTY
        val base = SineTable.sin((ticks / PI.toFloat()).toDouble()) / (4.0f + ticks / 3.0f)
        return when (direction) {
            Directions.NORTH -> Vec3f(-base, 0.0f, 0.0f)
            Directions.SOUTH -> Vec3f(base, 0.0f, 0.0f)
            Directions.EAST -> Vec3f(0.0f, 0.0f, -base)
            Directions.WEST -> Vec3f(0.0f, 0.0f, base)
            else -> Vec3f.EMPTY
        }
    }

    // decorated pots

    fun potFacingAngle(facing: Directions) = Math.toRadians((180.0f - chestFacingY(facing)).toDouble()).toFloat()

    fun potPatternSprite(pattern: String) = "entity/decorated_pot/${pattern}_pottery_pattern"

    /** The pottery pattern of a decoration item, or null for the blank side. */
    fun potPattern(item: String?): String? {
        val path = item?.substringAfter(':') ?: return null
        if (!path.endsWith("_pottery_sherd")) return null
        return path.removeSuffix("_pottery_sherd").takeIf { it in BlockEntityModelRegistry.POT_PATTERNS }
    }

    val POT_SIDES = listOf("back", "left", "right", "front")

    /** The side models of [pot] from its current decorations, in [POT_SIDES] order. */
    fun potSides(pot: DecoratedPotBlockEntity) = POT_SIDES.map { BlockEntityModelRegistry.potSide(pot.side(it), it) }

    fun bannerPatternSprite(pattern: String, prefix: String = "entity/banner/"): ResourceLocation {
        val asset = ResourceLocation.of(pattern)
        return ResourceLocation(asset.namespace, prefix + asset.path)
    }

    // conduits

    fun conduitPhase(ticks: Long) = (ticks / 66 % 3).toInt()

    fun conduitRotation(rotation: Float, partial: Float, active: Boolean) = (if (active) rotation + partial else rotation) * -0.0375f

    fun conduitBob(ticks: Long, partial: Float): Float {
        val u = SineTable.sin(((ticks + partial) * 0.1f).toDouble()) / 2.0f + 0.5f
        return 0.3f + 0.2f * (u * u + u)
    }

    // enchanting table and lectern books

    fun bookHeight(time: Float) = 0.1f + 0.01f * SineTable.sin((0.1f * time).toDouble())

    fun bookOpenness(time: Float, open: Float) = (1.25f + 0.1f * sin(0.02f * time)) * open

    fun bookPageFlip(flip: Float, second: Boolean): Float = ((flip + if (second) 0.75f else 0.25f) - floor(flip + if (second) 0.75f else 0.25f)) * 1.6f - 0.3f

    fun bookLidRotation(openness: Float, left: Boolean) = if (left) PI.toFloat() + openness else -openness

    /** Book part poses for the final openness and the two page flips; page X positions are in model pixels. */
    fun bookPoses(openness: Float, flip1: Float, flip2: Float): Map<String, CodeModelRenderer.PartPose> {
        val x = sin(openness)
        return mapOf(
            "left_lid" to CodeModelRenderer.PartPose(rotation = Vec3f(0.0f, bookLidRotation(openness, true), 0.0f)),
            "right_lid" to CodeModelRenderer.PartPose(rotation = Vec3f(0.0f, bookLidRotation(openness, false), 0.0f)),
            "left_pages" to CodeModelRenderer.PartPose(rotation = Vec3f(0.0f, openness, 0.0f), translation = Vec3f(x, 0.0f, 0.0f)),
            "right_pages" to CodeModelRenderer.PartPose(rotation = Vec3f(0.0f, -openness, 0.0f), translation = Vec3f(x, 0.0f, 0.0f)),
            "flip1" to CodeModelRenderer.PartPose(rotation = Vec3f(0.0f, openness - 2 * openness * flip1, 0.0f), translation = Vec3f(x, 0.0f, 0.0f)),
            "flip2" to CodeModelRenderer.PartPose(rotation = Vec3f(0.0f, openness - 2 * openness * flip2, 0.0f), translation = Vec3f(x, 0.0f, 0.0f)),
        )
    }

    // beacons

    fun beaconTime(gameTime: Long, partial: Float) = (gameTime % 40).toFloat() + partial

    fun beaconRadiusScale(cameraDistance: Float, scoping: Boolean) = if (scoping) 1.0f else maxOf(1.0f, cameraDistance / 96.0f)

    fun beaconVOffset(animationTime: Float, length: Float): Float {
        val scroll = if (length < 0) animationTime else -animationTime
        val value = 0.2f * scroll - floor(0.1f * scroll)
        return value - floor(value)
    }

    fun beaconSolidTop(length: Float, scale: Float, radius: Float, animationTime: Float) =
        length * scale * 0.5f / radius - 1.0f + beaconVOffset(animationTime, length)

    fun beaconGlowTop(length: Float, scale: Float, animationTime: Float) =
        length * scale - 1.0f + beaconVOffset(animationTime, length)

    fun beaconRing(radius: Float, rotationDegrees: Float): Array<Vec3f> {
        val angle = Math.toRadians(rotationDegrees.toDouble()).toFloat()
        val cos = cos(angle)
        val sin = sin(angle)
        val corners = arrayOf(Vec3f(0.0f, 0.0f, radius), Vec3f(radius, 0.0f, 0.0f), Vec3f(0.0f, 0.0f, -radius), Vec3f(-radius, 0.0f, 0.0f))
        return Array(corners.size) {
            val x = corners[it].x * cos + corners[it].z * sin
            val z = corners[it].z * cos - corners[it].x * sin
            Vec3f(0.5f + x, 0.0f, 0.5f + z)
        }
    }

    fun beaconGlowRing(radius: Float): Array<Vec3f> = arrayOf(
        Vec3f(0.5f - radius, 0.0f, 0.5f - radius), Vec3f(0.5f + radius, 0.0f, 0.5f - radius),
        Vec3f(0.5f + radius, 0.0f, 0.5f + radius), Vec3f(0.5f - radius, 0.0f, 0.5f + radius),
    )

    fun beaconRotation(animationTime: Float) = animationTime * 2.25f - 45.0f

    data class BeamVertex(val x: Float, val y: Float, val z: Float, val u: Float, val v: Float)

    /** One open tube of four quads, each from its first corner (U 1) to the next corner (U 0). */
    fun beamLayer(ring: Array<Vec3f>, start: Float, length: Float, vTop: Float, animationTime: Float): List<BeamVertex> {
        val vBottom = -1.0f + beaconVOffset(animationTime, length)
        val top = start + length
        val vertices = ArrayList<BeamVertex>(16)
        for (index in ring.indices) {
            val first = ring[index]
            val second = ring[(index + 1) % ring.size]
            vertices += BeamVertex(first.x, top, first.z, 1.0f, vTop)
            vertices += BeamVertex(first.x, start, first.z, 1.0f, vBottom)
            vertices += BeamVertex(second.x, start, second.z, 0.0f, vBottom)
            vertices += BeamVertex(second.x, top, second.z, 0.0f, vTop)
        }
        return vertices
    }

    fun beamSolid(start: Float, length: Float, scale: Float, radius: Float, animationTime: Float) =
        beamLayer(beaconRing(radius, beaconRotation(animationTime)), start, length, beaconSolidTop(length, scale, radius, animationTime), animationTime)

    fun beamGlow(start: Float, length: Float, scale: Float, radius: Float, animationTime: Float) =
        beamLayer(beaconGlowRing(radius), start, length, beaconGlowTop(length, scale, animationTime), animationTime)

    data class BeamSection(val start: Int, val height: Int, val color: Int)

    fun beaconSections(heights: List<Int>, colors: List<Int>): List<BeamSection> {
        var start = 0
        return heights.mapIndexed { index, height ->
            val section = BeamSection(start, if (index == heights.lastIndex) 2048 else height, colors[index])
            start += height
            section
        }
    }

    fun glowColor(argb: Int) = (argb and 0xFFFFFF) or (32 shl 24)

    // end portal and gateway

    /** Unit cube face vertices in the emission order of the end cube. */
    val END_CUBE_FACES: Map<Directions, FloatArray> = mapOf(
        Directions.DOWN to floatArrayOf(0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 1f),
        Directions.UP to floatArrayOf(0f, 1f, 0f, 0f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 0f),
        Directions.NORTH to floatArrayOf(1f, 1f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 0f, 1f, 0f),
        Directions.SOUTH to floatArrayOf(0f, 1f, 1f, 0f, 0f, 1f, 1f, 0f, 1f, 1f, 1f, 1f),
        Directions.WEST to floatArrayOf(0f, 1f, 0f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 1f, 1f),
        Directions.EAST to floatArrayOf(1f, 1f, 1f, 1f, 0f, 1f, 1f, 0f, 0f, 1f, 1f, 0f),
    )

    val END_PORTAL_FACES = setOf(Directions.UP, Directions.DOWN)

    fun endPortalY(value: Float) = 0.375f + value * 0.375f

    data class GatewayBeam(val percent: Float, val amount: Float, val height: Int, val magenta: Boolean)

    fun gatewayBeam(age: Long, cooldown: Int, partial: Float, maxY: Int): GatewayBeam? {
        val spawning = age < 200
        if (!spawning && cooldown <= 0) return null
        val percent = if (spawning) ((age + partial) / 200.0f).coerceIn(0.0f, 1.0f) else 1.0f - ((cooldown - partial) / 40.0f).coerceIn(0.0f, 1.0f)
        val amount = SineTable.sin((PI.toFloat() * percent).toDouble())
        val height = floor(amount.toDouble() * (if (spawning) maxY else 50)).toInt()
        if (height <= 0) return null
        return GatewayBeam(percent, amount, height, spawning)
    }

    // campfires

    fun campfireSeed(position: BlockPosition, slot: Int) = packedPosition(position).toInt() + slot

    fun campfireDirection(slot: Int, facing: Directions): Directions {
        val facingId = when (facing) {
            Directions.SOUTH -> 0
            Directions.WEST -> 1
            Directions.NORTH -> 2
            Directions.EAST -> 3
            else -> 0
        }
        return arrayOf(Directions.SOUTH, Directions.WEST, Directions.NORTH, Directions.EAST)[Math.floorMod(slot + facingId, 4)]
    }

    // brushable blocks

    fun brushableOffset(progress: Int, hit: Directions): Vec3f {
        val completion = progress / 10.0f * 0.75f
        return when (hit) {
            Directions.EAST -> Vec3f(0.73f + completion, 0.0f, 0.5f)
            Directions.WEST -> Vec3f(0.25f - completion, 0.0f, 0.5f)
            Directions.UP -> Vec3f(0.5f, 0.25f + completion, 0.5f)
            Directions.DOWN -> Vec3f(0.5f, -0.23f - completion, 0.5f)
            Directions.NORTH -> Vec3f(0.5f, 0.0f, 0.25f - completion)
            Directions.SOUTH -> Vec3f(0.5f, 0.0f, 0.73f + completion)
        }
    }

    /** The light at the block in the hit direction, with the brushable [state] supplying the emissive rendering and the light emission. */
    fun brushableLight(state: BlockState, neighbour: LightLevel): LightLevel {
        if (ParticleLight.emissive(state)) return LightLevel.MAX
        return neighbour.with(block = maxOf(neighbour.block, state.luminance))
    }

    /** Total Y rotation in degrees: 75, then 11 more, plus 90 when hit from the east or west. */
    fun brushableRotation(hit: Directions) = 75.0f + 11.0f + if (hit == Directions.EAST || hit == Directions.WEST) 90.0f else 0.0f

    // shelves

    fun shelfYaw(facing: Directions) = if (facing.axis == org.libreblock.data.Axes.Y) 180.0f else -chestFacingY(facing)

    /** The low 32 bits of the mixed block position long plus the slot index. */
    fun shelfSeed(position: BlockPosition, slot: Int): Int {
        val packed = packedPosition(position)
        return (packed xor (packed ushr 32)).toInt() + slot
    }

    private fun packedPosition(position: BlockPosition) = (position.x.toLong() and 0x3FFFFFF shl 38) or (position.z.toLong() and 0x3FFFFFF shl 12) or (position.y.toLong() and 0xFFF)

    fun shelfOffset(index: Int, alignToBottom: Boolean) = Vec3f((index - 1) * 0.3125f, if (alignToBottom) -0.25f else 0.0f, -0.25f)

    /** Y translation in item-model units after the 0.25 scale. */
    fun shelfItemY(alignToBottom: Boolean, minY: Float, maxY: Float) = -minY - if (alignToBottom) 0.0f else (maxY - minY) / 2

    // spawners, trial spawners and vaults

    fun spawnerScale(width: Float, height: Float): Float {
        val larger = maxOf(width, height)
        return if (larger > 1.0f) 0.53125f / larger else 0.53125f
    }

    fun spawnerSpin(previous: Double, current: Double, partial: Float) = (previous + (current - previous) * partial).toFloat() * 10.0f

    /** Display mob placement after the translation to 0.5, 0.4, 0.5: Y rotation by [spin] degrees, down 0.2, X rotation -30 degrees, then the scale. */
    fun spawnerTransform(spin: Float, width: Float, height: Float): Mat4f = MMat4f().apply {
        rotateYAssign(Math.toRadians(spin.toDouble()).toFloat())
        translateAssign(Vec3f(0.0f, -0.2f, 0.0f))
        rotateXAssign(Math.toRadians(-30.0).toFloat())
        scaleAssign(spawnerScale(width, height))
    }.unsafe

    fun vaultAmount(count: Int) = when {
        count <= 1 -> 1
        count <= 16 -> 2
        count <= 32 -> 3
        count <= 48 -> 4
        else -> 5
    }

    /** Item cluster copy offsets, drawn from the legacy seeded generator (java.util.Random is that generator). */
    fun clusterOffsets(amount: Int, depth: Float, seed: Long): List<Vec3f> {
        val random = java.util.Random(seed)
        fun next() = random.nextFloat() * 2.0f - 1.0f
        if (depth > 0.0625f) return List(amount) { if (it == 0) Vec3f.EMPTY else Vec3f(0.15f * next(), 0.15f * next(), 0.15f * next()) }
        val spacing = 1.5f * depth
        var z = -spacing * (amount - 1) / 2
        val offsets = ArrayList<Vec3f>(amount)
        for (copy in 0 until amount) {
            offsets += if (copy == 0) Vec3f(0.0f, 0.0f, z) else Vec3f(0.075f * next(), 0.075f * next(), z)
            z += spacing
        }
        return offsets
    }

    fun spin(previous: Float, current: Float, partial: Float): Float {
        var delta = current - previous
        while (delta >= 180.0f) delta -= 360.0f
        while (delta < -180.0f) delta += 360.0f
        return previous + delta * partial
    }

    // structure blocks

    const val STRUCTURE_WHITE = -1710619
    val STRUCTURE_ORIGIN_EDGES = intArrayOf(-34953, -8913033, -8947713)

    /** Channel-wise product of the 90 percent white outline and an ARGB tint. */
    fun structureTint(argb: Int): Int {
        fun channel(shift: Int) = (((argb ushr shift) and 0xFF) * 229 / 255) shl shift
        return (argb and 0xFF000000.toInt()) or channel(16) or channel(8) or channel(0)
    }

    data class StructureEdge(val from: Vec3f, val to: Vec3f, val color: Int)

    /** The twelve edges of the box spanned by two opposite corners; the three leaving its minimum corner along +X, +Y and +Z are tinted. */
    fun structureEdges(a: Vec3f, b: Vec3f): List<StructureEdge> {
        val white = STRUCTURE_WHITE
        val (x0, y0, z0) = Triple(minOf(a.x, b.x), minOf(a.y, b.y), minOf(a.z, b.z))
        val (x1, y1, z1) = Triple(maxOf(a.x, b.x), maxOf(a.y, b.y), maxOf(a.z, b.z))
        return listOf(
            StructureEdge(Vec3f(x0, y0, z0), Vec3f(x1, y0, z0), structureTint(STRUCTURE_ORIGIN_EDGES[0])),
            StructureEdge(Vec3f(x0, y0, z0), Vec3f(x0, y1, z0), structureTint(STRUCTURE_ORIGIN_EDGES[1])),
            StructureEdge(Vec3f(x0, y0, z0), Vec3f(x0, y0, z1), structureTint(STRUCTURE_ORIGIN_EDGES[2])),
            StructureEdge(Vec3f(x1, y0, z0), Vec3f(x1, y1, z0), white),
            StructureEdge(Vec3f(x1, y0, z0), Vec3f(x1, y0, z1), white),
            StructureEdge(Vec3f(x0, y1, z0), Vec3f(x1, y1, z0), white),
            StructureEdge(Vec3f(x0, y1, z0), Vec3f(x0, y1, z1), white),
            StructureEdge(Vec3f(x0, y0, z1), Vec3f(x1, y0, z1), white),
            StructureEdge(Vec3f(x0, y0, z1), Vec3f(x0, y1, z1), white),
            StructureEdge(Vec3f(x1, y1, z0), Vec3f(x1, y1, z1), white),
            StructureEdge(Vec3f(x1, y0, z1), Vec3f(x1, y1, z1), white),
            StructureEdge(Vec3f(x0, y1, z1), Vec3f(x1, y1, z1), white),
        )
    }

    /** Invisible block cell outline color as ARGB, or null for an unclassified cell. */
    fun structureCellColor(path: String): Int? = when (path) {
        "air", "cave_air", "void_air" -> 0xFF7F7FFF.toInt()
        "structure_void" -> 0xFFFFBFBF.toInt()
        "barrier" -> -65536
        "light" -> -256
        else -> null
    }

    fun structureCellInflation(path: String) = if (path == "air" || path == "cave_air" || path == "void_air") 0.05f else 0.0f

    fun structureCellIndex(x: Int, y: Int, z: Int, sizeX: Int, sizeY: Int) = z * sizeX * sizeY + y * sizeX + x

    /** The box gate: a spectator, or a player with creative instant build and game master permission (level 2). */
    fun structureBoxVisible(spectator: Boolean, instantBuild: Boolean, permissionLevel: Int) = spectator || instantBuild && permissionLevel >= 2

    // pistons

    fun pistonProgress(previous: Float, progress: Float, partial: Float) = previous + (progress - previous) * minOf(partial, 1.0f)

    fun pistonOffset(facing: Directions, progress: Float, extending: Boolean): Vec3f {
        val q = if (extending) progress - 1.0f else 1.0f - progress
        return Vec3f(facing.vector.x * q, facing.vector.y * q, facing.vector.z * q)
    }

    /** What a moving piston draws: the moved state (with [short] set when it is a head), or a head and the base. */
    data class PistonPlan(val head: Boolean, val short: Boolean?, val base: Boolean)

    fun pistonPlan(progress: Float, movedHead: Boolean, source: Boolean, extending: Boolean): PistonPlan = when {
        movedHead && progress <= 4.0f -> PistonPlan(false, progress <= 0.5f, false)
        source && !extending -> PistonPlan(true, progress >= 0.5f, true)
        else -> PistonPlan(false, null, false)
    }

    /** The light of a drawn moving state at and around its [lookup] position (rendering/block-entity-models 91): the brightest of the cell and its six neighbours. */
    fun pistonLight(lookup: BlockPosition, light: (BlockPosition) -> LightLevel): LightLevel {
        var result = light(lookup)
        for (direction in Directions.VALUES) result = result.max(light(lookup + direction))
        return result
    }

    /** The moving block pipeline of a drawn state (rendering/shaders-core 26): translucent blending for translucent models, else none; both cull and write depth. */
    fun pistonSettings(model: BlockRender?) = if (model?.translucent == true) DefaultSettings.TRANSLUCENT else DefaultSettings.OPAQUE

    /** The alpha below which the moving block pipeline of a drawn state discards: 0.1 when translucent, 0.5 when cutout, none when solid. */
    fun pistonCutout(model: BlockRender?) = when {
        model?.translucent == true -> 0.1f
        model?.cutout == true -> 0.5f
        else -> 0.0f
    }

    // copper golem statues

    fun golemAngle(facing: Directions) = Math.toRadians(-chestFacingY(facing.inverted).toDouble()).toFloat()

    fun golemTexture(oxidation: String) = when (oxidation) {
        "exposed" -> "entity/copper_golem/copper_golem_exposed"
        "weathered" -> "entity/copper_golem/copper_golem_weathered"
        "oxidized" -> "entity/copper_golem/copper_golem_oxidized"
        else -> "entity/copper_golem/copper_golem"
    }

    // item forms

    fun chestItemSprite(texture: String) = prefixed(texture, "entity/chest/", "")

    fun shulkerItemSprite(texture: String) = prefixed(texture, "entity/shulker/", "")

    fun headItemTexture(texture: String) = prefixed(texture, "textures/entity/", ".png")

    private fun prefixed(texture: String, prefix: String, suffix: String): String {
        val namespace = if (':' in texture) texture.substringBefore(':') else "minecraft"
        return "$namespace:$prefix${texture.substringAfter(':')}$suffix"
    }

    fun endGlintU(t: Long, u: Float, v: Float): Float {
        val angle = PI.toFloat() / 18
        val scaledU = u * 0.5f
        val scaledV = v * 0.5f
        return scaledU * cos(angle) - scaledV * sin(angle) - (t % 110000L) / 110000.0f
    }

    fun endGlintV(t: Long, u: Float, v: Float): Float {
        val angle = PI.toFloat() / 18
        val scaledU = u * 0.5f
        val scaledV = v * 0.5f
        return scaledU * sin(angle) + scaledV * cos(angle) + (t % 30000L) / 30000.0f
    }

    fun absOrZero(value: Float) = abs(value)
}
