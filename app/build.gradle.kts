import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// A chave do Cittamobi não fica no repositório: vem do local.properties (fora do git).
// Quem clona precisa extrair a sua do APK oficial e colocar em `cittamobi.username`.
val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
val cittamobiUsername: String = localProps.getProperty("cittamobi.username").orEmpty()

// versionCode determinístico: minutos desde uma época fixa (2023-11-14T22:13:20Z).
// Calculado UMA vez no build para não variar entre tasks. ~1.3M hoje; o limite do
// Android (2_100_000_000) só seria atingido em ~6 mil anos, então é seguro.
val buildVersionCode: Int =
    ((System.currentTimeMillis() - 1_700_000_000_000L) / 60_000L).toInt()

android {
    namespace = "dev.poabus"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.poabus"
        minSdk = 24
        targetSdk = 36
        versionCode = buildVersionCode
        versionName = "0.1.$buildVersionCode"

        buildConfigField("String", "CITTAMOBI_USERNAME", "\"$cittamobiUsername\"")

        // App pessoal, roda num Samsung arm64. Restringir ABI corta ~30 MB de .so
        // das outras arquiteturas (e é o que cabe no limite de 50 MB do envio).
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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
        resources.excludes += setOf(
            "META-INF/{AL2.0,LGPL2.1}",
            "META-INF/DEPENDENCIES",
            "META-INF/INDEX.LIST"
        )
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)

    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.maplibre)

    testImplementation("junit:junit:4.13.2")
}

// Nome do APK que sai do build: "PoaBus-0.1.1602172.apk" em vez de "app-debug.apk".
androidComponents {
    onVariants { variant ->
        variant.outputs.forEach { output ->
            (output as? com.android.build.api.variant.impl.VariantOutputImpl)
                ?.outputFileName
                ?.set("PoaBus-0.1.$buildVersionCode.apk")
        }
    }
}
