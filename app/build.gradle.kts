import java.util.Properties

val versionProperties = Properties().apply {
    val file = rootProject.file("gradle/version.properties")
    require(file.isFile) { "Missing version properties file: ${file.path}" }
    file.inputStream().use(::load)
}

val baseVersion = versionProperties.getProperty("baseVersion")
    ?: error("Missing baseVersion in gradle/version.properties")
require(Regex("\\d+\\.\\d+\\.\\d+").matches(baseVersion)) {
    "Invalid baseVersion '$baseVersion': expected exactly MAJOR.MINOR.PATCH with numeric components"
}
val releaseVersion = versionProperties.getProperty("releaseVersion")
    ?: error("Missing releaseVersion in gradle/version.properties")
require(Regex("\\d+\\.\\d+\\.\\d+").matches(releaseVersion)) {
    "Invalid releaseVersion '$releaseVersion': expected exactly MAJOR.MINOR.PATCH with numeric components"
}
fun parseVersionComponents(versionName: String, propertyName: String) =
    versionName.split('.').map { component ->
        component.toLongOrNull()
            ?: error("Invalid $propertyName '$versionName': components must fit in a 64-bit integer")
}
val baseVersionComponents = parseVersionComponents(baseVersion, "baseVersion")
val releaseVersionComponents = parseVersionComponents(releaseVersion, "releaseVersion")

fun readVersionCount(propertyName: String, range: IntRange): Int {
    val rawValue = versionProperties.getProperty(propertyName)
        ?: error("Missing $propertyName in gradle/version.properties")
    val value = rawValue.toIntOrNull()
        ?: error("Invalid $propertyName '$rawValue': expected an integer from ${range.first} to ${range.last}")
    require(value in range) {
        "Invalid $propertyName '$rawValue': expected an integer from ${range.first} to ${range.last}"
    }
    return value
}

val featureCount = readVersionCount("featureCount", 0..9)
val bugCount = readVersionCount("bugCount", 0..99)
val gitBranchProcess = ProcessBuilder("git", "rev-parse", "--abbrev-ref", "HEAD")
    .directory(rootProject.projectDir)
    .redirectErrorStream(true)
    .start()
val gitBranchOutput = gitBranchProcess.inputStream.bufferedReader().use { it.readText() }.trim()
check(gitBranchProcess.waitFor() == 0 && gitBranchOutput.isNotEmpty()) {
    "Unable to detect the current Git branch with git rev-parse --abbrev-ref HEAD: $gitBranchOutput"
}
val isMainBranch = gitBranchOutput == "main"
val devCode = if (isMainBranch) 0 else featureCount * 100 + bugCount
val selectedVersion = if (isMainBranch) releaseVersion else baseVersion
val selectedVersionComponents = if (isMainBranch) releaseVersionComponents else baseVersionComponents
val computedVersionName = if (isMainBranch) {
    releaseVersion
} else {
    "$baseVersion+dev+${devCode.toString().padStart(3, '0')}"
}
val computedVersionCodeLong = try {
    Math.addExact(
        Math.addExact(
            Math.multiplyExact(selectedVersionComponents[0], 1_000_000L),
            Math.multiplyExact(selectedVersionComponents[1], 10_000L)
        ),
        Math.addExact(Math.multiplyExact(selectedVersionComponents[2], 100L), devCode.toLong())
    )
} catch (_: ArithmeticException) {
    error("Version '$selectedVersion' produces a versionCode outside the supported integer range")
}
require(computedVersionCodeLong in 1..Int.MAX_VALUE.toLong()) {
    "Computed versionCode $computedVersionCodeLong is outside Android's supported positive integer range"
}
val computedVersionCode = computedVersionCodeLong.toInt()

tasks.register("printVersion") {
    group = "help"
    description = "Prints the calculated Android version name and code."
    doLast {
        println("versionName=$computedVersionName")
        println("versionCode=$computedVersionCode")
    }
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.serialization)
}

val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) {
        file.inputStream().use(::load)
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

android {
    namespace = "de.todonc"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "de.todonc"
        minSdk = 26
        targetSdk = 36
        versionCode = computedVersionCode
        versionName = computedVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    signingConfigs {
        if (keystoreProperties.getProperty("storeFile") != null) {
            create("release") {
                storeFile = file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.ical4j)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.conscrypt.android)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.reorderable)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)
    implementation(libs.slf4j.nop)
    ksp(libs.androidx.room.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockwebserver)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

// Conscrypt ships Android native libraries only. Robolectric/JVM unit tests cannot load
// conscrypt_jni, so exclude it from the unit-test runtime; the app catches the unavailable
// provider and falls back to the platform TLS stack there.
configurations.configureEach {
    if (name == "debugUnitTestRuntimeClasspath" || name == "releaseUnitTestRuntimeClasspath") {
        exclude(group = "org.conscrypt", module = "conscrypt-android")
    }
}
