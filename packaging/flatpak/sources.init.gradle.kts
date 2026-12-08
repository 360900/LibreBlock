// Regenerates the offline dependency lists after dependency changes, from the repository root:
// for a in x86_64:amd64 aarch64:aarch64; do ./gradlew -I packaging/flatpak/sources.init.gradle.kts -PflatpakArch=${a%:*} -Parchitecture=${a#*:} flatpakGradleGenerator :kutil:flatpakGradleGenerator --no-configuration-cache; done
import io.github.jwharm.flatpakgradlegenerator.FlatpakGradleGeneratorPlugin
import io.github.jwharm.flatpakgradlegenerator.FlatpakGradleGeneratorTask

initscript {
    repositories { gradlePluginPortal() }
    dependencies { classpath("io.github.jwharm.flatpak-gradle-generator:io.github.jwharm.flatpak-gradle-generator.gradle.plugin:1.9.0") }
}

allprojects {
    apply<FlatpakGradleGeneratorPlugin>()
    tasks.named<FlatpakGradleGeneratorTask>("flatpakGradleGenerator") {
        val arch = providers.gradleProperty("flatpakArch").get()
        outputFile.set(generateSequence(gradle) { it.parent }.last().startParameter.currentDir.resolve( // included builds too, kutil has its own classpath
            "packaging/flatpak/sources/${project.name}-$arch.json"))
        downloadDirectory.set("offline-repository")
        onlyArches.set(arch)
        excludeConfigurations.addAll("testCompileClasspath", "testRuntimeClasspath", "integrationTestCompileClasspath", "integrationTestRuntimeClasspath", "benchmarkCompileClasspath", "benchmarkRuntimeClasspath", "parityTestCompileClasspath", "parityTestRuntimeClasspath")
    }
}
