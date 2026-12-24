import org.springframework.boot.gradle.tasks.bundling.BootJar

// profile:bian — Perfil BIAN v14 (Service Domain CurrentAccount). Modulo borrable: ver docs/profiles.md.
apply(plugin = "java-library")
apply(plugin = "org.springframework.boot")
apply(plugin = "io.spring.dependency-management")

// Módulo de librería: no produce un jar ejecutable, solo la lib para app-service.
tasks.named<BootJar>("bootJar") { enabled = false }
tasks.named<Jar>("jar") { enabled = true }

dependencies {
    implementation(project(":domain:model"))
    implementation(project(":domain:ports"))
    implementation(project(":domain:usecases"))
    implementation(libs.boot.starter.webflux)
    implementation(libs.springdoc.webflux.api)
    implementation("org.springframework.boot:spring-boot-autoconfigure")

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.boot.starter.test)
    testImplementation(libs.reactor.test)
    testImplementation(libs.snakeyaml)
    testRuntimeOnly(libs.junit.platform.launcher)
}
