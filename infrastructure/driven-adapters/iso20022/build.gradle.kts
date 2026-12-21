import org.springframework.boot.gradle.tasks.bundling.BootJar

// profile:iso20022 — Perfil ISO 20022 (camt.053 (v13 por defecto, v08), capa anticorrupcion). Modulo borrable: ver docs/profiles.md.
apply(plugin = "java-library")
apply(plugin = "org.springframework.boot")
apply(plugin = "io.spring.dependency-management")

tasks.named<BootJar>("bootJar") { enabled = false }
tasks.named<Jar>("jar") { enabled = true }

dependencies {
    implementation(project(":domain:model"))
    implementation(project(":domain:ports"))
    implementation(platform(libs.reactor.bom))
    implementation(libs.reactor.core)
    // Modelo ISO 20022 (Prowide, Apache-2.0). El dominio NUNCA lo importa (regla ArchUnit).
    implementation(libs.prowide.iso20022)
    implementation(libs.boot.starter)
    implementation("org.springframework.boot:spring-boot-autoconfigure")

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.jqwik)
    testImplementation(libs.reactor.test)
    testImplementation(libs.blockhound)
    testRuntimeOnly(libs.junit.platform.launcher)
}

// XSD oficiales de camt.053 (v13 y v08): se copian de contracts/iso20022 (fuente unica, con sha256 en
// contracts/iso20022/SOURCE) al classpath del modulo bajo iso20022/xsd/. No se duplican en src/main/resources.
tasks.named<ProcessResources>("processResources") {
    from(rootProject.layout.projectDirectory.dir("contracts/iso20022")) {
        include("camt.053.001.*.xsd")
        into("iso20022/xsd")
    }
}
