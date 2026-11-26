package io.github.autoclicker

import android.app.Application
import androidx.room.*
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Application.settings by preferencesDataStore("settings")
class ClickerApp : Application() {
    val db by lazy { Room.databaseBuilder(this, ClickDatabase::class.java, "clicker.db").build() }
    val settings by lazy { AppSettings(this) }
}
data class OverlayConfig(val interval: Long = 500, val duration: Long = 60, val repeats: Int = 0, val showAdd: Boolean = true, val showRemove: Boolean = true)
class AppSettings(private val app: Application) {
    private val key = intPreferencesKey("last_plan")
    private val interval = longPreferencesKey("overlay_interval")
    private val duration = longPreferencesKey("overlay_duration")
    private val repeats = intPreferencesKey("overlay_repeats")
    private val showAdd = booleanPreferencesKey("overlay_show_add")
    private val showRemove = booleanPreferencesKey("overlay_show_remove")
    val overlay: Flow<OverlayConfig> = app.settings.data.map { p -> OverlayConfig(p[interval] ?: 500, p[duration] ?: 60, p[repeats] ?: 0, p[showAdd] ?: true, p[showRemove] ?: true) }
    suspend fun saveOverlay(c: OverlayConfig) { app.settings.edit { p -> p[interval] = c.interval; p[duration] = c.duration; p[repeats] = c.repeats; p[showAdd] = c.showAdd; p[showRemove] = c.showRemove } }
    val lastPlan: Flow<Preferences> get() = app.settings.data
    suspend fun setLastPlan(id: Int) { app.settings.edit { it[key] = id } }
    fun getLastPlan(p: Preferences): Int = p[key] ?: 0
}
@Entity data class Plan(@PrimaryKey(autoGenerate = true) val id: Int = 0, val name: String, val repeats: Int = 1)
@Entity(foreignKeys = [ForeignKey(entity = Plan::class, parentColumns = ["id"], childColumns = ["planId"], onDelete = ForeignKey.CASCADE)], indices = [Index("planId")])
data class Step(@PrimaryKey(autoGenerate = true) val id: Int = 0, val planId: Int, val position: Int, val kind: String, val x: Int = 0, val y: Int = 0, val endX: Int = 0, val endY: Int = 0, val duration: Long = 100, val wait: Long = 500)
@Dao interface ClickDao {
    @Query("SELECT * FROM `Plan` ORDER BY id DESC") fun plans(): Flow<List<Plan>>
    @Query("SELECT * FROM `Plan` WHERE name = :name ORDER BY id LIMIT 1") suspend fun planByName(name: String): Plan?
    @Query("SELECT * FROM `Plan` WHERE id = :id") suspend fun plan(id: Int): Plan?
    @Query("SELECT * FROM Step WHERE planId = :id ORDER BY position, id") fun steps(id: Int): Flow<List<Step>>
    @Query("SELECT * FROM Step WHERE planId = :id ORDER BY position, id") suspend fun stepsOnce(id: Int): List<Step>
    @Insert suspend fun addPlan(plan: Plan): Long
    @Update suspend fun updatePlan(plan: Plan)
    @Delete suspend fun deletePlan(plan: Plan)
    @Insert suspend fun addStep(step: Step)
    @Update suspend fun updateStep(step: Step)
    @Delete suspend fun deleteStep(step: Step)
}
@Database(entities = [Plan::class, Step::class], version = 1, exportSchema = false)
abstract class ClickDatabase : RoomDatabase() { abstract fun dao(): ClickDao }
