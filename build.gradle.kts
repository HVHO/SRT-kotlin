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

val libraryArtifactId = providers.gradleProperty("POM_ARTIFACT_ID")
val libraryPackage = providers.gradleProperty("LIBRARY_PACKAGE")
val sonatypeStagingProfileId = providers.gradleProperty("sonatypeStagingProfileId")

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
            nexusUrl.set(uri("https://s01.oss.sonatype.org/service/local/"))
            snapshotRepositoryUrl.set(uri("https://s01.oss.sonatype.org/content/repositories/snapshots/"))
            username.set(providers.gradleProperty("sonatypeUsername"))
            password.set(providers.gradleProperty("sonatypePassword"))

            if (sonatypeStagingProfileId.isPresent) {
                stagingProfileId.set(sonatypeStagingProfileId)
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
    description = "Publishes signed artifacts to Sonatype and releases the staging repository."
    dependsOn("publishToSonatype")
    dependsOn("closeAndReleaseSonatypeStagingRepository")
}

tasks.named("closeAndReleaseSonatypeStagingRepository") {
    mustRunAfter("publishToSonatype")
}
