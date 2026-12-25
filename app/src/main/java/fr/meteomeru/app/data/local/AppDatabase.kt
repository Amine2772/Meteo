package fr.meteomeru.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [WeatherCacheEntity::class], version = 2, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun weatherCacheDao(): WeatherCacheDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_weather_cache_cityId` ON `weather_cache` (`cityId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_weather_cache_fetchedAtTimestamp` ON `weather_cache` (`fetchedAtTimestamp`)")
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "meteomeru_database.db"
                )
                    .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
                    .addMigrations(MIGRATION_1_2)
                    .addCallback(object : RoomDatabase.Callback() {
                        override fun onOpen(db: SupportSQLiteDatabase) {
                            super.onOpen(db)
                            fr.meteomeru.app.util.runSuspendQuietly { db.query("PRAGMA synchronous = NORMAL").use { it.moveToFirst() } }
                            fr.meteomeru.app.util.runSuspendQuietly { db.query("PRAGMA temp_store = MEMORY").use { it.moveToFirst() } }
                            fr.meteomeru.app.util.runSuspendQuietly { db.query("PRAGMA cache_size = -2000").use { it.moveToFirst() } }
                        }
                    })
                    .fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
