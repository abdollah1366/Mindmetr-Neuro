plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.kapt)
 }
android {
    namespace = "ir.mindmetr.neuro.core.database"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
}
kotlin { jvmToolchain(17) }
dependencies {
    api(libs.room.runtime)
    implementation(libs.room.ktx)
    kapt(libs.room.compiler)
}
