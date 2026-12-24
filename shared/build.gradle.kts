plugins {
    kotlin("multiplatform")
    kotlin("plugin.serialization")
}

kotlin {
    jvm()
    js(IR) {
        browser {
            testTask {
                useKarma {
                    useChromeHeadless()
                }
            }
        }
        binaries.executable()
    }

    // Suppress expect/actual beta warnings
    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    sourceSets {
        val commonMain by getting {
            dependencies {
                // Kotlinx
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
                implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
            }
        }

        val jvmMain by getting {
            dependencies {
                // Include the Java JAR - only available on JVM
                implementation(files("libs/StormDoku.jar"))
            }
        }

        val commonTest by getting {
            dependencies {
                implementation(kotlin("test"))
            }
        }

        val jsMain by getting {
            dependencies {
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core-js:1.9.0")
            }
        }

    }
}

// Adds practice positions for the Learn screen: ./gradlew :shared:generateExercises
// Published positions are never touched. -PdryRun writes to build/, -PoutputFile to a file of your choice, and
// -PbuildOn=1 builds on the first published file only, to repeat how the second one was made. See DEVELOPMENT.md.
tasks.register<JavaExec>("generateExercises") {
    val test = kotlin.jvm().compilations.getByName("test")
    classpath = test.output.allOutputs + test.runtimeDependencyFiles!!
    mainClass.set("domain.learn.GenerateExercisesKt")
    val resources = rootDir.resolve("web/src/jsMain/resources")
    val base = project.findProperty("buildOn") as String?
    val output = project.findProperty("outputFile") as String?
        ?: if (project.hasProperty("dryRun")) temporaryDir.resolve("exercises-dry-run-${System.currentTimeMillis()}.json").path else null
    val standard = generateSequence(2) { it + 1 }.first { base != null && it == base.toInt() + 1 || !resources.resolve("learn/exercises-$it.json").exists() }
    args = listOfNotNull(resources.path, output ?: resources.resolve("learn/exercises-$standard.json").path, base)
}
