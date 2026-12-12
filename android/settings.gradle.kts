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

@Suppress("UnstableApiUsage")
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // CI publishes the media3 FFmpeg decoder extension here (built from
        // androidx/media source, see .github/actions/build-ffmpeg-decoder).
        mavenLocal {
            content { includeModule("androidx.media3", "media3-decoder-ffmpeg") }
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "TeldriveNative"
include(":app")
