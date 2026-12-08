/*
 * OpenBlock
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

package org.openblock.gui.eros.main.mods

import de.bixilon.kutil.collections.CollectionUtil.toNull
import org.openblock.data.registries.identified.Namespaces.openblock
import org.openblock.data.registries.identified.ResourceLocation
import org.openblock.data.text.TranslatableComponents
import org.openblock.gui.eros.controller.EmbeddedJavaFXController
import org.openblock.gui.eros.main.InfoPane
import org.openblock.modding.loader.ModLoader
import org.openblock.modding.loader.mod.OpenBlockMod
import javafx.fxml.FXML
import javafx.scene.control.ListView
import javafx.scene.layout.Pane

class ModsController : EmbeddedJavaFXController<Pane>() {
    @FXML private lateinit var modsListViewFX: ListView<OpenBlockMod>
    @FXML private lateinit var modInfoFX: InfoPane<OpenBlockMod>


    override fun init() {
        modsListViewFX.setCellFactory { ModCardController.build() }

        modsListViewFX.items += ModLoader.mods
        modsListViewFX.selectionModel.selectedItemProperty().addListener { _, _, new ->
            setModInfo(new)
        }
    }

    private fun setModInfo(mod: OpenBlockMod? = null) {
        if (mod == null) {
            modInfoFX.reset()
            return
        }
        modInfoFX.update(mod, MOD_INFO_PROPERTIES, arrayOf())
    }


    companion object {
        val LAYOUT = openblock("eros/main/mods/mods.fxml")

        private val MOD_INFO_PROPERTIES: List<Pair<ResourceLocation, (OpenBlockMod) -> Any?>> = listOf(
            openblock("mod.name") to { it.manifest?.name },
            openblock("mod.description") to { it.manifest?.description },
            openblock("mod.authors") to { it.manifest?.authors },
            openblock("mod.website") to { it.manifest?.website },
            openblock("mod.version") to { it.manifest?.version },

            TranslatableComponents.GENERAL_EMPTY to { " " },

            openblock("mod.source") to { it.source },
            openblock("mod.phase") to { it.phase },

            TranslatableComponents.GENERAL_EMPTY to { " " },

            openblock("mod.load.phases") to { it.manifest?.load?.phases },

            TranslatableComponents.GENERAL_EMPTY to { " " },

            openblock("mod.load.depends") to { it.manifest?.packages?.depends?.toNull() },
            openblock("mod.load.provides") to { it.manifest?.packages?.provides?.toNull() },
        )
    }
}
