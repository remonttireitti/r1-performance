plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.serialization")
}

/**
 * R1 Mittari -legacy-versio vanhoille Android-laitteille.
 *
 * Galaxy Tab 3 (Android 4.4, API 19) ei pysty ajamaan Compose-sovellusta,
 * joten tämä moduuli käyttää tavallisia Android-näkymiä. Mittauslogiikka
 * (COP-laskenta, Testo-jäsentäjä, Supabase-asiakas) jaetaan suoraan
 * `app`-moduulista, jotta molemmat versiot laskevat täsmälleen samat luvut.
 */
android {
    namespace = "fi.remonttireitti.r1.legacy"
    compileSdk = 35

    defaultConfig {
        applicationId = "fi.remonttireitti.r1.legacy"
        minSdk = 19
        targetSdk = 28
        versionCode = 28
        versionName = "1.0.28"

        buildConfigField("String", "SUPABASE_URL", "\"${project.findProperty("SUPABASE_URL") ?: "https://qvqmemeexberatbqxivw.supabase.co"}\"")
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"${project.findProperty("SUPABASE_ANON_KEY") ?: "sb_publishable_Ljypp6-QPEgUWYpgeTEt_g_VeMh_HlD"}\"")
    }

    signingConfigs {
        create("release") {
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
            // Ei R8:ää - pieni APK ja vähemmän yllätysvikaa vanhalla laitteella.
            isMinifyEnabled = false
            // Sama allekirjoitusavain kuin moderni versio.
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }

    kotlinOptions {
        jvmTarget = "1.8"
    }

    buildFeatures {
        buildConfig = true
    }

    lint {
        // Legacyversio ei mene Play Storeen, joten vanha targetSdk on sallittu.
        disable += "ExpiredTargetSdkVersion"
        abortOnError = false
    }

    sourceSets {
        getByName("main") {
            // Jaetaan mittauslogiikka app-moduulista: sama COP-laskenta,
            // sama Testo-jäsentäjä, sama pilvisynkki.
            java.srcDirs(
                "../app/src/main/java/fi/remonttireitti/r1/cop",
                "../app/src/main/java/fi/remonttireitti/r1/compressor",
                "../app/src/main/java/fi/remonttireitti/r1/measurement",
                "../app/src/main/java/fi/remonttireitti/r1/schematic",
                "../app/src/main/java/fi/remonttireitti/r1/device",
                "../app/src/main/java/fi/remonttireitti/r1/power",
                "../app/src/main/java/fi/remonttireitti/r1/testo",
                "../app/src/main/java/fi/remonttireitti/r1/data",
                "../app/src/main/java/fi/remonttireitti/r1/report",
            )
            // Kylmäaineen taulukot jaetaan suoraan app-moduulista.
            assets.srcDirs("../app/src/main/assets")
        }
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    // HUOM: ei AndroidX-riippuvuuksia - ne vaativat vähintään API 21.
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.6.4")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    testImplementation("junit:junit:4.13.2")
}
