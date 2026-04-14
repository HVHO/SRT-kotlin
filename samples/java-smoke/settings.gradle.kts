import org.gradle.api.initialization.resolve.RepositoriesMode

pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)

    repositories {
        val consumerRepositoryUrl = providers.gradleProperty("consumerRepositoryUrl").orNull
        if (consumerRepositoryUrl.isNullOrBlank()) {
            mavenLocal()
        } else {
            maven(url = uri(consumerRepositoryUrl))
        }
        mavenCentral()
    }
}

rootProject.name = "java-smoke"
