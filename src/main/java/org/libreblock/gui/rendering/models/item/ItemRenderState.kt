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

package org.libreblock.gui.rendering.models.item

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.chunk.entities.model.SpecialModel
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import org.libreblock.gui.rendering.models.raw.display.ModelDisplay
import org.libreblock.gui.rendering.models.raw.light.GUILights
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.TagManager
import java.util.Random

enum class GlintKind { NONE, STANDARD, SPECIAL }

enum class ItemLayerRenderType { CUTOUT, TRANSLUCENT }

data class ItemBounds(val minX: Float, val minY: Float, val minZ: Float, val maxX: Float, val maxY: Float, val maxZ: Float) {
    val sizeX get() = maxX - minX
    val sizeY get() = maxY - minY
    val sizeZ get() = maxZ - minZ

    companion object {
        val ZERO = ItemBounds(0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f)
    }
}

/** Four vertices in blocks (x, y, z each) with their atlas UVs (u, v each). */
class ItemQuad(
    val positions: FloatArray,
    val uv: FloatArray,
    val direction: Directions,
    val tintIndex: Int = -1,
    val lightEmission: Int = 0,
    val texture: ShaderTexture? = null,
)

/** A block model baked for items: quads, display transforms, gui light and particle sprite. */
class BakedItemModel(
    val display: Map<DisplayPositions, ModelDisplay>?,
    val guiLight: GUILights,
    val particle: ShaderTexture?,
    val id: ResourceLocation?,
    private val source: () -> Geometry,
) {
    constructor(
        quads: List<ItemQuad>,
        display: Map<DisplayPositions, ModelDisplay>?,
        guiLight: GUILights,
        particle: ShaderTexture?,
        renderType: ItemLayerRenderType = ItemLayerRenderType.CUTOUT,
        animated: Boolean = false,
        id: ResourceLocation? = null,
    ) : this(display, guiLight, particle, id, Geometry(quads, renderType, animated).let { { it } })

    val geometry get() = source()
    val quads get() = geometry.quads
    val extents get() = geometry.extents

    class Geometry(val quads: List<ItemQuad>, val renderType: ItemLayerRenderType, val animated: Boolean) {
        val extents = FloatArray(quads.size * 12).also { for ((index, quad) in quads.withIndex()) quad.positions.copyInto(it, index * 12) }
    }
}

interface ItemLevelView {
    val key: Any get() = this
    val dimension: ResourceLocation?
    val gameTime: Long
    val runsNormally: Boolean
    val spawnDimension: ResourceLocation? get() = dimension
    val spawnPosition: BlockPosition?
    fun moonPhase(position: Vec3d): Int
    fun sunAngle(position: Vec3d): Float
}

interface ItemOwnerView {
    val living: Boolean
    val livingRandom: Random? get() = null
    val player: Boolean get() = false
    val localPlayer: Boolean get() = false
    val camera: Boolean get() = false
    val position: Vec3d
    val visualYaw: Float
    val level: ItemLevelView? get() = null
    val entityType: ResourceLocation? get() = null
    val mainArm: Arms? get() = null
    val teamColor: Int? get() = null
    val lastDeathDimension: ResourceLocation? get() = null
    val lastDeathPosition: BlockPosition? get() = null
    val useStack: ItemStack? get() = null
    val useDuration: Int get() = 0
    val remainingUseTicks: Int get() = 0
    val fishing: Boolean get() = false
    val mainHand: ItemStack? get() = null
    val offHand: ItemStack? get() = null
    val selected: ItemStack? get() = null
    val carried: ItemStack? get() = null
    fun cooldown(stack: ItemStack, partialTick: Float): Float = 0.0f
}

/** What resolution needs from the client besides the stack, the owner and the level. */
interface ItemModelEnvironment {
    val registries: Registries? get() = null
    val tags: TagManager? get() = null
    val missing: BakedItemModel
    val cameraPresent: Boolean get() = false
    val localPlayerPresent: Boolean get() = false
    val shiftDown: Boolean get() = false
    fun definition(id: ResourceLocation): ItemDefinition?
    fun keyDown(name: String): Boolean = false
    fun millis(): Long = System.nanoTime() / 1_000_000L
    fun compass(stack: ItemStack): Boolean = tags?.isIn(MinecraftTagTypes.ITEM, ItemGlint.COMPASSES, stack.item) == true
    /** The grass colormap tint as opaque ARGB, or opaque magenta without a pixel. */
    fun grass(temperature: Float, downfall: Float): Int = ItemTintSource.GRASS_FALLBACK
    fun playerHeadSkin(profile: Any?): DynamicTexture? = null
    fun specialExtents(type: ResourceLocation, data: JsonObject, stack: ItemStack): FloatArray = specialExtents(type, data, stack, null)
    fun specialExtents(type: ResourceLocation, data: JsonObject, stack: ItemStack, model: SpecialModel?): FloatArray = ItemRenderState.EMPTY_FLOATS
}

class ItemResolveContext(
    val stack: ItemStack,
    val context: DisplayContext,
    val level: ItemLevelView?,
    val owner: ItemOwnerView?,
    val seed: Int,
    val environment: ItemModelEnvironment,
) {
    val livingOwner get() = owner?.takeIf { it.living }
    val registries get() = environment.registries

    fun with(stack: ItemStack) = ItemResolveContext(stack, context, level, owner, seed, environment)
}

class ItemRenderState(val context: DisplayContext) {
    val layers = ArrayList<Layer>()
    val identity = ArrayList<Any?>()
    var oversizedInGui = false
    var handAnimationOnSwap = true
    var swapAnimationScale = 1.0f
    var animated = false

    val guiLight get() = layers.firstOrNull()?.guiLight ?: GUILights.FRONT
    val empty get() = layers.isEmpty()

    class Layer(
        val quads: List<ItemQuad> = emptyList(),
        val special: ResourceLocation? = null,
        val specialData: JsonObject? = null,
        val specialModel: SpecialModel? = null,
        val tints: IntArray = EMPTY_INTS,
        val glint: GlintKind = GlintKind.NONE,
        val display: ModelDisplay? = null,
        val localTransform: Mat4f = ItemTransform.IDENTITY,
        val guiLight: GUILights = GUILights.SIDE,
        val particle: ShaderTexture? = null,
        val renderType: ItemLayerRenderType = ItemLayerRenderType.CUTOUT,
        val extents: FloatArray = EMPTY_FLOATS,
        val model: ResourceLocation? = null,
    ) {
        fun tint(index: Int) = if (index < 0 || index >= tints.size) -1 else tints[index]

        fun transform(context: DisplayContext) = ItemTransform.compose(ItemTransform.displayMatrix(display, context), localTransform)
    }

    fun add(layer: Layer, animated: Boolean = false) {
        layers += layer
        identity += layer.glint
        if (layer.glint != GlintKind.NONE || animated) this.animated = true
    }

    /** Rule 34: the union of every layer's extents through its local and display transform. */
    fun bounds(): ItemBounds {
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY
        for (layer in layers) {
            val extents = layer.extents
            if (extents.isEmpty()) continue
            val matrix = layer.transform(context)
            for (index in 0 until extents.size / 3) {
                val point = ItemTransform.transformPoint(matrix, extents[index * 3], extents[index * 3 + 1], extents[index * 3 + 2])
                minX = minOf(minX, point.x); minY = minOf(minY, point.y); minZ = minOf(minZ, point.z)
                maxX = maxOf(maxX, point.x); maxY = maxOf(maxY, point.y); maxZ = maxOf(maxZ, point.z)
            }
        }
        if (minX > maxX) return ItemBounds.ZERO
        return ItemBounds(minX, minY, minZ, maxX, maxY, maxZ)
    }

    /** Rule 6: one bounded draw over the layers; null stands for the missing sprite. */
    fun particle(random: java.util.Random): ShaderTexture? {
        if (layers.isEmpty()) return null
        return layers[random.nextInt(layers.size)].particle
    }

    companion object {
        val EMPTY_INTS = IntArray(0)
        val EMPTY_FLOATS = FloatArray(0)
    }
}
