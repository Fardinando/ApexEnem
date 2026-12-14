import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Le local.properties (gitignored) e injeta chaves no BuildConfig.
// Se o arquivo nao existir, cai pra valores vazios e o app roda em modo "sem chaves".
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun secret(key: String, default: String = "") = (localProps[key] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: default

android {
    namespace = "com.apexenem.android"
    compileSdk = 35
    testOptions { unitTests { isIncludeAndroidResources = true; all { it.systemProperty("roborazzi.test.record", "true"); it.maxHeapSize = "2g" } } }

    defaultConfig {
        applicationId = "com.apexenem.android"
        minSdk = 24
        targetSdk = 35
        versionCode = (secret("APEX_VERSION_CODE", "4")).toInt()
        versionName = "1.0.0"

        buildConfigField("String", "SUPABASE_URL", "\"${secret("APEX_SUPABASE_URL")}\"")
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"${secret("APEX_SUPABASE_ANON_KEY")}\"")
        buildConfigField("String", "API_URL", "\"${secret("APEX_API_URL")}\"")
        buildConfigField("String", "IA_URL", "\"${secret("APEX_IA_URL")}\"")
        buildConfigField("String", "HCAPTCHA_SITE_KEY", "\"${secret("APEX_HCAPTCHA_SITE_KEY")}\"")

        // Bloco de anuncio recompensado. Sem valor no local.properties usa o ID de TESTE oficial do Google.
        buildConfigField("String", "ADMOB_REWARDED_ID", "\"${secret("ADMOB_REWARDED_ID", "ca-app-pub-3940256099942544/5224354917")}\"")

        manifestPlaceholders["admobAppId"] = secret("ADMOB_APP_ID", "ca-app-pub-0000000000000000~0000000000")
    }
    // Assinatura de release (Play Store). Keystore fica FORA do git; caminhos/senhas em local.properties.
    val releaseStore = secret("APEX_KEYSTORE_FILE")
    signingConfigs {
        if (releaseStore.isNotBlank()) {
            create("release") {
                storeFile = file(releaseStore)
                storePassword = secret("APEX_KEYSTORE_PASSWORD")
                keyAlias = secret("APEX_KEY_ALIAS")
                keyPassword = secret("APEX_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (releaseStore.isNotBlank()) signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.coil.compose)

    // Real integration
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.play.services.ads)
    implementation(libs.hcaptcha.sdk)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.ui)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play)
    implementation(libs.androidx.work)

    debugImplementation(libs.androidx.ui.tooling)

    // Screenshots das telas na JVM (comparar com o site)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.40.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.40.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
