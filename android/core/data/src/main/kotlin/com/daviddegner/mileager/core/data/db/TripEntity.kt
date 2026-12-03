package com.daviddegner.mileager.core.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Room row for a trip. Instants are epoch milliseconds; enums use the iOS raw strings. */
@Entity(
    tableName = "trips",
    indices = [Index("start_at"), Index("review_status")],
)
data class TripEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "capture_source") val captureSource: String,
    @ColumnInfo(name = "start_at") val startAt: Long,
    @ColumnInfo(name = "end_at") val endAt: Long,
    @ColumnInfo(name = "start_latitude") val startLatitude: Double?,
    @ColumnInfo(name = "start_longitude") val startLongitude: Double?,
    @ColumnInfo(name = "end_latitude") val endLatitude: Double?,
    @ColumnInfo(name = "end_longitude") val endLongitude: Double?,
    @ColumnInfo(name = "start_address") val startAddress: String?,
    @ColumnInfo(name = "end_address") val endAddress: String?,
    @ColumnInfo(name = "distance_meters") val distanceMeters: Double,
    @ColumnInfo(name = "route_polyline") val routePolyline: String?,
    val classification: String?,
    @ColumnInfo(name = "review_status") val reviewStatus: String,
    @ColumnInfo(name = "business_purpose") val businessPurpose: String?,
    val notes: String?,
    @ColumnInfo(name = "tolls_amount") val tollsAmount: Double,
    @ColumnInfo(name = "parking_amount") val parkingAmount: Double,
    @ColumnInfo(name = "manual_distance_override_meters") val manualDistanceOverrideMeters: Double?,
    /** Newline-separated attention reasons. */
    @ColumnInfo(name = "attention_reasons") val attentionReasons: String,
)
