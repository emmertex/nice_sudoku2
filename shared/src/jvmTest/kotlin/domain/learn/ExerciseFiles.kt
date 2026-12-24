package domain.learn

import kotlinx.serialization.json.Json
import java.io.File

/** The files with published positions, oldest first: exercises.json, exercises-2.json and so on. */
fun exerciseFiles(resources: File): List<File> = generateSequence(1) { it + 1 }
    .map { File(resources, if (it == 1) "learn/exercises.json" else "learn/exercises-$it.json") }.takeWhile { it.exists() }.toList()

fun publishedExercises(resources: File = File("../web/src/jsMain/resources")): List<Exercise> =
    exerciseFiles(resources).flatMap { Json.decodeFromString<ExerciseFile>(it.readText()).exercises }
