package io.github.thepoo7an.cellguard.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SessionDao {
  @Query("SELECT * FROM sessions ORDER BY startedAt DESC")
  fun observeAllSessions(): Flow<List<SessionEntity>>

  @Query("SELECT * FROM sessions WHERE id = :sessionId LIMIT 1")
  fun observeSession(sessionId: String): Flow<SessionEntity?>

  @Query("SELECT * FROM sessions WHERE id = :sessionId LIMIT 1")
  suspend fun getSessionById(sessionId: String): SessionEntity?

  @Query("SELECT * FROM sessions WHERE status IN ('ACTIVE', 'PAUSED') ORDER BY startedAt DESC LIMIT 1")
  suspend fun getOpenSession(): SessionEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertSession(session: SessionEntity)

  @Update
  suspend fun updateSession(session: SessionEntity)

  @Query("DELETE FROM sessions WHERE id = :sessionId")
  suspend fun deleteSession(sessionId: String)

  @Query("DELETE FROM sessions WHERE startedAt < :cutoffTimestamp AND status NOT IN ('ACTIVE', 'PAUSED')")
  suspend fun deleteSessionsOlderThan(cutoffTimestamp: Long): Int

  @Query("DELETE FROM sessions WHERE status NOT IN ('ACTIVE', 'PAUSED')")
  suspend fun deleteAllCompletedSessions(): Int
}

@Dao
interface SignalSampleDao {
  @Query("SELECT * FROM signal_samples WHERE sessionId = :sessionId ORDER BY timestamp ASC")
  fun observeForSession(sessionId: String): Flow<List<SignalSampleEntity>>

  @Query("SELECT * FROM signal_samples WHERE sessionId = :sessionId ORDER BY timestamp ASC")
  suspend fun getForSession(sessionId: String): List<SignalSampleEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertBatch(samples: List<SignalSampleEntity>)

  @Query("SELECT COUNT(*) FROM signal_samples")
  fun observeTotalCount(): Flow<Int>
}

@Dao
interface NetworkSampleDao {
  @Query("SELECT * FROM network_samples WHERE sessionId = :sessionId ORDER BY timestamp ASC")
  fun observeForSession(sessionId: String): Flow<List<NetworkSampleEntity>>

  @Query("SELECT * FROM network_samples WHERE sessionId = :sessionId ORDER BY timestamp ASC")
  suspend fun getForSession(sessionId: String): List<NetworkSampleEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertBatch(samples: List<NetworkSampleEntity>)

  @Query("SELECT COUNT(*) FROM network_samples")
  fun observeTotalCount(): Flow<Int>

  @Query("SELECT MAX(timestamp) FROM network_samples WHERE sessionId = :sessionId")
  suspend fun getLatestTimestampForSession(sessionId: String): Long?
}

@Dao
interface SessionEventDao {
  @Query("SELECT * FROM session_events WHERE sessionId = :sessionId ORDER BY timestamp DESC")
  fun observeForSession(sessionId: String): Flow<List<SessionEventEntity>>

  @Query("SELECT * FROM session_events WHERE sessionId = :sessionId ORDER BY timestamp ASC")
  suspend fun getForSessionAsc(sessionId: String): List<SessionEventEntity>

  @Query("SELECT * FROM session_events ORDER BY timestamp DESC LIMIT :limit")
  fun observeRecentEvents(limit: Int = 50): Flow<List<SessionEventEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertEvent(event: SessionEventEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertBatch(events: List<SessionEventEntity>)
}

@Dao
interface SettingsDao {
  @Query("SELECT * FROM settings WHERE id = 1 LIMIT 1")
  fun observeSettings(): Flow<SettingsEntity?>

  @Query("SELECT * FROM settings WHERE id = 1 LIMIT 1")
  suspend fun getSettings(): SettingsEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(settings: SettingsEntity)
}
