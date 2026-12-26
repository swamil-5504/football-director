plugins { id("org.springframework.boot") }
dependencies {
    val bom = platform(org.springframework.boot.gradle.plugin.SpringBootPlugin.BOM_COORDINATES)
    implementation(bom)
    implementation(project(":world-engine"))
    implementation(project(":analytics-engine"))
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.flywaydb:flyway-database-postgresql")
    runtimeOnly("org.postgresql:postgresql")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
}
// The committed open data travels inside the application.
tasks.processResources {
    from("../../data/imports") { into("data/imports") }
    from("../../data/corrections") { into("data/corrections") }
}
// Each test class uses its own database, so they can run side by side.
tasks.test { maxParallelForks = 2 }
