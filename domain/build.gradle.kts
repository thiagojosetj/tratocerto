plugins {
    id("info.solidsoft.pitest")
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:5.12.2"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

val mainDisallowedClasspaths = files(
    configurations.compileClasspath,
    configurations.runtimeClasspath,
    configurations.annotationProcessor,
    configurations.testAnnotationProcessor,
)
val testAllowedClasspaths = files(
    configurations.testCompileClasspath,
    configurations.testRuntimeClasspath,
)
val allowedTestJarPattern = Regex("^(junit-|opentest4j-|apiguardian-api-).*\\.jar$")

val checkDomainPurity = tasks.register("checkDomainPurity") {
    group = "verification"
    description = "Verifies that the domain module has zero external framework dependencies or annotation processors."
    inputs.files(mainDisallowedClasspaths)
    inputs.files(testAllowedClasspaths)
    doLast {
        val mainViolations = mainDisallowedClasspaths.files
        if (mainViolations.isNotEmpty()) {
            throw GradleException(
                "Domain module must stay pure Java without external dependencies or annotation processors. "
                    + "Found: $mainViolations"
            )
        }
        val testViolations = testAllowedClasspaths.files.filter { file ->
            !allowedTestJarPattern.matches(file.name)
        }
        if (testViolations.isNotEmpty()) {
            throw GradleException(
                "Domain test classpath may only contain JUnit 5 artifacts. "
                    + "Unexpected artifacts: $testViolations"
            )
        }
    }
}

tasks.named("check") {
    dependsOn(checkDomainPurity)
}

pitest {
    junit5PluginVersion.set("1.2.3")
    targetClasses.set(setOf("com.tratocerto.domain.*"))
    targetTests.set(setOf("com.tratocerto.domain.*Test"))
    mutators.set(setOf("STRONGER"))
    outputFormats.set(setOf("XML", "HTML"))
    timestampedReports.set(false)
    failWhenNoMutations.set(true)
    mutationThreshold.set(95)
}
