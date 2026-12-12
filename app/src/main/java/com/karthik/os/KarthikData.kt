package com.karthik.os

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase

enum class KarthikKind { APP, FOLDER }

enum class KarthikCategory(val title: String) {
    Social("Social"),
    Productivity("Productivity"),
    Games("Games"),
    Utilities("Utilities"),
    Other("Other")
}

/** One tile on the home screen or dock. Folders carry their children. */
data class KarthikEntry(
    val id: Long,
    val kind: KarthikKind,
    val cmp: String,
    val title: String,
    val children: List<KarthikEntry> = emptyList()
)

data class KarthikAppInfo(
    val cmp: String,
    val pkg: String,
    val label: String,
    val category: KarthikCategory,
    val isSystem: Boolean
)

@Entity(tableName = "karthik_rows")
data class KarthikRow(
    @PrimaryKey val id: Long,
    val kind: String,
    val cmp: String,
    val title: String,
    val container: String,
    val parentId: Long,
    val sortIndex: Int
)

@Dao
interface KarthikDao {
    @Query("SELECT * FROM karthik_rows ORDER BY sortIndex ASC")
    suspend fun allRows(): List<KarthikRow>

    @Query("DELETE FROM karthik_rows")
    suspend fun clearRows()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRows(rows: List<KarthikRow>)
}

@Database(entities = [KarthikRow::class], version = 1, exportSchema = false)
abstract class KarthikDatabase : RoomDatabase() {
    abstract fun dao(): KarthikDao

    companion object {
        @Volatile
        private var instance: KarthikDatabase? = null

        fun obtain(context: Context): KarthikDatabase {
            val existing = instance
            if (existing != null) return existing
            return synchronized(this) {
                val again = instance
                if (again != null) {
                    again
                } else {
                    val created = Room.databaseBuilder(
                        context.applicationContext,
                        KarthikDatabase::class.java,
                        "karthik_os.db"
                    ).fallbackToDestructiveMigration().build()
                    instance = created
                    created
                }
            }
        }
    }
}

/** Settings kept in SharedPreferences, exposed as Compose state. */
class KarthikPrefs(context: Context) {
    private val sp = context.getSharedPreferences("karthik_prefs", Context.MODE_PRIVATE)

    var iconScale by mutableFloatStateOf(sp.getFloat("iconScale", 1f))
        private set
    var columns by mutableIntStateOf(sp.getInt("columns", 4))
        private set
    var rows by mutableIntStateOf(sp.getInt("rows", 6))
        private set
    var themeMode by mutableIntStateOf(sp.getInt("themeMode", 0))
        private set
    var parallax by mutableStateOf(sp.getBoolean("parallax", true))
        private set
    var hidden by mutableStateOf<Set<String>>(sp.getStringSet("hidden", emptySet())?.toSet() ?: emptySet())
        private set
    var removed by mutableStateOf<Set<String>>(sp.getStringSet("removed", emptySet())?.toSet() ?: emptySet())
        private set

    fun changeIconScale(v: Float) {
        iconScale = v
        sp.edit().putFloat("iconScale", v).apply()
    }

    fun changeGrid(c: Int, r: Int) {
        columns = c
        rows = r
        sp.edit().putInt("columns", c).putInt("rows", r).apply()
    }

    fun changeThemeMode(mode: Int) {
        themeMode = mode
        sp.edit().putInt("themeMode", mode).apply()
    }

    fun changeParallax(on: Boolean) {
        parallax = on
        sp.edit().putBoolean("parallax", on).apply()
    }

    fun toggleHidden(cmp: String) {
        val next = if (cmp in hidden) hidden - cmp else hidden + cmp
        hidden = next
        sp.edit().putStringSet("hidden", next).apply()
    }

    fun markRemoved(cmp: String, isRemoved: Boolean) {
        val next = if (isRemoved) removed + cmp else removed - cmp
        removed = next
        sp.edit().putStringSet("removed", next).apply()
    }

    fun clearRemoved() {
        removed = emptySet()
        sp.edit().putStringSet("removed", emptySet()).apply()
    }
}
