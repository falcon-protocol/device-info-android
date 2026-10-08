import java.util.zip.ZipFile
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    kotlin("jvm")
    id("ru.vyarus.animalsniffer")
    `maven-publish`
}

group = "com.falconlabs"
version = "1.0.0"
description = "Kotlin Android device info: cached static values, live dynamic values."

dependencies {
    // Compile-time Android API only: never bundle this in an Android app.
    // Maven Central artifact avoids a machine-specific SDK path.
    compileOnly("org.robolectric:android-all:15-robolectric-12650502")
    // Android Lint does not run on a JVM module; this fails the build on any API above 24
    // that is not behind a version check (code that is must be marked @IgnoreJRERequirement).
    signature("net.sf.androidscents.signature:android-api-level-24:7.0_r2@signature")
    compileOnly("org.codehaus.mojo:animal-sniffer-annotations:1.24")
    testImplementation("org.robolectric:android-all:15-robolectric-12650502")

    testImplementation("org.junit.jupiter:junit-jupiter:5.10.3")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    // Provider tests run real framework code in Robolectric (JUnit 4, through the Vintage engine).
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("junit:junit:4.13.2")
    testRuntimeOnly("org.junit.vintage:junit-vintage-engine:5.10.3")
}

// Robolectric depends on androidx.test AARs; this JVM module can only use their classes.jar.
abstract class AarClassesJar : TransformAction<TransformParameters.None> {
    @get:InputArtifact
    abstract val aar: Provider<FileSystemLocation>

    override fun transform(outputs: TransformOutputs) {
        val input = aar.get().asFile
        val jar = outputs.file(input.nameWithoutExtension + ".jar")
        ZipFile(input).use { zip ->
            zip.getInputStream(zip.getEntry("classes.jar")).use { from ->
                jar.outputStream().use { from.copyTo(it) }
            }
        }
    }
}

val artifactType = Attribute.of("artifactType", String::class.java)

dependencies {
    registerTransform(AarClassesJar::class) {
        from.attribute(artifactType, "aar")
        to.attribute(artifactType, "jar")
    }
}

configurations.testRuntimeClasspath {
    attributes.attribute(artifactType, "jar")
}

animalsniffer {
    sourceSets = listOf(project.sourceSets["main"])
    // android-all is Android 15; it must not make its APIs count as present on Android 7.
    excludeJars = listOf("android-all-*")
}

base {
    archivesName.set("device-info-android")
}

java {
    sourceCompatibility = JavaVersion.VERSION_1_8
    targetCompatibility = JavaVersion.VERSION_1_8
    withSourcesJar()
}

tasks.withType<KotlinCompile>().configureEach {
    compilerOptions.jvmTarget.set(JvmTarget.JVM_1_8)
}

// The MIT notice for code adapted from react-native-device-info must ship with every copy.
tasks.withType<Jar>().configureEach {
    from(rootProject.files("LICENSE", "NOTICE")) { into("META-INF") }
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.SHORT
    }
}

publishing {
    publications {
        create<MavenPublication>("maven") {
            artifactId = "device-info-android"
            from(components["java"])
            pom {
                name.set("Android Device Info")
                description.set(project.description)
                licenses {
                    license {
                        name.set("Apache License, Version 2.0")
                        url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                    }
                }
            }
        }
    }
}
