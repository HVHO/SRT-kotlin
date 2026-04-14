import org.gradle.jvm.toolchain.JavaLanguageVersion
import java.util.Properties

plugins {
    `java-library`
}

val repositoryConsumerBuild = rootProject.projectDir == projectDir

val repoGradleProperties = Properties().apply {
    val repoGradlePropertiesFile = projectDir.resolve("../../gradle.properties")
    if (repoGradlePropertiesFile.isFile) {
        repoGradlePropertiesFile.inputStream().use(::load)
    }
}

val consumerDependencyGroup = providers.gradleProperty("consumerDependencyGroup").orNull
    ?: repoGradleProperties.getProperty("GROUP", "io.github.hvho1119")
val consumerDependencyArtifact = providers.gradleProperty("consumerDependencyArtifact").orNull
    ?: repoGradleProperties.getProperty("POM_ARTIFACT_ID", "srt-kotlin")
val consumerDependencyVersion = providers.gradleProperty("consumerDependencyVersion").orNull
    ?: providers.gradleProperty("releaseVersion").orNull
    ?: repoGradleProperties.getProperty("VERSION_NAME")
    ?: error("Unable to determine the published srt-kotlin version for the Java smoke consumer.")
val consumerCoordinates = "$consumerDependencyGroup:$consumerDependencyArtifact:$consumerDependencyVersion"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(11))
    }
}

dependencies {
    if (repositoryConsumerBuild) {
        testImplementation(consumerCoordinates)
    } else {
        testImplementation(project(":"))
    }
    testImplementation("org.junit.jupiter:junit-jupiter:5.10.2")
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    filter {
        isFailOnNoMatchingTests = false
    }
    doFirst {
        val dependencySource = if (repositoryConsumerBuild) {
            "repository coordinates $consumerCoordinates"
        } else {
            "workspace project(':')"
        }
        println("Java smoke dependency source: $dependencySource")
    }
}
