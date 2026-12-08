plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
 }
android {
    namespace = "ir.mindmetr.neuro.feature.authentication"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
    buildFeatures { compose = true }
}
kotlin { jvmToolchain(17) }
dependencies {
    api(platform(libs.compose.bom))
    api(libs.compose.material)
    api(libs.compose.ui)
    implementation(project(":core:designsystem"))
}
