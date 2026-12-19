package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@Entity(tableName = "app_state_snapshot")
data class StateSnapshotEntity(
    @PrimaryKey val id: Int = 1,
    val json: String,
    val updatedAt: Long = System.currentTimeMillis(),
)

@Dao
interface StockPulseDao {
    @Query("SELECT * FROM app_state_snapshot WHERE id = 1 LIMIT 1")
    fun observeSnapshot(): Flow<StateSnapshotEntity?>

    @Query("SELECT * FROM app_state_snapshot WHERE id = 1 LIMIT 1")
    suspend fun getSnapshot(): StateSnapshotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSnapshot(entity: StateSnapshotEntity)
}

@Database(entities = [StateSnapshotEntity::class], version = 1, exportSchema = false)
abstract class StockPulseDatabase : RoomDatabase() {
    abstract fun stockPulseDao(): StockPulseDao

    companion object {
        @Volatile
        private var INSTANCE: StockPulseDatabase? = null

        fun getInstance(context: Context): StockPulseDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    StockPulseDatabase::class.java,
                    "stockpulse_ng.db",
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

class StockPulseRepository(private val dao: StockPulseDao) {
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()
    private val adapter = moshi.adapter(AppState::class.java)

    val stateFlow: Flow<AppState> = dao.observeSnapshot().map { entity ->
        if (entity == null) AppState()
        else decodeOrDefault(entity.json)
    }

    suspend fun loadOnce(): AppState = withContext(Dispatchers.IO) {
        val snapshot = dao.getSnapshot()
        if (snapshot == null) AppState() else decodeOrDefault(snapshot.json)
    }

    suspend fun save(state: AppState) = withContext(Dispatchers.IO) {
        val json = adapter.toJson(state)
        dao.saveSnapshot(StateSnapshotEntity(id = 1, json = json, updatedAt = System.currentTimeMillis()))
    }

    fun exportJson(state: AppState): String {
        return adapter.indent("  ").toJson(state)
    }

    fun parseJsonBackup(rawJson: String): AppState? {
        return runCatching { adapter.fromJson(rawJson) }.getOrNull()
    }

    private fun decodeOrDefault(json: String): AppState {
        return runCatching { adapter.fromJson(json) ?: AppState() }.getOrElse { AppState() }
    }
}
