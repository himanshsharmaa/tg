package com.astr.uncle.core.database

import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import android.content.Context
import com.astr.uncle.core.utils.Constants
import com.astr.uncle.data.local.entities.BufferedFrameEntity
import com.astr.uncle.data.local.entities.EvidenceEntity
import com.astr.uncle.data.local.entities.LogEntryEntity
import net.sqlcipher.database.SQLiteDatabase
import net.sqlcipher.database.SupportFactory

/**
 * Room database encrypted with SQLCipher.
 * Password is derived from Android Keystore — never stored in plaintext.
 *
 * TypeConverters handle enum serialization for Room.
 */
@Database(
    entities = [
        BufferedFrameEntity::class,
        EvidenceEntity::class,
        LogEntryEntity::class,
    ],
    version = Constants.DB_VERSION,
    exportSchema = true,
)
@TypeConverters(AppDatabase.Converters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun bufferedFrameDao(): BufferedFrameDao
    abstract fun evidenceDao(): EvidenceDao
    abstract fun logEntryDao(): LogEntryDao

    // ==================== Type Converters ====================

    class Converters {
        @TypeConverter
        fun fromUploadStatus(value: BufferedFrameEntity.UploadStatus): String = value.name

        @TypeConverter
        fun toUploadStatus(value: String): BufferedFrameEntity.UploadStatus =
            BufferedFrameEntity.UploadStatus.valueOf(value)

        @TypeConverter
        fun fromLogLevel(value: LogEntryEntity.LogLevel): String = value.name

        @TypeConverter
        fun toLogLevel(value: String): LogEntryEntity.LogLevel =
            LogEntryEntity.LogLevel.valueOf(value)
    }

    companion object {
        /**
         * Creates an encrypted Room database using SQLCipher.
         * The passphrase is derived from the Android Keystore key bytes.
         */
        fun create(context: Context, passphraseBytes: ByteArray): AppDatabase {
            val factory = SupportFactory(passphraseBytes)
            return Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                Constants.DB_NAME,
            )
                .openHelperFactory(factory)
                .fallbackToDestructiveMigration() // Acceptable for cache/buffer data
                .build()
        }
    }
}
