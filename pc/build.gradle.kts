plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose)
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.datetime)
    implementation(libs.kotlinx.serialization.json)
    // The copy is one SQLite file.
    implementation(libs.sqlite)

    testImplementation(libs.kotlin.test)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.compose.ui.test)
    testImplementation(libs.testcontainers.postgresql)
    testImplementation(libs.ktor.server.netty)
    testImplementation("constellate:events-service")
}

compose.desktop {
    application {
        mainClass = "constellate.events.pc.MainKt"
        nativeDistributions {
            packageName = "Constellate Events"
            // The packaged Java holds only what is named; `suggestRuntimeModules` finds these.
            modules("java.instrument", "java.net.http", "java.sql", "jdk.unsupported")
        }
    }
}

tasks.test {
    useJUnitPlatform()
}
