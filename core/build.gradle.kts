plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    testImplementation(libs.junit)
}

tasks.test {
    testLogging {
        events("passed", "failed", "skipped")
        showStandardStreams = false
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

// Parser Lab: run all fixtures, write core/build/reports/parser/parser-lab.md, compare with the baseline.
tasks.register<JavaExec>("parserLab") {
    group = "verification"
    description = "Runs the Parser Lab over core/src/test/resources/parser-fixtures"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.moneylens.core.lab.ParserLabCli")
    workingDir = rootProject.projectDir
}
