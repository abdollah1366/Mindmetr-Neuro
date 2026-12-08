plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
 }
android {
    namespace = "ir.mindmetr.neuro.core.testing"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    defaultConfig { minSdk = 26 }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
dependencies {
    api(libs.junit)
    api(libs.mockk)
}
