pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
}

rootProject.name = "TBox"
include(":app")
include(":monitor-api")
include(":monitor-shared")
include(":monitor-can")
include(":voice")
include(":phone")
include(":mqtt")
include(":adbcore")
include(":dataresize")
include(":usbaudio")
include(":fwunlock")
include(":winpatch")
include(":hupatch")
include(":camview")
include(":camd")
include(":camda10")
include(":a10camprobe")
include(":camdbench")
include(":store")
include(":rootclient")
include(":rootsvc")
