plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// Release signing material comes from the environment / CI secrets, never from source control.
val signingStoreFile: String? = System.getenv("SPYSHIELD_KEYSTORE_FILE")

android {
    namespace = "io.spyshield.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.spyshield.app"
        minSdk = 29
        targetSdk = 36
        versionCode = (project.findProperty("spyshield.versionCode") as String?)?.toInt() ?: 1
        versionName = (project.findProperty("spyshield.versionName") as String?) ?: "1.0.0"
        testInstrumentationRunner = "io.spyshield.app.HiltTestRunner"
        // Subscription product IDs (not prices). Prices always come from Google Play at runtime.
        // Comma-separated SPKI sha256 pins ("sha256/...") injected per environment via -Pspyshield.tlsPins=...
        buildConfigField("String", "TLS_PINS", "\"${(project.findProperty("spyshield.tlsPins") as String?) ?: ""}\"")
        buildConfigField("String", "PREMIUM_PRODUCT_IDS", "\"spyshield_premium_monthly,spyshield_premium_yearly\"")
    }

    flavorDimensions += "env"
    productFlavors {
        create("dev") {
            dimension = "env"
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
            buildConfigField("String", "BACKEND_URL", "\"https://api.dev.spyshield.example\"")
            buildConfigField("String", "ENVIRONMENT", "\"dev\"")
        }
        create("staging") {
            dimension = "env"
            applicationIdSuffix = ".staging"
            versionNameSuffix = "-staging"
            buildConfigField("String", "BACKEND_URL", "\"https://api.staging.spyshield.example\"")
            buildConfigField("String", "ENVIRONMENT", "\"staging\"")
        }
        create("prod") {
            dimension = "env"
            buildConfigField("String", "BACKEND_URL", "\"https://api.spyshield.example\"")
            buildConfigField("String", "ENVIRONMENT", "\"prod\"")
        }
    }

    signingConfigs {
        if (signingStoreFile != null) {
            create("release") {
                storeFile = file(signingStoreFile)
                storePassword = System.getenv("SPYSHIELD_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("SPYSHIELD_KEY_ALIAS")
                keyPassword = System.getenv("SPYSHIELD_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (signingStoreFile != null) signingConfig = signingConfigs.getByName("release")
        }
        debug { applicationIdSuffix = ".debug" }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
            all { t ->
                // Optional Maven mirror for Robolectric's android-all download (restricted networks / CI caches).
                (project.findProperty("robolectric.repo") as String?)?.let { t.systemProperty("robolectric.dependency.repo.url", it) }
            }
        }
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
        checkReleaseBuilds = true
    }

    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    implementation(project(":detection-core"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.hilt.navigation.compose)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.sqlcipher)
    implementation(libs.androidx.sqlite.ktx)

    implementation(libs.androidx.datastore)
    implementation(libs.androidx.work.runtime)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.billing.ktx)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation("org.mockito:mockito-core:5.14.2")

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.hilt.testing)
    kspAndroidTest(libs.hilt.compiler)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

// Release safety: a production release must carry certificate pins. Local smoke builds can opt out explicitly.
gradle.taskGraph.whenReady {
    val buildsProdRelease = allTasks.any { it.project == project && it.name.matches(Regex("(bundle|assemble|package)ProdRelease")) }
    val pins = (project.findProperty("spyshield.tlsPins") as String?).orEmpty()
    if (buildsProdRelease && pins.isBlank() && project.findProperty("spyshield.allowNoPins") != "true") {
        throw GradleException("Refusing to build prodRelease without -Pspyshield.tlsPins=sha256/... (use -Pspyshield.allowNoPins=true for local smoke builds only).")
    }
}
