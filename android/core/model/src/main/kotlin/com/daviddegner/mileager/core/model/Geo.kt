package com.daviddegner.mileager.core.model

import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

data class Coordinate(val latitude: Double, val longitude: Double) {
    /** Matches `AddressDisplayFormatter.coordinateLabel` on iOS. */
    fun label(): String = String.format(Locale.ROOT, "%.5f, %.5f", latitude, longitude)
}

object GeoMath {
    private const val EARTH_RADIUS_METERS = 6_371_008.8

    /** Great-circle distance in meters (haversine). */
    fun distanceMeters(a: Coordinate, b: Coordinate): Double {
        val lat1 = Math.toRadians(a.latitude)
        val lat2 = Math.toRadians(b.latitude)
        val dLat = lat2 - lat1
        val dLon = Math.toRadians(b.longitude - a.longitude)
        val h = sin(dLat / 2).pow(2) + cos(lat1) * cos(lat2) * sin(dLon / 2).pow(2)
        return 2 * EARTH_RADIUS_METERS * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }

    fun pathDistanceMeters(points: List<Coordinate>): Double =
        points.zipWithNext().sumOf { (a, b) -> distanceMeters(a, b) }

    /**
     * Douglas–Peucker simplification using a local equirectangular projection,
     * which is accurate enough at the few-meter tolerances used for routes.
     */
    fun simplify(points: List<Coordinate>, toleranceMeters: Double): List<Coordinate> {
        if (points.size < 3 || toleranceMeters <= 0) return points
        val keep = BooleanArray(points.size)
        keep[0] = true
        keep[points.lastIndex] = true
        val stack = ArrayDeque<Pair<Int, Int>>()
        stack.addLast(0 to points.lastIndex)
        while (stack.isNotEmpty()) {
            val (start, end) = stack.removeLast()
            var maxDistance = 0.0
            var index = -1
            for (i in start + 1 until end) {
                val d = perpendicularDistanceMeters(points[i], points[start], points[end])
                if (d > maxDistance) {
                    maxDistance = d
                    index = i
                }
            }
            if (index >= 0 && maxDistance > toleranceMeters) {
                keep[index] = true
                stack.addLast(start to index)
                stack.addLast(index to end)
            }
        }
        return points.filterIndexed { i, _ -> keep[i] }
    }

    private fun perpendicularDistanceMeters(p: Coordinate, a: Coordinate, b: Coordinate): Double {
        val metersPerDegreeLat = 111_320.0
        val metersPerDegreeLon = metersPerDegreeLat * cos(Math.toRadians(a.latitude))
        val ax = 0.0
        val ay = 0.0
        val bx = (b.longitude - a.longitude) * metersPerDegreeLon
        val by = (b.latitude - a.latitude) * metersPerDegreeLat
        val px = (p.longitude - a.longitude) * metersPerDegreeLon
        val py = (p.latitude - a.latitude) * metersPerDegreeLat
        val dx = bx - ax
        val dy = by - ay
        val lengthSquared = dx * dx + dy * dy
        if (lengthSquared == 0.0) return sqrt(px * px + py * py)
        val t = ((px * dx + py * dy) / lengthSquared).coerceIn(0.0, 1.0)
        val cx = t * dx
        val cy = t * dy
        return sqrt((px - cx).pow(2) + (py - cy).pow(2))
    }
}

/** Google encoded-polyline format (precision 5), the same encoding stored on iOS. */
object PolylineCodec {
    fun encode(points: List<Coordinate>): String {
        val out = StringBuilder()
        var lastLat = 0L
        var lastLon = 0L
        for (point in points) {
            val lat = (point.latitude * 1e5).roundToLong()
            val lon = (point.longitude * 1e5).roundToLong()
            encodeValue(lat - lastLat, out)
            encodeValue(lon - lastLon, out)
            lastLat = lat
            lastLon = lon
        }
        return out.toString()
    }

    fun decode(encoded: String): List<Coordinate> {
        val points = mutableListOf<Coordinate>()
        var index = 0
        var lat = 0L
        var lon = 0L
        while (index < encoded.length) {
            val (dLat, next) = decodeValue(encoded, index) ?: break
            val (dLon, after) = decodeValue(encoded, next) ?: break
            index = after
            lat += dLat
            lon += dLon
            points += Coordinate(lat / 1e5, lon / 1e5)
        }
        return points
    }

    private fun encodeValue(value: Long, out: StringBuilder) {
        var v = if (value < 0) (value shl 1).inv() else value shl 1
        while (v >= 0x20) {
            out.append(((0x20 or (v and 0x1f).toInt()) + 63).toChar())
            v = v shr 5
        }
        out.append((v + 63).toInt().toChar())
    }

    private fun decodeValue(encoded: String, start: Int): Pair<Long, Int>? {
        var index = start
        var result = 0L
        var shift = 0
        while (true) {
            if (index >= encoded.length) return null
            val b = encoded[index++].code - 63
            result = result or ((b and 0x1f).toLong() shl shift)
            shift += 5
            if (b < 0x20) break
        }
        val value = if (result and 1L != 0L) (result shr 1).inv() else result shr 1
        return value to index
    }
}
