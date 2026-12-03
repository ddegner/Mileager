package com.daviddegner.mileager.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class GeoTest {
    @Test fun polylineRoundTripsGoogleReferenceExample() {
        val points = listOf(Coordinate(38.5, -120.2), Coordinate(40.7, -120.95), Coordinate(43.252, -126.453))
        val encoded = PolylineCodec.encode(points)
        assertEquals("_p~iF~ps|U_ulLnnqC_mqNvxq`@", encoded)
        assertEquals(points, PolylineCodec.decode(encoded))
    }

    @Test fun haversineMatchesKnownDistance() {
        // One degree of latitude is ~111.2 km.
        assertEquals(111_195.0, GeoMath.distanceMeters(Coordinate(0.0, 0.0), Coordinate(1.0, 0.0)), 50.0)
    }

    @Test fun simplifyDropsCollinearPointsButKeepsCorners() {
        val line = (0..10).map { Coordinate(40.0 + it * 0.0001, -73.0) } + Coordinate(40.001, -72.999)
        val simplified = GeoMath.simplify(line, 8.0)
        assertEquals(listOf(line.first(), line[10], line.last()), simplified)
    }

    @Test fun distanceUnitsConvert() {
        assertEquals(1.0, DistanceConversion.milesFromMeters(1_609.344), 1e-12)
        assertEquals("1.61", DistanceFormatting.csvValue(1_609.344, DistanceUnit.KILOMETERS))
    }
}
