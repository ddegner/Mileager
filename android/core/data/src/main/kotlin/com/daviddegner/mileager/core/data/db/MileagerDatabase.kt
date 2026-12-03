package com.daviddegner.mileager.core.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(entities = [TripEntity::class], version = 1, exportSchema = true)
abstract class MileagerDatabase : RoomDatabase() {
    abstract fun tripDao(): TripDao

    companion object {
        const val NAME = "mileager.db"
    }
}
