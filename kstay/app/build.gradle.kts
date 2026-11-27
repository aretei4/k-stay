plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.kapt")
    id("com.google.dagger.hilt.android")
}

android {
    namespace = "com.khaga.mobile.kstay"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.khaga.mobile.kstay"
        minSdk = 29
        targetSdk = 36
        versionCode = 3
        versionName = "1.3"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // The licence endpoint (NFR-10). Blank means no check at all: the app stays
        // ACTIVE and never calls out, which is how it has shipped so far. Override
        // it per build type when a server exists, e.g.
        //   release { buildConfigField("String", "LICENSE_URL", "\"https://…/api/v1/license\"") }
        buildConfigField("String", "LICENSE_URL", "\"\"")
    }

    buildTypes {
        debug {
            isMinifyEnabled = false

            // Point a debug build at a licence server without editing this file:
            //   gradle :app:assembleDebug -Pkstay.licenseUrl=http://10.0.2.2:8080/api/v1/license
            // 10.0.2.2 is how an emulator reaches the host. Unset, debug builds
            // behave exactly like release and never call out.
            buildConfigField(
                "String",
                "LICENSE_URL",
                "\"" + (project.findProperty("kstay.licenseUrl") ?: "") + "\"",
            )
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true

            // The deployed licence endpoint.
            //
            // https, deliberately. Plain http answers 301 to https, and OkHttp
            // turns a redirected POST into a GET, so a backup upload would be
            // silently dropped rather than failing loudly. Android blocks
            // cleartext in a release build anyway: no network security config
            // ships, so http would not leave the phone at all.
            //
            // Override for another deployment:
            //   -Pkstay.licenseUrl=https://example.com/api/v1/license
            buildConfigField(
                "String",
                "LICENSE_URL",
                "\"" + (project.findProperty("kstay.licenseUrl")
                    ?: "https://direco.co.in/api/v1/license") + "\"",
            )
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    packaging {
        resources.excludes += setOf("META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*")
    }
}

dependencies {
    val roomVersion = "2.6.1"
    val navVersion = "2.7.7"
    val lifecycleVersion = "2.8.4"

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    implementation("androidx.activity:activity-ktx:1.9.1")
    implementation("androidx.fragment:fragment-ktx:1.8.2")

    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:$lifecycleVersion")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:$lifecycleVersion")
    implementation("androidx.lifecycle:lifecycle-livedata-ktx:$lifecycleVersion")

    implementation("androidx.navigation:navigation-fragment-ktx:$navVersion")
    implementation("androidx.navigation:navigation-ui-ktx:$navVersion")

    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    kapt("androidx.room:room-compiler:$roomVersion")

    implementation("com.google.dagger:hilt-android:2.51.1")
    kapt("com.google.dagger:hilt-android-compiler:2.51.1")
    implementation("androidx.hilt:hilt-work:1.2.0")
    kapt("androidx.hilt:hilt-compiler:1.2.0")

    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    // Google sign-in / authorization for the Drive appDataFolder scope.
    implementation("com.google.android.gms:play-services-auth:21.2.0")
    // Drive REST v3 is called directly over OkHttp (multipart upload), which keeps
    // the dependency tree small compared with google-api-client-android.
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // ML Kit document scanner for ID proofs: edge detection, auto-capture and
    // crop, with its own camera UI — so the app still asks for no CAMERA
    // permission. Play services downloads the module on first use, and check-in
    // falls back to the plain camera when it is not there (NFR-1).
    implementation("com.google.android.gms:play-services-mlkit-document-scanner:16.0.0")
    implementation("org.json:json:20240303")

    testImplementation("junit:junit:4.13.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    testImplementation("com.google.truth:truth:1.4.4")
    testImplementation("org.robolectric:robolectric:4.12.2")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("androidx.room:room-testing:$roomVersion")
    testImplementation("androidx.test.ext:junit:1.2.1")

    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.room:room-testing:$roomVersion")
}

kapt {
    correctErrorTypes = true
    // Exported schemas are checked in so migrations can be tested (NFR-5).
    arguments {
        arg("room.schemaLocation", layout.projectDirectory.dir("schemas").asFile.path)
        arg("room.incremental", "true")
    }
}

// Unit tests run against the Android resources through Robolectric.
tasks.withType<Test>().configureEach {
    systemProperty("robolectric.logging", "stdout")
}
