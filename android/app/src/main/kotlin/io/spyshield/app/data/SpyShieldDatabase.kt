package io.spyshield.app.data

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(entities = [IncidentEntity::class], version = 1, exportSchema = true)
abstract class SpyShieldDatabase : RoomDatabase() {
    abstract fun incidents(): IncidentDao
}
