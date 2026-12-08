pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositories { google(); mavenCentral() }
}
rootProject.name = "conquistas"
include(":app")

// O código compartilhado fica fora desta pasta, ao lado de android/, ios/ e backend/.
val sharedModules = listOf("core", "network", "feature-auth", "feature-stores", "feature-achievements", "umbrella")
sharedModules.forEach { include(":shared:$it") }
project(":shared").projectDir = file("../shared")
sharedModules.forEach { project(":shared:$it").projectDir = file("../shared/$it") }
