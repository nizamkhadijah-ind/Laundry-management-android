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
        // Use Google's official Maven Central GCS mirror strictly for Robolectric's
        // large pre-instrumented SDK jars, which are rate-limited with HTTP 429 on
        // repo1.maven.org / repo.maven.apache.org from shared CI runner IPs.
        // Artifact integrity is verified by SHA-512 in :app:generateRobolectricDepsProperties.
        maven {
            url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
            content {
                includeModule("org.robolectric", "android-all-instrumented")
            }
        }
        mavenCentral()
    }
}

rootProject.name = "Laundry Management"
include(":app")
