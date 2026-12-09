package io.spyshield.app.data

import io.spyshield.detection.DetectionEvent
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class IncidentRepository @Inject constructor(private val dao: IncidentDao) {
    suspend fun record(event: DetectionEvent, kind: IncidentKind = IncidentKind.DETECTION) = dao.insert(event.toEntity(kind))

    fun observe(premium: Boolean, now: () -> Long = System::currentTimeMillis): Flow<List<IncidentEntity>> =
        dao.observe(RetentionPolicy.cutoff(now(), premium), RetentionPolicy.limit(premium))


    suspend fun get(id: String) = dao.get(id)
    suspend fun purgeExpired(premium: Boolean, now: Long = System.currentTimeMillis()) =
        dao.deleteOlderThan(RetentionPolicy.cutoff(now, premium))
    suspend fun deleteAll() = dao.deleteAll()
    suspend fun count() = dao.count()

    /** Local data export (JSON) so users can take their data with them. Contains only what is stored. */
    suspend fun exportJson(): String {
        val sb = StringBuilder("[")
        dao.all().forEachIndexed { i, e ->
            if (i > 0) sb.append(',')
            sb.append("{\"id\":").append(q(e.id)).append(",\"timestamp\":").append(e.timestamp)
                .append(",\"kind\":").append(q(e.kind)).append(",\"classification\":").append(q(e.classification))
                .append(",\"phase\":").append(q(e.phase)).append(",\"source\":").append(q(e.source))
                .append(",\"osVersion\":").append(q(e.osVersion)).append(",\"appContext\":").append(e.appContext?.let(::q) ?: "null")
                .append(",\"confidence\":").append(q(e.confidence)).append(",\"evidence\":").append(q(e.evidence))
                .append(",\"recommendedAction\":").append(q(e.recommendedAction)).append(",\"indicators\":").append(q(e.indicators)).append('}')
        }
        return sb.append(']').toString()
    }

    private fun q(s: String) = buildString {
        append('"')
        for (c in s) when (c) {
            '"' -> append("\\\""); '\\' -> append("\\\\"); '\n' -> append("\\n"); '\r' -> append("\\r"); '\t' -> append("\\t")
            else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
        }
        append('"')
    }
}
