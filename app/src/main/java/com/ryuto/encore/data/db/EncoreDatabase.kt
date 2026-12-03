package com.ryuto.encore.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        PlayEntity::class,
        TrackMetaEntity::class,
        ArtistMetaEntity::class,
        InsightCardEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class EncoreDatabase : RoomDatabase() {
    companion object {
        const val NAME = "encore.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE track_meta ADD COLUMN source TEXT")
                db.execSQL("ALTER TABLE artist_meta ADD COLUMN source TEXT")
                db.execSQL(
                    """
                    UPDATE track_meta SET source = CASE
                        WHEN status = 0 THEN 'spotify'
                        WHEN albumImageUrl LIKE '%scdn.co%' THEN 'oembed'
                        WHEN albumImageUrl LIKE '%mzstatic%' THEN 'itunes'
                        ELSE NULL END
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    UPDATE artist_meta SET source = CASE
                        WHEN artistId LIKE 'deezer:%' THEN 'deezer'
                        WHEN artistId LIKE 'none:%' THEN 'none'
                        WHEN artistId LIKE 'nf:%' THEN 'nf'
                        ELSE 'spotify' END
                    """.trimIndent(),
                )
            }
        }

        val MIGRATIONS = arrayOf(MIGRATION_1_2)
    }

    abstract fun playDao(): PlayDao
    abstract fun metadataDao(): MetadataDao
    abstract fun searchDao(): SearchDao
    abstract fun insightDao(): InsightDao
}
