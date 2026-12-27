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
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "api_cache")
data class ApiCacheEntity(
    @PrimaryKey val cacheKey: String,
    val source: String,
    val endpoint: String,
    val payload: String,
    val updatedAtMs: Long,
    val expiresAtMs: Long
)

@Entity(tableName = "catalog_items")
data class LocalCatalogEntity(
    @PrimaryKey val mediaKey: String,
    val mediaId: Int,
    val mediaType: String,
    val title: String,
    val originalTitle: String,
    val posterPath: String?,
    val backdropPath: String?,
    val voteAverage: Double,
    val voteCount: Int,
    val releaseDate: String,
    val overview: String,
    val originalLanguage: String,
    val popularity: Double,
    val searchableText: String,
    val updatedAtMs: Long
)

@Dao
interface ApiCacheDao {
    @Query("SELECT * FROM api_cache WHERE cacheKey = :cacheKey LIMIT 1")
    suspend fun getByKey(cacheKey: String): ApiCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: ApiCacheEntity)

    @Query("SELECT COUNT(*) FROM api_cache")
    fun observeCount(): Flow<Int>

    @Query("SELECT MAX(updatedAtMs) FROM api_cache")
    fun observeLatestUpdatedAt(): Flow<Long?>

    @Query("SELECT COUNT(*) FROM api_cache")
    suspend fun getCount(): Int

    @Query("DELETE FROM api_cache")
    suspend fun clearAll(): Int
}

@Dao
interface LocalCatalogDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<LocalCatalogEntity>)

    @Query("SELECT * FROM catalog_items WHERE mediaKey = :mediaKey LIMIT 1")
    suspend fun getByKey(mediaKey: String): LocalCatalogEntity?

    @Query(
        "SELECT * FROM catalog_items WHERE searchableText LIKE '%' || :token || '%' " +
            "ORDER BY popularity DESC LIMIT :limit"
    )
    suspend fun searchByToken(token: String, limit: Int = 40): List<LocalCatalogEntity>

    @Query("SELECT COUNT(*) FROM catalog_items")
    fun observeCount(): Flow<Int>

    @Query("DELETE FROM catalog_items")
    suspend fun clearAll(): Int
}

@Database(
    entities = [ApiCacheEntity::class, LocalCatalogEntity::class],
    version = 2,
    exportSchema = false
)
abstract class LocalApiCacheDatabase : RoomDatabase() {
    abstract fun apiCacheDao(): ApiCacheDao
    abstract fun localCatalogDao(): LocalCatalogDao

    companion object {
        @Volatile
        private var INSTANCE: LocalApiCacheDatabase? = null

        fun getInstance(context: Context): LocalApiCacheDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    LocalApiCacheDatabase::class.java,
                    "algdead_local_cache.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
