import org.gradle.api.GradleException
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.api.tasks.bundling.Jar
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import java.time.Duration

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.dokka)
    alias(libs.plugins.binary.compatibility)
    alias(libs.plugins.nexus.publish)
    `java-library`
    `maven-publish`
    signing
}

group = providers.gradleProperty("GROUP").get()
version = providers.gradleProperty("releaseVersion")
    .orElse(providers.gradleProperty("VERSION_NAME"))
    .get()

val releaseTagPattern = Regex("""^v(\d+)\.(\d+)\.(\d+)$""")
val releaseTag = providers.gradleProperty("releaseTag")
    .orElse(providers.environmentVariable("GITHUB_REF_NAME"))
val releaseVersion = providers.gradleProperty("releaseVersion")
    .orElse(providers.gradleProperty("VERSION_NAME"))

val libraryArtifactId = providers.gradleProperty("POM_ARTIFACT_ID")
val libraryPackage = providers.gradleProperty("LIBRARY_PACKAGE")
val mavenCentralUsername = providers.gradleProperty("mavenCentralUsername")
    .orElse(providers.gradleProperty("sonatypeUsername"))
val mavenCentralPassword = providers.gradleProperty("mavenCentralPassword")
    .orElse(providers.gradleProperty("sonatypePassword"))
val mavenCentralStagingProfileId = providers.gradleProperty("mavenCentralStagingProfileId")
    .orElse(providers.gradleProperty("sonatypeStagingProfileId"))

base {
    archivesName.set(libraryArtifactId.get())
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(11))
    }

    withSourcesJar()
    withJavadocJar()
}

kotlin {
    explicitApi()
    jvmToolchain(11)
}

dependencies {
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.java)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit.jupiter)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.kotlinx.serialization.json)
}

tasks.withType<KotlinCompile>().configureEach {
    kotlinOptions {
        jvmTarget = "11"
        freeCompilerArgs = freeCompilerArgs + "-Xjsr305=strict"
    }
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}

tasks.named<Test>("test") {
    useJUnitPlatform {
        excludeTags("live-smoke")
    }
}

tasks.register<Test>("liveSmokeTest") {
    description = "Runs live non-payment smoke checks when credentials are provided."
    group = "verification"
    useJUnitPlatform {
        includeTags("live-smoke")
    }
    shouldRunAfter(tasks.named("test"))
    doFirst {
        val missingCredentials = listOf("SRT_USERNAME", "SRT_PASSWORD")
            .filter { System.getenv(it).isNullOrBlank() }
        if (missingCredentials.isNotEmpty()) {
            throw GradleException(
                "Missing required live smoke credential environment variable(s): " +
                    missingCredentials.joinToString(", ") +
                    ". Export the missing variable(s) and rerun ./gradlew liveSmokeTest.",
            )
        }
    }
}

tasks.named<Jar>("jar") {
    manifest {
        attributes["Automatic-Module-Name"] = libraryPackage.get()
    }
}

tasks.named<Jar>("javadocJar") {
    dependsOn(tasks.named("dokkaHtml"))
    from(tasks.named("dokkaHtml"))
}

publishing {
    publications {
        create<MavenPublication>("mavenJava") {
            from(components["java"])
            artifactId = libraryArtifactId.get()

            pom {
                name.set(providers.gradleProperty("POM_NAME"))
                description.set(providers.gradleProperty("POM_DESCRIPTION"))
                url.set(providers.gradleProperty("POM_URL"))

                licenses {
                    license {
                        name.set(providers.gradleProperty("POM_LICENSE_NAME"))
                        url.set(providers.gradleProperty("POM_LICENSE_URL"))
                    }
                }

                developers {
                    developer {
                        id.set(providers.gradleProperty("POM_DEVELOPER_ID"))
                        name.set(providers.gradleProperty("POM_DEVELOPER_NAME"))
                    }
                }

                scm {
                    url.set(providers.gradleProperty("POM_SCM_URL"))
                    connection.set(providers.gradleProperty("POM_SCM_CONNECTION"))
                    developerConnection.set(providers.gradleProperty("POM_SCM_DEV_CONNECTION"))
                }
            }
        }
    }
}

nexusPublishing {
    packageGroup.set(providers.gradleProperty("GROUP"))

    repositories {
        sonatype {
            // Sonatype Central's Portal exposes an OSSRH staging compatibility service,
            // which lets this existing maven-publish + nexus-publish workflow stay intact.
            nexusUrl.set(uri("https://ossrh-staging-api.central.sonatype.com/service/local/"))
            snapshotRepositoryUrl.set(uri("https://central.sonatype.com/repository/maven-snapshots/"))
            username.set(mavenCentralUsername)
            password.set(mavenCentralPassword)

            if (mavenCentralStagingProfileId.isPresent) {
                stagingProfileId.set(mavenCentralStagingProfileId)
            }
        }
    }

    transitionCheckOptions {
        maxRetries.set(120)
        delayBetween.set(Duration.ofSeconds(10))
    }
}

signing {
    val signingKey = providers.gradleProperty("signingKey")
    val signingPassword = providers.gradleProperty("signingPassword")

    if (signingKey.isPresent && signingPassword.isPresent) {
        useInMemoryPgpKeys(signingKey.get(), signingPassword.get())
        sign(publishing.publications)
    }
}

apiValidation {
    ignoredProjects += setOf("samples", "java-smoke")
}

tasks.named("check") {
    dependsOn(tasks.named("apiCheck"))
}

tasks.register("releaseToMavenCentral") {
    group = "publishing"
    description = "Publishes signed artifacts to Sonatype Central and releases the staging repository."
    dependsOn("publishToSonatype")
    dependsOn("closeAndReleaseSonatypeStagingRepository")
}

tasks.named("closeAndReleaseSonatypeStagingRepository") {
    mustRunAfter("publishToSonatype")
}

tasks.register("validateReleasePreflight") {
    group = "publishing"
    description = "Validates release tag and resolved versions before publishing."

    doLast {
        val tag = releaseTag.orNull?.trim().orEmpty()
        val match = releaseTagPattern.matchEntire(tag)
            ?: error("Release tags must match vMAJOR.MINOR.PATCH exactly; got '$tag'.")

        val normalizedVersion = match.groupValues.drop(1).joinToString(".")
        val resolvedVersion = version.toString()
        val propertyVersion = releaseVersion.orNull?.trim().orEmpty()

        check(!normalizedVersion.endsWith("-SNAPSHOT")) {
            "Release tags must not resolve to SNAPSHOT versions; got '$normalizedVersion'."
        }
        check(!resolvedVersion.endsWith("-SNAPSHOT")) {
            "Resolved Gradle version must not be SNAPSHOT for release tags; got '$resolvedVersion'."
        }
        check(resolvedVersion == normalizedVersion) {
            "Resolved Gradle version '$resolvedVersion' must match normalized tag version '$normalizedVersion'."
        }
        check(propertyVersion == normalizedVersion) {
            "releaseVersion property '$propertyVersion' must match normalized tag version '$normalizedVersion'."
        }

        val publicationVersions = publishing.publications.withType<MavenPublication>().map { it.version }.toSet()
        check(publicationVersions == setOf(normalizedVersion)) {
            "Publication versions $publicationVersions must match normalized tag version '$normalizedVersion'."
        }

        val archiveVersions = listOf(
            tasks.named<Jar>("jar").get().archiveVersion.orNull,
            tasks.named<Jar>("sourcesJar").get().archiveVersion.orNull,
            tasks.named<Jar>("javadocJar").get().archiveVersion.orNull,
        ).mapNotNull { it?.toString() }.toSet()
        check(archiveVersions == setOf(normalizedVersion)) {
            "Artifact versions $archiveVersions must match normalized tag version '$normalizedVersion'."
        }
    }
}

tasks.named("releaseToMavenCentral") {
    dependsOn("validateReleasePreflight")
}
