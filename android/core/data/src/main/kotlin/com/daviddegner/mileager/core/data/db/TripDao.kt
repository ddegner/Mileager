package com.daviddegner.mileager.core.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface TripDao {
    @Query("SELECT * FROM trips ORDER BY start_at DESC")
    fun observeAll(): Flow<List<TripEntity>>

    @Query("SELECT * FROM trips WHERE id = :id")
    fun observe(id: String): Flow<TripEntity?>

    @Query("SELECT * FROM trips WHERE id = :id")
    suspend fun get(id: String): TripEntity?

    @Query("SELECT * FROM trips WHERE start_at >= :fromMillis AND start_at < :toMillis ORDER BY start_at ASC")
    suspend fun inRange(fromMillis: Long, toMillis: Long): List<TripEntity>

    @Query(
        "SELECT * FROM trips WHERE (start_address IS NULL AND start_latitude IS NOT NULL) " +
            "OR (end_address IS NULL AND end_latitude IS NOT NULL)",
    )
    suspend fun missingAddresses(): List<TripEntity>

    @Upsert
    suspend fun upsert(trip: TripEntity)

    @Upsert
    suspend fun upsertAll(trips: List<TripEntity>)

    @Query("DELETE FROM trips WHERE id = :id")
    suspend fun delete(id: String)
}
