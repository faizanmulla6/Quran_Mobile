package com.quransync.core.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query

@Entity(tableName = "surahs")
data class SurahEntity(
    @PrimaryKey val number: Int,
    val nameArabic: String,
    val nameEnglish: String,
    val translatedName: String,
    val ayahCount: Int,
    val revelationPlace: String
)

@Entity(tableName = "ayahs", primaryKeys = ["surah", "number"])
data class AyahEntity(
    val surah: Int,
    val number: Int,
    val arabic: String,
    val translation: String
)

@Entity(tableName = "bookmarks", primaryKeys = ["surah", "ayah"])
data class BookmarkEntity(
    val surah: Int,
    val ayah: Int,
    val createdAt: Long
)

@Entity(tableName = "history")
data class HistoryEntity(
    @PrimaryKey val id: Int = 1,
    val surah: Int,
    val ayah: Int,
    val positionMs: Long,
    val moshafId: Int,
    val updatedAt: Long
)

@Dao
interface QuranDao {
    @Query("SELECT * FROM surahs ORDER BY number")
    suspend fun surahs(): List<SurahEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSurahs(items: List<SurahEntity>)

    @Query("SELECT * FROM ayahs WHERE surah = :surah ORDER BY number")
    suspend fun ayahs(surah: Int): List<AyahEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAyahs(items: List<AyahEntity>)
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    suspend fun all(): List<BookmarkEntity>

    @Query("SELECT * FROM bookmarks WHERE surah = :surah")
    suspend fun forSurah(surah: Int): List<BookmarkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE surah = :surah AND ayah = :ayah")
    suspend fun delete(surah: Int, ayah: Int)
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history WHERE id = 1")
    suspend fun last(): HistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(item: HistoryEntity)
}
