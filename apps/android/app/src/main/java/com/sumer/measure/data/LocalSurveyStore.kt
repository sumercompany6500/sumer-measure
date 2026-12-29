package com.sumer.measure.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.sumer.measure.engine.ExclusionModel
import com.sumer.measure.engine.MeasurementMethod
import com.sumer.measure.engine.SidewalkStationModel

/**
 * Offline-first SQLite WAL persistence for field surveying without internet connectivity.
 */
class LocalSurveyStore(context: Context) : SQLiteOpenHelper(context, "sumer_measure_local.db", null, 1) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS stations (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                station_m REAL NOT NULL,
                width_m REAL NOT NULL,
                elevation_m REAL NOT NULL DEFAULT 34.0,
                cross_slope_pct REAL NOT NULL DEFAULT 2.0,
                curve_radius_m REAL,
                method TEXT NOT NULL,
                note TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS exclusions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                label_ar TEXT NOT NULL,
                label_en TEXT NOT NULL,
                area_m2 REAL NOT NULL,
                is_ai_suggested INTEGER NOT NULL DEFAULT 0,
                engineer_approved INTEGER NOT NULL DEFAULT 1
            )
            """.trimIndent()
        )
        seedInitialBenchmark(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    private fun seedInitialBenchmark(db: SQLiteDatabase) {
        val initialStations = listOf(
            SidewalkStationModel(stationM = 0.0, widthM = 1.00, method = MeasurementMethod.MANUAL_TAPE, note = "بداية القياس"),
            SidewalkStationModel(stationM = 5.0, widthM = 1.20, method = MeasurementMethod.MANUAL_TAPE, note = "توسع تدريجي"),
            SidewalkStationModel(stationM = 10.0, widthM = 2.00, method = MeasurementMethod.MANUAL_TAPE, note = "ارتداد بناية"),
            SidewalkStationModel(stationM = 15.0, widthM = 1.50, method = MeasurementMethod.MANUAL_TAPE, note = "تضيق ممر"),
            SidewalkStationModel(stationM = 20.0, widthM = 1.80, method = MeasurementMethod.MANUAL_TAPE, note = "نهاية المقطع التجريبي"),
            SidewalkStationModel(stationM = 32.5, widthM = 1.80, method = MeasurementMethod.MANUAL_TAPE, note = "تباعد حر 12.5 م"),
            SidewalkStationModel(stationM = 48.0, widthM = 2.40, method = MeasurementMethod.MANUAL_TAPE, note = "توسع ساحة محلات"),
            SidewalkStationModel(stationM = 70.0, widthM = 1.60, method = MeasurementMethod.MANUAL_TAPE, note = "تغير حد الرصيف"),
            SidewalkStationModel(stationM = 90.0, widthM = 1.40, method = MeasurementMethod.MANUAL_TAPE, note = "نهاية الشارع")
        )
        for (st in initialStations) {
            val cv = ContentValues().apply {
                put("station_m", st.stationM)
                put("width_m", st.widthM)
                put("elevation_m", st.elevationM)
                put("cross_slope_pct", st.crossSlopePct)
                put("method", st.method.name)
                put("note", st.note)
            }
            db.insert("stations", null, cv)
        }
        val ex1 = ContentValues().apply {
            put("label_ar", "منهول صرف صحي MH-12")
            put("label_en", "Sanitary Manhole MH-12")
            put("area_m2", 0.6362)
            put("is_ai_suggested", 0)
            put("engineer_approved", 1)
        }
        val ex2 = ContentValues().apply {
            put("label_ar", "حوض شجرة #1")
            put("label_en", "Tree Pit #1")
            put("area_m2", 1.8000)
            put("is_ai_suggested", 0)
            put("engineer_approved", 1)
        }
        db.insert("exclusions", null, ex1)
        db.insert("exclusions", null, ex2)
    }

    fun getStations(): List<SidewalkStationModel> {
        val list = mutableListOf<SidewalkStationModel>()
        readableDatabase.rawQuery(
            "SELECT id, station_m, width_m, elevation_m, cross_slope_pct, curve_radius_m, method, note FROM stations ORDER BY station_m ASC, id ASC",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val method = runCatching { MeasurementMethod.valueOf(cursor.getString(6)) }
                    .getOrDefault(MeasurementMethod.MANUAL_TAPE)
                list.add(
                    SidewalkStationModel(
                        id = cursor.getLong(0),
                        stationM = cursor.getDouble(1),
                        widthM = cursor.getDouble(2),
                        elevationM = cursor.getDouble(3),
                        crossSlopePct = cursor.getDouble(4),
                        curveRadiusM = if (cursor.isNull(5)) null else cursor.getDouble(5),
                        method = method,
                        note = cursor.getString(7) ?: ""
                    )
                )
            }
        }
        return list
    }

    fun addStation(station: SidewalkStationModel) {
        val cv = ContentValues().apply {
            put("station_m", station.stationM)
            put("width_m", station.widthM)
            put("elevation_m", station.elevationM)
            put("cross_slope_pct", station.crossSlopePct)
            if (station.curveRadiusM != null) put("curve_radius_m", station.curveRadiusM)
            put("method", station.method.name)
            put("note", station.note)
        }
        writableDatabase.insert("stations", null, cv)
    }

    fun deleteStation(id: Long) {
        writableDatabase.delete("stations", "id = ?", arrayOf(id.toString()))
    }

    fun getExclusions(): List<ExclusionModel> {
        val list = mutableListOf<ExclusionModel>()
        readableDatabase.rawQuery(
            "SELECT id, label_ar, label_en, area_m2, is_ai_suggested, engineer_approved FROM exclusions ORDER BY id ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    ExclusionModel(
                        id = c.getLong(0),
                        labelAr = c.getString(1),
                        labelEn = c.getString(2),
                        areaM2 = c.getDouble(3),
                        isAiSuggested = c.getInt(4) == 1,
                        engineerApproved = c.getInt(5) == 1
                    )
                )
            }
        }
        return list
    }

    fun toggleExclusionApproval(id: Long, approved: Boolean) {
        val cv = ContentValues().apply { put("engineer_approved", if (approved) 1 else 0) }
        writableDatabase.update("exclusions", cv, "id = ?", arrayOf(id.toString()))
    }
}
