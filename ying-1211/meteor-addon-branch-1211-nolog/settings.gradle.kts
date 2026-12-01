pluginManagement {
    plugins {
        id("fabric-loom") version "1.10.4"
    }
    repositories {
        maven("https://maven.fabricmc.net/") {
            name = "Fabric Maven"
        }
        maven("https://maven.meteordev.org/snapshots") {
            name = "Meteor Snapshots"
        }
        maven("https://maven.meteordev.org/releases") {
            name = "Meteor Releases"
        }
        gradlePluginPortal()
        mavenCentral()
    }
}

rootProject.name = "ying"
