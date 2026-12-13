pluginManagement {
    repositories { gradlePluginPortal(); mavenCentral(); google() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        mavenCentral()
        google()
    }
}
rootProject.name = "DeepFantasy"
include(":contracts", ":domain", ":host", ":client", ":desktopApp")
if (providers.gradleProperty("android").orNull == "true") include(":androidApp")
