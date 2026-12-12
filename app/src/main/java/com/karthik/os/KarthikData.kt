package com.karthik.os

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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

object KarthikDefaults {
    val all: Map<String, Float> = mapOf(
        "iconScale" to 1f, "columns" to 4f, "rows" to 6f, "themeMode" to 0f,
        "parallax" to 1f, "parallaxStrength" to 1f, "depth" to 1f,
        "glassBlur" to 3f, "glassTint" to 0.5f, "glassFrost" to 0.5f, "glassSat" to 1.4f,
        "glassHighlight" to 1f, "glassBorder" to 1f, "glassRefract" to 0.6f, "glassShadow" to 1f,
        "glassRadius" to 1f,
        "animSpeed" to 1f, "bounce" to 1f, "squish" to 1f, "tilt" to 1f, "wave" to 1f, "pageTilt" to 1f,
        "jiggle" to 1f, "haptics" to 1f, "launchAnim" to 1f, "appear" to 1f,
        "labels" to 1f, "labelSize" to 11f, "showDock" to 1f, "showDots" to 1f, "lockLayout" to 0f,
        "iconShape" to 1f, "wallDim" to 0.12f, "overlayBlur" to 1f, "accent" to 0f,
        "swipeDown" to 0f, "swipeUpDock" to 1f, "badgeStyle" to 0f, "resetRequested" to 0f
    )
    val settingKeys: Set<String> = all.keys - "resetRequested"
}

/** Every setting lives here as a float (booleans are 0/1) so one generic UI can drive them all. */
class KarthikPrefs(context: Context) {
    private val sp = context.getSharedPreferences("karthik_prefs_v2", Context.MODE_PRIVATE)
    private val nums = mutableStateMapOf<String, Float>()
    private val dirty = HashSet<String>()
    private val handler = Handler(Looper.getMainLooper())
    private val flusher = Runnable { flush() }

    var hidden by mutableStateOf<Set<String>>(emptySet())
        private set
    var removed by mutableStateOf<Set<String>>(emptySet())
        private set

    init {
        reload()
    }

    fun reload() {
        for ((k, d) in KarthikDefaults.all) nums[k] = sp.getFloat(k, d)
        hidden = sp.getStringSet("hidden", emptySet())?.toSet() ?: emptySet()
        removed = sp.getStringSet("removed", emptySet())?.toSet() ?: emptySet()
    }

    fun num(key: String): Float = nums[key] ?: KarthikDefaults.all[key] ?: 0f

    fun on(key: String): Boolean = num(key) >= 0.5f

    fun put(key: String, value: Float) {
        nums[key] = value
        dirty.add(key)
        handler.removeCallbacks(flusher)
        handler.postDelayed(flusher, 200L)
    }

    fun putBool(key: String, enabled: Boolean) {
        put(key, if (enabled) 1f else 0f)
    }

    fun flush() {
        handler.removeCallbacks(flusher)
        if (dirty.isEmpty()) return
        val e = sp.edit()
        for (k in dirty) e.putFloat(k, num(k))
        e.apply()
        dirty.clear()
    }

    fun resetSettings() {
        for (k in KarthikDefaults.settingKeys) put(k, KarthikDefaults.all[k] ?: 0f)
        flush()
    }

    val iconScale: Float get() = num("iconScale")
    val columns: Int get() = num("columns").toInt()
    val rows: Int get() = num("rows").toInt()
    val themeMode: Int get() = num("themeMode").toInt()
    val parallax: Boolean get() = on("parallax")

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
