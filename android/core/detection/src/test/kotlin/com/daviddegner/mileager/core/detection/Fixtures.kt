package com.daviddegner.mileager.core.detection

import java.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive

/** Loads the iOS replay fixtures (AppCorePackage/Tests/AppCoreTests/Fixtures) unchanged. */
object Fixtures {
    fun load(name: String): List<LocationSample> {
        val text = requireNotNull(javaClass.getResource("/fixtures/$name")) { "Missing fixture $name" }.readText()
        return (Json.parseToJsonElement(text) as JsonArray).map { element ->
            val o = element as JsonObject
            LocationSample(
                timestampMillis = Instant.parse(o.getValue("timestamp").jsonPrimitive.content).toEpochMilli(),
                latitude = o.getValue("latitude").jsonPrimitive.double,
                longitude = o.getValue("longitude").jsonPrimitive.double,
                horizontalAccuracyMeters = o.getValue("horizontalAccuracy").jsonPrimitive.double,
                speedMetersPerSecond = o["speedMetersPerSecond"]?.jsonPrimitive?.doubleOrNull,
                motionHint = when (o["motionHint"]?.jsonPrimitive?.content) {
                    "automotive" -> MotionHint.AUTOMOTIVE
                    "walking" -> MotionHint.WALKING
                    "running" -> MotionHint.RUNNING
                    "cycling" -> MotionHint.CYCLING
                    "stationary" -> MotionHint.STATIONARY
                    else -> MotionHint.UNKNOWN
                },
            )
        }
    }
}

fun millis(iso: String): Long = Instant.parse(iso).toEpochMilli()

/** Feeds every sample, then a final tick, and returns all completed drafts. */
fun TripDetector.replay(samples: List<LocationSample>, finalTickMillis: Long? = null): List<TripDraft> {
    val outputs = samples.flatMap { handle(DetectorEvent.Location(it)) } +
        (finalTickMillis?.let { handle(DetectorEvent.Tick(it)) } ?: emptyList())
    return outputs.filterIsInstance<DetectorOutput.TripCompleted>().map { it.draft }
}
