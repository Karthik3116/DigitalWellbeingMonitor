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
        // This is needed for the chart library
        maven { url = uri("https://jitpack.io") }
    }
}
rootProject.name = "DigitalWellbeingMonitor"
include(":app")