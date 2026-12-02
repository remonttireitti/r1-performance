plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "fi.remonttireitti.r1"
    compileSdk = 35

    defaultConfig {
        applicationId = "fi.remonttireitti.r1"
        minSdk = 26
        targetSdk = 35
        versionCode = 68
        versionName = "1.0.68"

        // Pilvipalvelimen (Cloudflare Worker) perustaosoite.
        // Ohitettavissa: -PAPI_BASE_URL=https://api.example.com
        buildConfigField("String", "API_BASE_URL", "\"${project.findProperty("API_BASE_URL") ?: "http://10.0.2.2:8787"}\"")

        // Supabase-projektin URL ja julkinen avain. Sama projekti kuin
        // bc-smartappin verkko-UI:ssa. Ohitettavissa:
        // -PSUPABASE_URL=... -PSUPABASE_ANON_KEY=...
        buildConfigField("String", "SUPABASE_URL", "\"${project.findProperty("SUPABASE_URL") ?: "https://qvqmemeexberatbqxivw.supabase.co"}\"")
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"${project.findProperty("SUPABASE_ANON_KEY") ?: "sb_publishable_Ljypp6-QPEgUWYpgeTEt_g_VeMh_HlD"}\"")
    }

    signingConfigs {
        create("release") {
            // Polku suhteessa projektin juuriin (android/), ei app/-kansioon.
            storeFile = rootProject.file(
                project.findProperty("RELEASE_STORE_FILE") as String? ?: "r1-release.keystore",
            )
            storePassword = project.findProperty("RELEASE_STORE_PASSWORD") as String? ?: "r1mittari2026"
            keyAlias = (project.findProperty("RELEASE_KEY_ALIAS") as String?) ?: "r1"
            keyPassword = project.findProperty("RELEASE_KEY_PASSWORD") as String? ?: "r1mittari2026"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Allekirjoitusavain, jotta release-APK voidaan asentaa
            // suoraan tabletille. Salasana ja alias ohitetaan
            // -PRELEASE_STORE_PASSWORD / -PRELEASE_KEY_PASSWORD -parametreilla.
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            applicationIdSuffix = ".debug"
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
        compose = true
        buildConfig = true
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
    testOptions {
        unitTests {
            // Robolectric tarvitsee resurssit kuvakaappaustestiä varten.
            isIncludeAndroidResources = true
            all {
                // Kuvakaappaukset kirjoitetaan vain, kun R1_SCREENSHOT_DIR on asetettu.
                it.systemProperty("r1.screenshots", System.getenv("R1_SCREENSHOT_DIR") ?: "")
                it.maxHeapSize = "2g"
                if (System.getenv("R1_SCREENSHOT_DIR") != null) {
                    it.systemProperty("roborazzi.test.record", "true")
                }
            }
        }
    }
}

dependencies {
    // Compose BOM määrää kaikkien Compose-kirjastojen versiot yhdellä paikalla.
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    // Puhelinasettelun kuvakaappaustesti (JVM, ei emulaattoria).
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.32.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.32.0")
}
