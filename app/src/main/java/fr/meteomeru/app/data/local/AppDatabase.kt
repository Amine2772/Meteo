package fr.meteomeru.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [WeatherCacheEntity::class], version = 3, exportSchema = true)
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

        internal val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `weather_cache` ADD COLUMN `officialVigilanceJson` TEXT")
                db.execSQL("ALTER TABLE `weather_cache` ADD COLUMN `officialVigilanceTimestampMs` INTEGER NOT NULL DEFAULT 0")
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
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .addCallback(object : RoomDatabase.Callback() {
                        override fun onOpen(db: SupportSQLiteDatabase) {
                            super.onOpen(db)
                            fr.meteomeru.app.util.runSuspendQuietly { db.query("PRAGMA busy_timeout = 5000").use { it.moveToFirst() } }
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
