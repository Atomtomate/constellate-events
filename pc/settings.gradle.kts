// The events program for the PC: a build of its own, beside the service.
rootProject.name = "constellate-events-pc"

pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        // Compose builds on androidx libraries, which are published only here.
        google()
    }
}

// The tests start the real service, so that a change of its contract fails here.
includeBuild("../service") {
    dependencySubstitution {
        substitute(module("constellate:events-service")).using(project(":"))
    }
}
