plugins { id("org.springframework.boot") version "4.2.1" apply false }

// OneDrive locks files while it syncs them, which breaks builds at random. Inside OneDrive the output goes to a local folder.
val localBuild = System.getenv("LOCALAPPDATA")?.takeIf { "OneDrive" in rootDir.path }?.let { File(it, "FootballDirector/build") }

subprojects {
    if (localBuild != null) layout.buildDirectory = File(localBuild, name)
    apply(plugin = "java-library")
    group = "director"
    version = "0.1.0"
    extensions.configure<JavaPluginExtension> {
        toolchain { languageVersion = JavaLanguageVersion.of(25) }
    }
    dependencies {
        "testImplementation"(platform(org.springframework.boot.gradle.plugin.SpringBootPlugin.BOM_COORDINATES))
        "testImplementation"("org.junit.jupiter:junit-jupiter")
        "testRuntimeOnly"("org.junit.platform:junit-platform-launcher")
    }
    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.compilerArgs.add("-parameters")
    }
    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
        testLogging { events("failed"); showStandardStreams = false; exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
    }
    if (name != "app") {
        // Engines must stay free of framework, web and database code.
        val src = file("src/main/java")
        val module = name
        val pure = tasks.register("checkEnginePurity") {
            inputs.files(fileTree(src)).withPropertyName("sources")
            outputs.upToDateWhen { true }
            doLast {
                val bad = src.walkTopDown().filter { it.extension == "java" }.filter { f ->
                    f.readLines().any { it.startsWith("import org.springframework") || it.startsWith("import jakarta.") || it.startsWith("import java.sql") }
                }.toList()
                if (bad.isNotEmpty()) throw GradleException("$module must not use Spring/JPA/SQL: $bad")
            }
        }
        tasks.named("check") { dependsOn(pure) }
    }
}
