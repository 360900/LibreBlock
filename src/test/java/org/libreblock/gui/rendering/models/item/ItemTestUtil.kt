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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.json.JsonObject
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import org.libreblock.gui.rendering.models.raw.display.ModelDisplay
import org.libreblock.gui.rendering.models.raw.light.GUILights
import org.libreblock.gui.rendering.models.util.CuboidUtil
import java.util.Random

object ItemTestUtil {
    val CUBE = Directions.VALUES.map { ItemQuad(CuboidUtil.positions(it, Vec3f.EMPTY, Vec3f.ONE), FloatArray(8), it) }

    fun item(path: String) = object : Item(minecraft(path)) {}

    fun stack(path: String, count: Int = 1, components: Map<ResourceLocation, Any?> = emptyMap(), removed: Set<ResourceLocation> = emptySet()) = ItemStack(item(path), count, components = ItemComponents(components, removed))

    fun json(text: String): JsonObject = text.byteInputStream().readJsonObject()

    fun model(id: ResourceLocation?, quads: List<ItemQuad> = CUBE, display: Map<DisplayPositions, ModelDisplay>? = null, light: GUILights = GUILights.SIDE) = BakedItemModel(quads, display, light, null, id = id)

    fun display(json: String) = ModelDisplay.deserialize(json(json))
}

class TestEnvironment : ItemModelEnvironment {
    override var registries: Registries? = null
    val definitions = HashMap<ResourceLocation, ItemDefinition>()
    override val missing = ItemTestUtil.model(ItemModelResolver.MISSING)
    var shift = false
    var camera = false
    var local = false
    val keys = HashSet<String>()
    override val shiftDown get() = shift
    override val cameraPresent get() = camera
    override val localPlayerPresent get() = local

    override fun definition(id: ResourceLocation) = definitions[id]
    override fun keyDown(name: String) = name in keys

    fun define(path: String, json: String, bake: (ResourceLocation) -> BakedItemModel? = { ItemTestUtil.model(it) }): ItemDefinition {
        val definition = ItemDefinition.parse(ItemTestUtil.json(json))
        definition.bake(bake)
        definitions[minecraft(path)] = definition
        return definition
    }

    fun define(path: String, definition: ItemDefinition): ItemDefinition {
        definition.bake { ItemTestUtil.model(it) }
        definitions[minecraft(path)] = definition
        return definition
    }

    fun resolve(stack: ItemStack?, context: DisplayContext = DisplayContext.GUI, owner: TestOwner? = TestOwner(), level: ItemLevelView? = TestLevel(), seed: Int = 0) = ItemModelResolver.resolve(stack, context, level, owner, seed, this)
}

class TestLevel(
    override var dimension: ResourceLocation? = minecraft("overworld"),
    override var gameTime: Long = 100,
    override var runsNormally: Boolean = true,
    override var spawnPosition: BlockPosition? = null,
    var moon: Int = 0,
    var sun: Float = 0.0f,
) : ItemLevelView {
    override fun moonPhase(position: Vec3d) = moon
    override fun sunAngle(position: Vec3d) = sun
}

class TestOwner(
    override var living: Boolean = true,
    override var player: Boolean = true,
    override var localPlayer: Boolean = true,
    override var camera: Boolean = true,
    override var position: Vec3d = Vec3d.EMPTY,
    override var visualYaw: Float = 0.0f,
    override var mainArm: Arms? = Arms.RIGHT,
    override var useStack: ItemStack? = null,
    override var useDuration: Int = 72000,
    override var remainingUseTicks: Int = 72000,
    override var fishing: Boolean = false,
    override var mainHand: ItemStack? = null,
    override var offHand: ItemStack? = null,
    override var selected: ItemStack? = null,
    override var carried: ItemStack? = null,
    override var teamColor: Int? = null,
    var cooldown: Float = 0.0f,
) : ItemOwnerView {
    private val random = Random(0)
    override val livingRandom get() = random.takeIf { living }
    override fun cooldown(stack: ItemStack, partialTick: Float) = cooldown
}
