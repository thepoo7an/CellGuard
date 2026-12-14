package io.github.thepoo7an.cellguard.data.repository

import androidx.room.withTransaction
import io.github.thepoo7an.cellguard.data.local.CellGuardDatabase
import io.github.thepoo7an.cellguard.data.local.NetworkSampleDao
import io.github.thepoo7an.cellguard.data.local.NetworkSampleEntity
import io.github.thepoo7an.cellguard.data.local.SessionDao
import io.github.thepoo7an.cellguard.data.local.SessionEntity
import io.github.thepoo7an.cellguard.data.local.SessionEventDao
import io.github.thepoo7an.cellguard.data.local.SessionEventEntity
import io.github.thepoo7an.cellguard.data.local.SignalSampleDao
import io.github.thepoo7an.cellguard.data.local.SignalSampleEntity
import kotlinx.coroutines.flow.Flow

class SessionRepository(
  private val database: CellGuardDatabase,
  private val sessionDao: SessionDao,
  private val signalSampleDao: SignalSampleDao,
  private val networkSampleDao: NetworkSampleDao,
  private val sessionEventDao: SessionEventDao,
) {
  val allSessions: Flow<List<SessionEntity>> = sessionDao.observeAllSessions()
  val recentEvents: Flow<List<SessionEventEntity>> = sessionEventDao.observeRecentEvents(50)
  val totalSignalSampleCount: Flow<Int> = signalSampleDao.observeTotalCount()
  val totalNetworkSampleCount: Flow<Int> = networkSampleDao.observeTotalCount()

  fun observeSession(sessionId: String): Flow<SessionEntity?> =
    sessionDao.observeSession(sessionId)

  fun observeSignalSamples(sessionId: String): Flow<List<SignalSampleEntity>> =
    signalSampleDao.observeForSession(sessionId)

  fun observeNetworkSamples(sessionId: String): Flow<List<NetworkSampleEntity>> =
    networkSampleDao.observeForSession(sessionId)

  fun observeSessionEvents(sessionId: String): Flow<List<SessionEventEntity>> =
    sessionEventDao.observeForSession(sessionId)

  suspend fun getSessionEventsAsc(sessionId: String): List<SessionEventEntity> =
    sessionEventDao.getForSessionAsc(sessionId)

  suspend fun getSessionById(sessionId: String): SessionEntity? =
    sessionDao.getSessionById(sessionId)

  suspend fun getOpenSession(): SessionEntity? = sessionDao.getOpenSession()

  suspend fun createSession(session: SessionEntity) = sessionDao.insertSession(session)

  suspend fun updateSession(session: SessionEntity) = sessionDao.updateSession(session)

  suspend fun updateSessionWithEvent(
    session: SessionEntity,
    event: SessionEventEntity,
  ) {
    database.withTransaction {
      sessionDao.updateSession(session)
      sessionEventDao.insertEvent(event)
    }
  }

  suspend fun insertSignalSamplesBatch(samples: List<SignalSampleEntity>) {
    if (samples.isNotEmpty()) signalSampleDao.insertBatch(samples)
  }

  suspend fun insertNetworkSamplesBatch(samples: List<NetworkSampleEntity>) {
    if (samples.isNotEmpty()) networkSampleDao.insertBatch(samples)
  }

  suspend fun updateSessionAndInsertNetworkSample(
    session: SessionEntity,
    sample: NetworkSampleEntity,
  ) {
    database.withTransaction {
      sessionDao.updateSession(session)
      networkSampleDao.insertBatch(listOf(sample))
    }
  }

  suspend fun insertTelemetrySamplesBatch(
    signalSamples: List<SignalSampleEntity>,
    networkSamples: List<NetworkSampleEntity>,
  ) {
    if (signalSamples.isEmpty() && networkSamples.isEmpty()) return
    database.withTransaction {
      if (signalSamples.isNotEmpty()) signalSampleDao.insertBatch(signalSamples)
      if (networkSamples.isNotEmpty()) networkSampleDao.insertBatch(networkSamples)
    }
  }

  suspend fun getLatestNetworkSampleTimestamp(sessionId: String): Long? =
    networkSampleDao.getLatestTimestampForSession(sessionId)

  suspend fun insertEvent(event: SessionEventEntity) = sessionEventDao.insertEvent(event)

  suspend fun insertEventsBatch(events: List<SessionEventEntity>) {
    if (events.isNotEmpty()) sessionEventDao.insertBatch(events)
  }

  suspend fun deleteSession(sessionId: String) = sessionDao.deleteSession(sessionId)

  suspend fun pruneOldSessions(retentionDays: Int): Int {
    val safeRetentionDays = retentionDays.coerceIn(1, 90)
    val cutoff = System.currentTimeMillis() - safeRetentionDays.toLong() * 24L * 60L * 60L * 1000L
    return sessionDao.deleteSessionsOlderThan(cutoff)
  }

  suspend fun clearCompletedSessions(): Int = sessionDao.deleteAllCompletedSessions()
}
