plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
 }
android {
    namespace = "ir.mindmetr.neuro.feature.lessons"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    defaultConfig { minSdk = 26 }
    buildFeatures { compose = true }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
dependencies {
    api(platform(libs.compose.bom))
    api(libs.compose.material)
    api(libs.compose.ui)
    implementation(project(":core:designsystem"))
}
dependencies {
    implementation(libs.coil)
    implementation(libs.coil.network)
    implementation(libs.media.player)
    implementation(libs.media.ui)
}
