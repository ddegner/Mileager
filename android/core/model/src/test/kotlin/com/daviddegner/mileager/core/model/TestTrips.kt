package com.daviddegner.mileager.core.model

import java.time.Instant

fun testTrip(
    id: String = "11111111-2222-3333-4444-555555555555",
    start: String = "2026-09-15T14:00:00Z",
    end: String = "2026-09-15T14:30:00Z",
    meters: Double = DistanceConversion.metersFromMiles(10.0),
    classification: TripClassification? = TripClassification.BUSINESS,
    purpose: String? = "Client shoot",
    startAddress: String? = "1 Main St, Boston, MA",
    endAddress: String? = "2 Elm St, Cambridge, MA",
    tolls: Double = 0.0,
    parking: Double = 0.0,
    override: Double? = null,
    source: CaptureSource = CaptureSource.AUTOMATIC,
    notes: String? = null,
) = Trip(
    id = id,
    createdAt = Instant.parse(start),
    updatedAt = Instant.parse(start),
    captureSource = source,
    startAt = Instant.parse(start),
    endAt = Instant.parse(end),
    startAddress = startAddress,
    endAddress = endAddress,
    distanceMeters = meters,
    classification = classification,
    businessPurpose = purpose,
    notes = notes,
    tollsAmount = tolls,
    parkingAmount = parking,
    manualDistanceOverrideMeters = override,
).withNormalizedStatus()
