plugins {
    alias(libs.plugins.android.application)
}

fun credentialLiteral(name: String): String = "\"" +
    providers.environmentVariable(name).orElse("").get()
        .replace("\\", "\\\\").replace("\"", "\\\"")
        .replace("\n", "\\n").replace("\r", "\\r") + "\""

android {
    namespace = "com.ktproto.sample"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.ktproto.sample"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 1
        versionName = "0.1"
        buildConfigField("int", "KTPROTO_API_ID", (providers.environmentVariable("KTPROTO_API_ID").orNull?.toIntOrNull() ?: 0).toString())
        buildConfigField("String", "KTPROTO_API_HASH", credentialLiteral("KTPROTO_API_HASH"))
        buildConfigField("String", "KTPROTO_BOT_TOKEN", credentialLiteral("KTPROTO_BOT_TOKEN"))
    }

    buildFeatures { buildConfig = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

    buildTypes {
        release { isMinifyEnabled = false }
    }
}

dependencies {
    implementation(project(":ktproto"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.core.ktx)
    coreLibraryDesugaring(libs.desugar.jdk.libs)
}
