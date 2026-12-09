pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "KURO-Lite"
include(
    ":app",
    ":core:domain",
    ":core:designsystem",
    ":core:telemetry",
    ":feature:guard:domain",
    ":feature:guard:data",
    ":feature:guard:ui",
    ":feature:browser:domain",
    ":feature:browser:data",
    ":feature:browser:ui",
    ":feature:ritual:domain",
    ":feature:ritual:data",
    ":feature:ritual:ui",
    ":feature:night:domain",
    ":feature:night:data",
    ":feature:network:domain",
    ":feature:network:data"
)
