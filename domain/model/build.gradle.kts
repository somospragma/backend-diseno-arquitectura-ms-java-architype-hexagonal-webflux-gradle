// domain/model — Java puro (sin Spring/R2DBC/Lombok). Sin dependencias de runtime.
// Solo dependencias de test: JUnit 5 y jqwik (property-based testing, FIN-O-009).
dependencies {
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.jqwik)
    testRuntimeOnly(libs.junit.platform.launcher)
}
