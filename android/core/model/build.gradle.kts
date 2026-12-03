// Platform-free domain logic: review policy, rate schedules, distance math, and
// report exports. Mirrors AppCoreModels/AppCoreReporting in the Swift package.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
}
