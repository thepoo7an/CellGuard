package io.github.thepoo7an.cellguard.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
  entities = [
    SessionEntity::class,
    SignalSampleEntity::class,
    NetworkSampleEntity::class,
    SessionEventEntity::class,
    SettingsEntity::class,
  ],
  version = 1,
  exportSchema = false,
)
abstract class CellGuardDatabase : RoomDatabase() {
  abstract fun sessionDao(): SessionDao
  abstract fun signalSampleDao(): SignalSampleDao
  abstract fun networkSampleDao(): NetworkSampleDao
  abstract fun sessionEventDao(): SessionEventDao
  abstract fun settingsDao(): SettingsDao

  companion object {
    @Volatile private var instance: CellGuardDatabase? = null

    fun getInstance(context: Context): CellGuardDatabase {
      return instance ?: synchronized(this) {
        instance ?: Room.databaseBuilder(
          context.applicationContext,
          CellGuardDatabase::class.java,
          "cellguard_telemetry.db",
        ).build().also { instance = it }
      }
    }
  }
}
