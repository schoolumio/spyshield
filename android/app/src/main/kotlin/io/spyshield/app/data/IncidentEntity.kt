package io.spyshield.app.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import io.spyshield.detection.Classification
import io.spyshield.detection.Confidence
import io.spyshield.detection.DetectionEvent
import io.spyshield.detection.DetectionSource
import io.spyshield.detection.IndicatorCategory
import io.spyshield.detection.Phase
import kotlinx.coroutines.flow.Flow

/** DETECTION = produced by the engine. USER_ACTION = something the user did (e.g. emergency mode). */
enum class IncidentKind { DETECTION, USER_ACTION }

@Entity(tableName = "incidents")
data class IncidentEntity(
    @PrimaryKey val id: String,
    val timestamp: Long,
    val source: String,
    val osVersion: String,
    val appContext: String?,
    val classification: String,
    val phase: String,
    val confidence: String,
    val evidence: String,
    val recommendedAction: String,
    val indicators: String,
    val kind: String,
)

fun DetectionEvent.toEntity(kind: IncidentKind = IncidentKind.DETECTION) = IncidentEntity(
    id, timestampMillis, source.name, osVersion, appContext, classification.name, phase.name, confidence.name,
    evidence, recommendedAction, indicators.joinToString(",") { it.name }, kind.name,
)

fun IncidentEntity.toEvent() = DetectionEvent(
    id = id, timestampMillis = timestamp,
    source = DetectionSource.valueOf(source), osVersion = osVersion, appContext = appContext,
    classification = Classification.valueOf(classification), phase = Phase.valueOf(phase),
    confidence = Confidence.valueOf(confidence), evidence = evidence, recommendedAction = recommendedAction,
    indicators = indicators.split(',').filter { it.isNotBlank() }.map { IndicatorCategory.valueOf(it) },
)

val IncidentEntity.incidentKind get() = IncidentKind.valueOf(kind)

@Dao
interface IncidentDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insert(e: IncidentEntity)
    @Query("SELECT * FROM incidents WHERE timestamp >= :since ORDER BY timestamp DESC LIMIT :limit")
    fun observe(since: Long, limit: Int): Flow<List<IncidentEntity>>
    @Query("SELECT * FROM incidents ORDER BY timestamp DESC") suspend fun all(): List<IncidentEntity>
    @Query("SELECT * FROM incidents WHERE id = :id") suspend fun get(id: String): IncidentEntity?
    @Query("DELETE FROM incidents WHERE timestamp < :before") suspend fun deleteOlderThan(before: Long): Int
    @Query("DELETE FROM incidents") suspend fun deleteAll()
    @Query("SELECT COUNT(*) FROM incidents") suspend fun count(): Int
}
