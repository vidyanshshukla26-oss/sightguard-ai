package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "detection_events")
data class DetectionEventEntity(
    @androidx.room.PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val category: String,
    val direction: String,
    val distanceMeters: Float?,
    val dangerLevel: String,
    val timestampMs: Long = System.currentTimeMillis()
)

@Dao
interface DetectionEventDao {
    @Query("SELECT * FROM detection_events ORDER BY timestampMs DESC LIMIT 100")
    fun observeRecentEvents(): Flow<List<DetectionEventEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvent(event: DetectionEventEntity)

    @Query("DELETE FROM detection_events")
    suspend fun clearAll()
}

@Database(entities = [DetectionEventEntity::class], version = 1, exportSchema = false)
abstract class SightGuardDatabase : RoomDatabase() {
    abstract fun detectionEventDao(): DetectionEventDao

    companion object {
        @Volatile
        private var INSTANCE: SightGuardDatabase? = null

        fun getInstance(context: Context): SightGuardDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SightGuardDatabase::class.java,
                    "sightguard_local.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}

class DetectionHistoryRepository(private val dao: DetectionEventDao) {
    val recentEvents: Flow<List<DetectionEventEntity>> = dao.observeRecentEvents()

    suspend fun logDetection(
        category: String,
        direction: String,
        distanceMeters: Float?,
        dangerLevel: String
    ) {
        dao.insertEvent(
            DetectionEventEntity(
                category = category,
                direction = direction,
                distanceMeters = distanceMeters,
                dangerLevel = dangerLevel
            )
        )
    }

    suspend fun clearHistory() = dao.clearAll()
}
