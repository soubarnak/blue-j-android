import java.net.URI
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.StandardCopyOption

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val generatedAssetsDir = layout.buildDirectory.dir("generated/assets/stdlib")

android {
    namespace = "dev.bluej.android"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.bluej.android"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    sourceSets {
        getByName("main") {
            assets.srcDir(generatedAssetsDir)
        }
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/INDEX.LIST",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE",
                "META-INF/LICENSE.txt",
                "META-INF/license.txt",
                "META-INF/NOTICE",
                "META-INF/NOTICE.txt",
                "META-INF/notice.txt",
                "META-INF/ASL2.0",
                "META-INF/*.SF",
                "META-INF/*.DSA",
                "META-INF/*.RSA",
                "META-INF/eclipse.inf",
                "about.html",
                "plugin.xml",
                "plugin.properties",
                "OSGI-INF/**"
            )
        }
    }
}

val jrtBootstrapStubsDir = layout.buildDirectory.dir("generated/jrt-bootstrap-stubs")

val extractJrtBootstrapStubs by tasks.registering {
    val outputDir = jrtBootstrapStubsDir
    val bootstrapClasses = listOf(
        "java/lang/invoke/StringConcatFactory.class",
        "java/lang/invoke/StringConcatException.class",
        "java/lang/invoke/LambdaMetafactory.class",
        "java/lang/invoke/LambdaConversionException.class",
        "java/lang/runtime/ObjectMethods.class",
        "java/lang/Record.class"
    )
    inputs.property("bootstrapClasses", bootstrapClasses)
    inputs.property("javaVersion", System.getProperty("java.version"))
    outputs.dir(outputDir)
    doLast {
        val outRoot = outputDir.get().asFile.toPath()
        val jrtFs = FileSystems.getFileSystem(URI.create("jrt:/"))
        for (relPath in bootstrapClasses) {
            val src = jrtFs.getPath("/modules/java.base", relPath)
            val dst = outRoot.resolve(relPath)
            Files.createDirectories(dst.parent)
            Files.copy(
                src,
                dst,
                StandardCopyOption.REPLACE_EXISTING
            )
        }
    }
}

val extractJavaStdlibStubs by tasks.registering(Zip::class) {
    dependsOn(extractJrtBootstrapStubs)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(provider {
        val sdkDir = android.sdkDirectory
        val androidJar = file("$sdkDir/platforms/android-${android.compileSdk}/android.jar")
        zipTree(androidJar)
    }) {
        include("java/**", "javax/**")
    }
    from(jrtBootstrapStubsDir)
    archiveFileName.set("java-stdlib-stubs.jar")
    destinationDirectory.set(generatedAssetsDir)
}

tasks.named("preBuild") {
    dependsOn(extractJavaStdlibStubs)
}

dependencies {
    implementation(project(":core-engine"))

    implementation(platform("androidx.compose:compose-bom:2025.04.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core-ktx:1.16.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation(platform("androidx.compose:compose-bom:2025.04.00"))
    testImplementation("androidx.compose.ui:ui-test-junit4")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
