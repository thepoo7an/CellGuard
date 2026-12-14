package io.github.thepoo7an.cellguard.data.repository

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

  suspend fun getSessionById(sessionId: String): SessionEntity? =
    sessionDao.getSessionById(sessionId)

  suspend fun getOpenSession(): SessionEntity? = sessionDao.getOpenSession()

  suspend fun createSession(session: SessionEntity) = sessionDao.insertSession(session)

  suspend fun updateSession(session: SessionEntity) = sessionDao.updateSession(session)

  suspend fun insertSignalSamplesBatch(samples: List<SignalSampleEntity>) {
    if (samples.isNotEmpty()) signalSampleDao.insertBatch(samples)
  }

  suspend fun insertNetworkSamplesBatch(samples: List<NetworkSampleEntity>) {
    if (samples.isNotEmpty()) networkSampleDao.insertBatch(samples)
  }

  suspend fun insertEvent(event: SessionEventEntity) = sessionEventDao.insertEvent(event)

  suspend fun insertEventsBatch(events: List<SessionEventEntity>) {
    if (events.isNotEmpty()) sessionEventDao.insertBatch(events)
  }

  suspend fun deleteSession(sessionId: String) = sessionDao.deleteSession(sessionId)

  suspend fun pruneOldSessions(retentionDays: Int): Int {
    val cutoff = System.currentTimeMillis() - retentionDays.toLong() * 24L * 60L * 60L * 1000L
    return sessionDao.deleteSessionsOlderThan(cutoff)
  }

  suspend fun clearCompletedSessions(): Int = sessionDao.deleteAllCompletedSessions()
}
