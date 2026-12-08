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

package org.libreblock.gui.eros.main.mods

import de.bixilon.kutil.collections.CollectionUtil.toNull
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.TranslatableComponents
import org.libreblock.gui.eros.controller.EmbeddedJavaFXController
import org.libreblock.gui.eros.main.InfoPane
import org.libreblock.modding.loader.ModLoader
import org.libreblock.modding.loader.mod.LibreBlockMod
import javafx.fxml.FXML
import javafx.scene.control.ListView
import javafx.scene.layout.Pane

class ModsController : EmbeddedJavaFXController<Pane>() {
    @FXML private lateinit var modsListViewFX: ListView<LibreBlockMod>
    @FXML private lateinit var modInfoFX: InfoPane<LibreBlockMod>


    override fun init() {
        modsListViewFX.setCellFactory { ModCardController.build() }

        modsListViewFX.items += ModLoader.mods
        modsListViewFX.selectionModel.selectedItemProperty().addListener { _, _, new ->
            setModInfo(new)
        }
    }

    private fun setModInfo(mod: LibreBlockMod? = null) {
        if (mod == null) {
            modInfoFX.reset()
            return
        }
        modInfoFX.update(mod, MOD_INFO_PROPERTIES, arrayOf())
    }


    companion object {
        val LAYOUT = libreblock("eros/main/mods/mods.fxml")

        private val MOD_INFO_PROPERTIES: List<Pair<ResourceLocation, (LibreBlockMod) -> Any?>> = listOf(
            libreblock("mod.name") to { it.manifest?.name },
            libreblock("mod.description") to { it.manifest?.description },
            libreblock("mod.authors") to { it.manifest?.authors },
            libreblock("mod.website") to { it.manifest?.website },
            libreblock("mod.version") to { it.manifest?.version },

            TranslatableComponents.GENERAL_EMPTY to { " " },

            libreblock("mod.source") to { it.source },
            libreblock("mod.phase") to { it.phase },

            TranslatableComponents.GENERAL_EMPTY to { " " },

            libreblock("mod.load.phases") to { it.manifest?.load?.phases },

            TranslatableComponents.GENERAL_EMPTY to { " " },

            libreblock("mod.load.depends") to { it.manifest?.packages?.depends?.toNull() },
            libreblock("mod.load.provides") to { it.manifest?.packages?.provides?.toNull() },
        )
    }
}
