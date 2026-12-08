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
        exclusiveContent {
            forRepository { maven("https://api.xposed.info/") }
            filter { includeModule("de.robv.android.xposed", "api") }
        }
    }
}

rootProject.name = "Jelly"
include(":app")
