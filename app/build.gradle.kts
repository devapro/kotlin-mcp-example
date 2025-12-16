plugins {
    // Apply the shared build logic from a convention plugin.
    // The shared code is located in `buildSrc/src/main/kotlin/kotlin-jvm.gradle.kts`.
    id("buildsrc.convention.kotlin-jvm")

    // Apply the Application plugin to add support for building an executable JVM application.
    application

    // Apply Kotlin serialization plugin for @Serializable classes
    alias(libs.plugins.kotlinPluginSerialization)
}

dependencies {
    // Project "app" depends on project "utils". (Project paths are separated with ":", so ":utils" refers to the top-level "utils" project.)
    implementation(project(":utils"))

    // MCP SDK
    implementation(libs.mcpKotlinSdk)

    // Ktor Server for SSE transport
    implementation(libs.bundles.ktorServer)

    // Ktor Client for MOEX API calls
    implementation(libs.bundles.ktorClient)

    // Logging
    implementation(libs.logbackClassic)
}

application {
    // Define the Fully Qualified Name for the application main class
    // (Note that Kotlin compiles `App.kt` to a class with FQN `com.example.app.AppKt`.)
    mainClass = "io.github.devapro.app.AppKt"
}
