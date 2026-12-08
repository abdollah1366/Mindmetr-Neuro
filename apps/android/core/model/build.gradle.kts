plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
 }
android {
    namespace = "ir.mindmetr.neuro.core.model"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
}
kotlin { jvmToolchain(17) }
dependencies {
    implementation(libs.serialization)
}
