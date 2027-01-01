plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
    alias(libs.plugins.baselineprofile)
    // SDK levels, skins, build types and checkSkinIsolation: see modemade-ui/build-logic.
    id("modemade.app")
}

android {
    namespace = "com.gregmking.modemade.reader"
    defaultConfig {
        applicationId = "com.gregmking.modemade.reader"
        versionName = "0.1.0"
        versionCode = 1
    }
    buildTypes { release { proguardFiles("proguard-rules.pro") } }
    // A real Android with a browser component, for what the other tests can't run.
    testOptions { managedDevices.localDevices { create("readerApi34") { device = "Pixel 6"; apiLevel = 34; systemImageSource = "aosp-atd" } } }
    // What both kinds of tests use.
    sourceSets { for (tests in listOf("test", "androidTest")) getByName(tests).kotlin.directories += "src/sharedTest/java" }
    buildFeatures { buildConfig = true } // the version, for Settings and for how the app names itself to sites
    packaging {
        // Read only by kotlin-reflect and the coroutines debug agent, neither of which the app uses.
        resources.excludes += listOf("/kotlin/**", "/DebugProbesKt.bin")
    }
}

// Each database version's schema is kept in the repo, so migrations can be checked against it.
room { schemaDirectory("$projectDir/schemas") }

// Recorded by the :baselineprofile module and committed, one per skin. Builds use the committed files.
baselineProfile {
    // Lays out the dex files so the classes startup needs load first.
    dexLayoutOptimization = true
}

// The screens the tests draw, one folder per skin.
tasks.withType<Test>().configureEach {
    val skin = android.productFlavors.first { it.name in name.lowercase() }.name
    val screens = layout.buildDirectory.dir("screens/$skin")
    outputs.dir(screens)
    systemProperty("screens", screens.get().asFile.path)
    doFirst { screens.get().asFile.deleteRecursively() }
}

dependencies {
    implementation(libs.androidx.profileinstaller)
    baselineProfile(project(":baselineprofile"))
    implementation("com.gregmking.modemade:common")
    implementation("com.gregmking.modemade:web")
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    // Hilt 2.61 bundles a Kotlin metadata reader that stops at Kotlin 2.4; this one reads 2.5.
    // Drop both lines once a Hilt release supports Kotlin 2.5.
    ksp(libs.kotlin.metadata.jvm)
    annotationProcessor(libs.kotlin.metadata.jvm)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.work.runtime)
    implementation(libs.okhttp)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.kotlinx.coroutines.guava)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.kxml2) // the XML parser Android itself has
    testImplementation(libs.robolectric)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.kotlinx.coroutines.test)
}
