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

// Writes the practice positions of the Learn screen: ./gradlew :shared:generateExercises
// Published positions keep their IDs and boards; see DEVELOPMENT.md before replacing the file.
tasks.register<JavaExec>("generateExercises") {
    val test = kotlin.jvm().compilations.getByName("test")
    classpath = test.output.allOutputs + test.runtimeDependencyFiles!!
    mainClass.set("domain.learn.GenerateExercisesKt")
    args = listOfNotNull(rootDir.resolve("web/src/jsMain/resources").path, project.findProperty("outputFile") as String?)
}
