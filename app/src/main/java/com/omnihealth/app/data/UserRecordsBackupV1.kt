package com.omnihealth.app.data

import java.time.LocalDate
import java.time.ZoneId
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.io.StringWriter
import java.io.Writer
import java.nio.charset.StandardCharsets
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Portable user-authored record payload. Local Room surrogate IDs are deliberately omitted. */
data class UserRecordsBackupV1(
    val createdAtEpochMillis: Long,
    val meals: List<MealRecordV1>,
    val hydration: List<HydrationRecordV1>,
    val weights: List<WeightRecordV1>,
    val moods: List<MoodRecordV1>,
    val heartRates: List<HeartRateRecordV1>,
    val steps: List<StepsRecordV1>,
    val sleep: List<SleepRecordV1>,
    val trainingSessions: List<TrainingRecordV1>,
)

data class MealRecordV1(
    val title: String,
    val note: String,
    val mealType: String,
    val occurredAtEpochMillis: Long,
    val localDate: String,
    val timeZoneId: String,
    val caloriesKcal: Int?,
    val nutritionStatus: String,
)

data class HydrationRecordV1(val volumeMl: Int, val occurredAtEpochMillis: Long, val localDate: String, val timeZoneId: String, val source: String)
data class WeightRecordV1(val weightKg: Double, val occurredAtEpochMillis: Long, val localDate: String, val timeZoneId: String, val source: String)
data class MoodRecordV1(val moodLevel: Int, val note: String, val occurredAtEpochMillis: Long, val localDate: String, val timeZoneId: String, val source: String)
data class HeartRateRecordV1(val beatsPerMinute: Int, val occurredAtEpochMillis: Long, val localDate: String, val timeZoneId: String, val source: String)
data class StepsRecordV1(val steps: Long, val occurredAtEpochMillis: Long, val localDate: String, val timeZoneId: String, val source: String)
data class SleepRecordV1(val startAtEpochMillis: Long, val endAtEpochMillis: Long, val durationMinutes: Long, val sleepDate: String, val timeZoneId: String, val source: String)
data class TrainingRecordV1(
    val title: String,
    val startedAtEpochMillis: Long,
    val endedAtEpochMillis: Long?,
    val durationSeconds: Long?,
    val pausedAtEpochMillis: Long?,
    val totalPausedMillis: Long,
    val localDate: String,
    val timeZoneId: String,
    val source: String,
)

/** JSON v1 format codec; Room integration lives in UserRecordsBackupRepository; SAF/file UI is separate. */
object UserRecordsBackupCodecV1 {
    const val FORMAT = "com.omnihealth.backup"
    const val FORMAT_VERSION = 1
    const val ROOM_SCHEMA_VERSION = 13

    fun encode(backup: UserRecordsBackupV1): String = StringWriter().also { writeTo(backup, it) }.toString()

    /** Streams one record object at a time; [output] remains owned by the caller. */
    fun measureUtf8Bytes(backup: UserRecordsBackupV1): Int = UserRecordsBackupExportPolicy.measureUtf8 { writeTo(backup, it) }

    fun writeTo(backup: UserRecordsBackupV1, output: OutputStream) {
        validateBackup(backup)
        val limited = UserRecordsBackupExportPolicy.LimitedOutputStream(output)
        val writer = OutputStreamWriter(limited, StandardCharsets.UTF_8)
        writeTo(backup, writer)
        writer.flush()
    }

    internal fun validateBackup(backup: UserRecordsBackupV1) {
        val recordCount = backup.meals.size.toLong() + backup.hydration.size + backup.weights.size + backup.moods.size +
            backup.heartRates.size + backup.steps.size + backup.sleep.size + backup.trainingSessions.size
        UserRecordsBackupExportPolicy.requireRecordCount(recordCount)
        require(backup.steps.none { it.source == HEALTH_CONNECT }) { "Health Connect step snapshots are not exportable user records" }
        require(backup.sleep.none { it.source == HEALTH_CONNECT }) { "Health Connect sleep snapshots are not exportable user records" }
        validate(backup)
    }

    private fun writeTo(backup: UserRecordsBackupV1, writer: Writer) {
        validateBackup(backup)
        writer.write("""{"format":${JSONObject.quote(FORMAT)},"formatVersion":$FORMAT_VERSION,"schemaVersion":$ROOM_SCHEMA_VERSION,"createdAtEpochMillis":${backup.createdAtEpochMillis},"scope":${JSONObject.quote("user_records_without_health_connect_cache")},"counts":${counts(backup)},"records":{""")
        writeCollection(writer, "meals", backup.meals, first = true)
        writeCollection(writer, "hydration", backup.hydration)
        writeCollection(writer, "weights", backup.weights)
        writeCollection(writer, "moods", backup.moods)
        writeCollection(writer, "heartRates", backup.heartRates)
        writeCollection(writer, "steps", backup.steps)
        writeCollection(writer, "sleep", backup.sleep)
        writeCollection(writer, "trainingSessions", backup.trainingSessions)
        writer.write("}}")
    }

    private fun <T : Any> writeCollection(writer: Writer, name: String, records: List<T>, first: Boolean = false) {
        if (!first) writer.write(",")
        writer.write("${JSONObject.quote(name)}:[")
        records.forEachIndexed { index, record ->
            if (index > 0) writer.write(",")
            writer.write(record.toJsonString())
        }
        writer.write("]")
    }

    private fun Any.toJsonString(): String = when (this) {
        is MealRecordV1 -> toJson().toString()
        is HydrationRecordV1 -> toJson().toString()
        is WeightRecordV1 -> toJson().toString()
        is MoodRecordV1 -> toJson().toString()
        is HeartRateRecordV1 -> toJson().toString()
        is StepsRecordV1 -> toJson().toString()
        is SleepRecordV1 -> toJson().toString()
        is TrainingRecordV1 -> toJson().toString()
        else -> error("Unknown backup record type")
    }

    @Throws(JSONException::class, IllegalArgumentException::class)
    fun decode(json: String): UserRecordsBackupV1 {
        UserRecordsBackupImportPolicy.preflightJson(json)
        val root = JSONObject(json)
        require(root.requiredString("format") == FORMAT) { "Unsupported backup format" }
        require(root.requiredInt("formatVersion") == FORMAT_VERSION) { "Unsupported backup format version" }
        require(root.requiredInt("schemaVersion") == ROOM_SCHEMA_VERSION) { "Unsupported Room schema version" }
        require(root.requiredString("scope") == "user_records_without_health_connect_cache") { "Unsupported backup scope" }
        require(root.keys().asSequence().toSet() == setOf("format", "formatVersion", "schemaVersion", "createdAtEpochMillis", "scope", "counts", "records")) {
            "Unexpected backup fields"
        }
        val records = root.getJSONObject("records")
        require(records.keys().asSequence().toSet() == RECORD_COLLECTIONS) { "Unexpected or missing record collections" }
        val declaredRecordItems = RECORD_COLLECTIONS.sumOf { records.getJSONArray(it).length().toLong() }
        UserRecordsBackupExportPolicy.requireRecordCount(declaredRecordItems)
        val backup = UserRecordsBackupV1(
            createdAtEpochMillis = root.requiredLong("createdAtEpochMillis"),
            meals = records.array("meals") { meal(it) },
            hydration = records.array("hydration") { hydration(it) },
            weights = records.array("weights") { weight(it) },
            moods = records.array("moods") { mood(it) },
            heartRates = records.array("heartRates") { heartRate(it) },
            steps = records.array("steps") { steps(it) },
            sleep = records.array("sleep") { sleep(it) },
            trainingSessions = records.array("trainingSessions") { training(it) },
        )
        val actualCounts = counts(backup)
        val declaredCounts = root.getJSONObject("counts")
        actualCounts.keys().forEach { key ->
            require(declaredCounts.requiredInt(key) == actualCounts.getInt(key)) { "Record count mismatch for $key" }
        }
        require(declaredCounts.length() == actualCounts.length()) { "Unexpected or missing record counts" }
        require(root.getInt("schemaVersion") == ROOM_SCHEMA_VERSION) { "Unsupported Room schema version" }
        validate(backup)
        require(backup.steps.none { it.source == HEALTH_CONNECT }) { "Health Connect step snapshots are not importable user records" }
        require(backup.sleep.none { it.source == HEALTH_CONNECT }) { "Health Connect sleep snapshots are not importable user records" }
        return backup
    }

    private fun validate(backup: UserRecordsBackupV1) {
        require(backup.createdAtEpochMillis >= 0) { "Invalid creation timestamp" }
        require(backup.meals.all {
            it.title.isNotBlank() && it.title.length <= MAX_TEXT_CHARS && it.note.length <= MAX_TEXT_CHARS && it.mealType in MEAL_TYPES &&
                (it.caloriesKcal == null || it.caloriesKcal in 0..5000) &&
                it.nutritionStatus in NUTRITION_STATUSES &&
                (it.caloriesKcal == null) == (it.nutritionStatus == "NOT_ESTIMATED") && validDateAndZone(it.localDate, it.timeZoneId) &&
                it.occurredAtEpochMillis >= 0
        }) { "Invalid meal record" }
        require(backup.hydration.all {
            it.volumeMl in 1..5000 && it.source == "MANUAL" && it.occurredAtEpochMillis >= 0 && validDateAndZone(it.localDate, it.timeZoneId)
        }) { "Invalid hydration record" }
        require(backup.weights.all {
            it.weightKg.isFinite() && it.weightKg in 1.0..500.0 && it.source == "MANUAL" && it.occurredAtEpochMillis >= 0 && validDateAndZone(it.localDate, it.timeZoneId)
        }) { "Invalid weight record" }
        require(backup.moods.all {
            it.moodLevel in 1..5 && it.note.length <= MAX_TEXT_CHARS && it.source == "MANUAL" && it.occurredAtEpochMillis >= 0 && validDateAndZone(it.localDate, it.timeZoneId)
        }) { "Invalid mood record" }
        require(backup.heartRates.all {
            it.beatsPerMinute in 20..250 && it.source == "MANUAL" && it.occurredAtEpochMillis >= 0 && validDateAndZone(it.localDate, it.timeZoneId)
        }) { "Invalid heart rate record" }
        require(backup.steps.all {
            it.steps >= 0 && it.source == "LOCAL_SENSOR" && it.occurredAtEpochMillis >= 0 && validDateAndZone(it.localDate, it.timeZoneId)
        }) { "Invalid local step record" }
        // Match Room's unique (localDate, source) index before offering a restore.
        val stepDays = HashSet<String>()
        require(backup.steps.all { stepDays.add(it.localDate) }) { "Duplicate local step day" }
        require(backup.sleep.all {
            val elapsed = it.endAtEpochMillis - it.startAtEpochMillis
            it.source == "MANUAL" && it.startAtEpochMillis >= 0 && it.endAtEpochMillis > it.startAtEpochMillis &&
                it.durationMinutes in 1..1440 && elapsed == it.durationMinutes * 60_000 && validDateAndZone(it.sleepDate, it.timeZoneId)
        }) { "Invalid manual sleep interval" }
        require(backup.trainingSessions.all {
            val end = it.endedAtEpochMillis
            val elapsed = if (end != null) end - it.startedAtEpochMillis else null
            it.title.isNotBlank() && it.title.length <= MAX_TEXT_CHARS && it.source == "MANUAL_TIMER" && it.startedAtEpochMillis >= 0 &&
                (end == null || end >= it.startedAtEpochMillis) &&
                it.totalPausedMillis >= 0 &&
                (if (elapsed == null) {
                    it.durationSeconds == null && (it.pausedAtEpochMillis == null ||
                        it.pausedAtEpochMillis >= it.startedAtEpochMillis &&
                        it.totalPausedMillis <= it.pausedAtEpochMillis - it.startedAtEpochMillis)
                } else {
                    // Mirror finishTraining: subtract all pauses before truncating milliseconds.
                    it.pausedAtEpochMillis == null && it.totalPausedMillis <= elapsed &&
                        it.durationSeconds == (elapsed - it.totalPausedMillis) / 1000L
                }) &&
                validDateAndZone(it.localDate, it.timeZoneId)
        }) { "Invalid training session" }
    }

    private fun validDateAndZone(date: String, zoneId: String): Boolean =
        runCatching { LocalDate.parse(date); ZoneId.of(zoneId) }.isSuccess

    private fun counts(b: UserRecordsBackupV1) = JSONObject()
        .put("meals", b.meals.size).put("hydration", b.hydration.size).put("weights", b.weights.size)
        .put("moods", b.moods.size).put("heartRates", b.heartRates.size).put("steps", b.steps.size)
        .put("sleep", b.sleep.size).put("trainingSessions", b.trainingSessions.size)

    private fun <T> JSONObject.array(name: String, decode: (JSONObject) -> T): List<T> =
        getJSONArray(name).objects(decode)

    private fun <T> JSONArray.objects(decode: (JSONObject) -> T): List<T> =
        (0 until length()).map { index -> decode(getJSONObject(index)) }

    private fun JSONObject.requireKeys(vararg expected: String) {
        require(keys().asSequence().toSet() == expected.toSet()) { "Unexpected or missing record fields" }
    }

    private fun JSONObject.requiredString(name: String): String =
        (get(name) as? String) ?: throw IllegalArgumentException("Expected string field: $name")

    private fun JSONObject.requiredLong(name: String): Long {
        val number = get(name) as? Number ?: throw IllegalArgumentException("Expected integer field: $name")
        val value = number.toLong()
        require(number.toDouble().isFinite() && number.toDouble() == value.toDouble()) { "Expected integer field: $name" }
        return value
    }

    private fun JSONObject.requiredInt(name: String): Int {
        val value = requiredLong(name)
        require(value in Int.MIN_VALUE..Int.MAX_VALUE) { "Integer field out of range: $name" }
        return value.toInt()
    }

    private fun JSONObject.requiredDouble(name: String): Double =
        (get(name) as? Number)?.toDouble() ?: throw IllegalArgumentException("Expected numeric field: $name")

    private fun JSONObject.nullableLong(name: String): Long? {
        require(has(name)) { "Missing nullable field: $name" }
        return if (isNull(name)) null else requiredLong(name)
    }

    private fun JSONObject.nullableInt(name: String): Int? {
        require(has(name)) { "Missing nullable field: $name" }
        return if (isNull(name)) null else requiredInt(name)
    }

    private fun MealRecordV1.toJson() = JSONObject().put("title", title).put("note", note).put("mealType", mealType)
        .put("occurredAtEpochMillis", occurredAtEpochMillis).put("localDate", localDate).put("timeZoneId", timeZoneId)
        .put("caloriesKcal", caloriesKcal ?: JSONObject.NULL).put("nutritionStatus", nutritionStatus)
    private fun HydrationRecordV1.toJson() = JSONObject().put("volumeMl", volumeMl).put("occurredAtEpochMillis", occurredAtEpochMillis).put("localDate", localDate).put("timeZoneId", timeZoneId).put("source", source)
    private fun WeightRecordV1.toJson() = JSONObject().put("weightKg", weightKg).put("occurredAtEpochMillis", occurredAtEpochMillis).put("localDate", localDate).put("timeZoneId", timeZoneId).put("source", source)
    private fun MoodRecordV1.toJson() = JSONObject().put("moodLevel", moodLevel).put("note", note).put("occurredAtEpochMillis", occurredAtEpochMillis).put("localDate", localDate).put("timeZoneId", timeZoneId).put("source", source)
    private fun HeartRateRecordV1.toJson() = JSONObject().put("beatsPerMinute", beatsPerMinute).put("occurredAtEpochMillis", occurredAtEpochMillis).put("localDate", localDate).put("timeZoneId", timeZoneId).put("source", source)
    private fun StepsRecordV1.toJson() = JSONObject().put("steps", steps).put("occurredAtEpochMillis", occurredAtEpochMillis).put("localDate", localDate).put("timeZoneId", timeZoneId).put("source", source)
    private fun SleepRecordV1.toJson() = JSONObject().put("startAtEpochMillis", startAtEpochMillis).put("endAtEpochMillis", endAtEpochMillis).put("durationMinutes", durationMinutes).put("sleepDate", sleepDate).put("timeZoneId", timeZoneId).put("source", source)
    private fun TrainingRecordV1.toJson() = JSONObject().put("title", title).put("startedAtEpochMillis", startedAtEpochMillis)
        .put("endedAtEpochMillis", endedAtEpochMillis ?: JSONObject.NULL).put("durationSeconds", durationSeconds ?: JSONObject.NULL)
        .put("pausedAtEpochMillis", pausedAtEpochMillis ?: JSONObject.NULL).put("totalPausedMillis", totalPausedMillis)
        .put("localDate", localDate).put("timeZoneId", timeZoneId).put("source", source)

    private fun meal(o: JSONObject): MealRecordV1 {
        o.requireKeys("title", "note", "mealType", "occurredAtEpochMillis", "localDate", "timeZoneId", "caloriesKcal", "nutritionStatus")
        return MealRecordV1(o.requiredString("title"), o.requiredString("note"), o.requiredString("mealType"), o.requiredLong("occurredAtEpochMillis"), o.requiredString("localDate"), o.requiredString("timeZoneId"), o.nullableInt("caloriesKcal"), o.requiredString("nutritionStatus"))
    }
    private fun hydration(o: JSONObject): HydrationRecordV1 {
        o.requireKeys("volumeMl", "occurredAtEpochMillis", "localDate", "timeZoneId", "source")
        return HydrationRecordV1(o.requiredInt("volumeMl"), o.requiredLong("occurredAtEpochMillis"), o.requiredString("localDate"), o.requiredString("timeZoneId"), o.requiredString("source"))
    }
    private fun weight(o: JSONObject): WeightRecordV1 {
        o.requireKeys("weightKg", "occurredAtEpochMillis", "localDate", "timeZoneId", "source")
        return WeightRecordV1(o.requiredDouble("weightKg"), o.requiredLong("occurredAtEpochMillis"), o.requiredString("localDate"), o.requiredString("timeZoneId"), o.requiredString("source"))
    }
    private fun mood(o: JSONObject): MoodRecordV1 {
        o.requireKeys("moodLevel", "note", "occurredAtEpochMillis", "localDate", "timeZoneId", "source")
        return MoodRecordV1(o.requiredInt("moodLevel"), o.requiredString("note"), o.requiredLong("occurredAtEpochMillis"), o.requiredString("localDate"), o.requiredString("timeZoneId"), o.requiredString("source"))
    }
    private fun heartRate(o: JSONObject): HeartRateRecordV1 {
        o.requireKeys("beatsPerMinute", "occurredAtEpochMillis", "localDate", "timeZoneId", "source")
        return HeartRateRecordV1(o.requiredInt("beatsPerMinute"), o.requiredLong("occurredAtEpochMillis"), o.requiredString("localDate"), o.requiredString("timeZoneId"), o.requiredString("source"))
    }
    private fun steps(o: JSONObject): StepsRecordV1 {
        o.requireKeys("steps", "occurredAtEpochMillis", "localDate", "timeZoneId", "source")
        return StepsRecordV1(o.requiredLong("steps"), o.requiredLong("occurredAtEpochMillis"), o.requiredString("localDate"), o.requiredString("timeZoneId"), o.requiredString("source"))
    }
    private fun sleep(o: JSONObject): SleepRecordV1 {
        o.requireKeys("startAtEpochMillis", "endAtEpochMillis", "durationMinutes", "sleepDate", "timeZoneId", "source")
        return SleepRecordV1(o.requiredLong("startAtEpochMillis"), o.requiredLong("endAtEpochMillis"), o.requiredLong("durationMinutes"), o.requiredString("sleepDate"), o.requiredString("timeZoneId"), o.requiredString("source"))
    }
    private fun training(o: JSONObject): TrainingRecordV1 {
        o.requireKeys("title", "startedAtEpochMillis", "endedAtEpochMillis", "durationSeconds", "pausedAtEpochMillis", "totalPausedMillis", "localDate", "timeZoneId", "source")
        return TrainingRecordV1(o.requiredString("title"), o.requiredLong("startedAtEpochMillis"), o.nullableLong("endedAtEpochMillis"), o.nullableLong("durationSeconds"), o.nullableLong("pausedAtEpochMillis"), o.requiredLong("totalPausedMillis"), o.requiredString("localDate"), o.requiredString("timeZoneId"), o.requiredString("source"))
    }

    private val RECORD_COLLECTIONS = setOf("meals", "hydration", "weights", "moods", "heartRates", "steps", "sleep", "trainingSessions")
    private val MEAL_TYPES = setOf("早餐", "午餐", "晚餐", "加餐")
    private val NUTRITION_STATUSES = setOf("NOT_ESTIMATED", "CONFIRMED_MANUAL")
    private const val HEALTH_CONNECT = "HEALTH_CONNECT"
    private const val MAX_TEXT_CHARS = UserRecordsBackupImportPolicy.MAX_STRING_CHARS
}
