import java.util.Properties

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
        // 本地自包含仓库：EGUI 0.25.1（含上游 Miuix 0.9.5）与 EGM 0.12.0
        maven { url = uri(rootDir.resolve("libs/EGUI-0.25.1-maven")) }
        maven { url = uri(rootDir.resolve("libs/EGM-0.12.0-maven")) }
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
    }
}

rootProject.name = "EGMail"
include(":app")
