plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
 }
android {
    namespace = "ir.mindmetr.neuro.core.common"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
}
kotlin { jvmToolchain(17) }
dependencies {
    implementation(libs.coroutines)
}
