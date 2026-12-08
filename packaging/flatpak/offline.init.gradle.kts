// flatpak-builder has no network: resolve everything from the repository filled by sources/*.json
val offline = File(System.getenv("FLATPAK_BUILDER_BUILDDIR"), "offline-repository").toURI()

beforeSettings { pluginManagement.repositories { maven(offline) } }
allprojects {
    buildscript.repositories { maven(offline) }
    repositories { maven(offline) }
}
