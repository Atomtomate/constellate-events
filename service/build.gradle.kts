plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    application
}

kotlin {
    jvmToolchain(21)
}

application {
    mainClass.set("constellate.events.MainKt")
}

dependencies {
    implementation(libs.ktor.server.body.limit)
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.netty)
    implementation(libs.ktor.server.content.negotiation)
    implementation(libs.ktor.server.status.pages)
    implementation(libs.ktor.server.call.id)
    implementation(libs.ktor.server.call.logging)
    implementation(libs.ktor.serialization.json)
    implementation(libs.kotlinx.datetime)
    implementation(libs.logback)
    implementation(libs.postgresql)
    // Brings Flyway itself: the tables change under real data from the second piece on.
    implementation(libs.flyway.postgresql)
    // Escaping, line folding and time formats of iCalendar.
    implementation(libs.ical4j)

    testImplementation(libs.ktor.server.test.host)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.oai.validator)
    testImplementation(libs.testcontainers.postgresql)
}

tasks.test {
    useJUnitPlatform()
    // The tests check every answer against the committed contract, so a change to it reruns them.
    inputs.file("openapi.yaml")
    systemProperty("constellate.contract", file("openapi.yaml").absolutePath)
}
