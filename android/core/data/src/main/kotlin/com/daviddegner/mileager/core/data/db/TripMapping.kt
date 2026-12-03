package com.daviddegner.mileager.core.data.db

import com.daviddegner.mileager.core.model.CaptureSource
import com.daviddegner.mileager.core.model.Coordinate
import com.daviddegner.mileager.core.model.ReviewStatus
import com.daviddegner.mileager.core.model.Trip
import com.daviddegner.mileager.core.model.TripClassification
import java.time.Instant

internal fun TripEntity.toTrip(): Trip = Trip(
    id = id,
    createdAt = Instant.ofEpochMilli(createdAt),
    updatedAt = Instant.ofEpochMilli(updatedAt),
    captureSource = CaptureSource.fromStorage(captureSource),
    startAt = Instant.ofEpochMilli(startAt),
    endAt = Instant.ofEpochMilli(endAt),
    startCoordinate = coordinate(startLatitude, startLongitude),
    endCoordinate = coordinate(endLatitude, endLongitude),
    startAddress = startAddress,
    endAddress = endAddress,
    distanceMeters = distanceMeters,
    routePolyline = routePolyline,
    classification = TripClassification.fromStorage(classification),
    reviewStatus = ReviewStatus.fromStorage(reviewStatus),
    businessPurpose = businessPurpose,
    notes = notes,
    tollsAmount = tollsAmount,
    parkingAmount = parkingAmount,
    manualDistanceOverrideMeters = manualDistanceOverrideMeters,
    attentionReasons = attentionReasons.split('\n').filter { it.isNotBlank() },
)

internal fun Trip.toEntity(): TripEntity = TripEntity(
    id = id,
    createdAt = createdAt.toEpochMilli(),
    updatedAt = updatedAt.toEpochMilli(),
    captureSource = captureSource.storageValue,
    startAt = startAt.toEpochMilli(),
    endAt = endAt.toEpochMilli(),
    startLatitude = startCoordinate?.latitude,
    startLongitude = startCoordinate?.longitude,
    endLatitude = endCoordinate?.latitude,
    endLongitude = endCoordinate?.longitude,
    startAddress = startAddress,
    endAddress = endAddress,
    distanceMeters = distanceMeters,
    routePolyline = routePolyline,
    classification = classification?.storageValue,
    reviewStatus = reviewStatus.storageValue,
    businessPurpose = businessPurpose,
    notes = notes,
    tollsAmount = tollsAmount,
    parkingAmount = parkingAmount,
    manualDistanceOverrideMeters = manualDistanceOverrideMeters,
    attentionReasons = attentionReasons.joinToString("\n"),
)

private fun coordinate(latitude: Double?, longitude: Double?): Coordinate? =
    if (latitude != null && longitude != null) Coordinate(latitude, longitude) else null
