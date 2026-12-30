package pk.org.x.stickerport.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import pk.org.x.stickerport.data.local.dao.StickerDao
import pk.org.x.stickerport.data.local.dao.StickerEditDao
import pk.org.x.stickerport.data.local.entity.StickerEntity
import pk.org.x.stickerport.data.local.entity.StickerPackEntity

@Database(entities = [StickerPackEntity::class, StickerEntity::class], version = 6, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun stickerDao(): StickerDao
    abstract fun stickerEditDao(): StickerEditDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE stickers ADD COLUMN isSelected INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE stickers ADD COLUMN isAnimated INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sticker_packs ADD COLUMN parentPackId TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE sticker_packs ADD COLUMN isExported INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE stickers ADD COLUMN exportPackId TEXT DEFAULT NULL")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_stickers_exportPackId ON stickers(exportPackId)")
            }
        }

        /** Stickers get a place in their pack so packs can be reordered; today's order is kept. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE stickers ADD COLUMN position INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE stickers SET position = id")
            }
        }

        /** Deleted packs wait in a bin, so a wrong tap can be undone. */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sticker_packs ADD COLUMN deletedAt INTEGER DEFAULT NULL")
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "stickerport_database"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
