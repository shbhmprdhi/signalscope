package com.example.data.local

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
import com.example.core.model.SavedSpot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Entity(tableName = "saved_spots")
data class SavedSpotEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val name: String,
  val azimuthDeg: Float,
  val pitchDeg: Float,
  val rollDeg: Float,
  val rsrpDbm: Int?,
  val sinrDb: Int?,
  val rsrqDb: Int?,
  val qualityScore: Float,
  val bandLabel: String,
  val networkKindLabel: String,
  val operatorName: String,
  val pci: Int?,
  val note: String,
  val createdAtMs: Long,
) {
  fun toDomain(): SavedSpot = SavedSpot(
    id = id,
    name = name,
    azimuthDeg = azimuthDeg,
    pitchDeg = pitchDeg,
    rollDeg = rollDeg,
    rsrpDbm = rsrpDbm,
    sinrDb = sinrDb,
    rsrqDb = rsrqDb,
    qualityScore = qualityScore,
    bandLabel = bandLabel,
    networkKindLabel = networkKindLabel,
    operatorName = operatorName,
    pci = pci,
    note = note,
    createdAtMs = createdAtMs,
  )

  companion object {
    fun fromDomain(spot: SavedSpot): SavedSpotEntity = SavedSpotEntity(
      id = spot.id,
      name = spot.name,
      azimuthDeg = spot.azimuthDeg,
      pitchDeg = spot.pitchDeg,
      rollDeg = spot.rollDeg,
      rsrpDbm = spot.rsrpDbm,
      sinrDb = spot.sinrDb,
      rsrqDb = spot.rsrqDb,
      qualityScore = spot.qualityScore,
      bandLabel = spot.bandLabel,
      networkKindLabel = spot.networkKindLabel,
      operatorName = spot.operatorName,
      pci = spot.pci,
      note = spot.note,
      createdAtMs = spot.createdAtMs,
    )
  }
}

@Dao
interface SavedSpotDao {
  @Query("SELECT * FROM saved_spots ORDER BY qualityScore DESC, createdAtMs DESC")
  fun observeAll(): Flow<List<SavedSpotEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(entity: SavedSpotEntity): Long

  @Query("DELETE FROM saved_spots WHERE id = :id")
  suspend fun deleteById(id: Long)

  @Query("UPDATE saved_spots SET name = :name, note = :note WHERE id = :id")
  suspend fun updateNameAndNote(id: Long, name: String, note: String)
}

@Database(entities = [SavedSpotEntity::class], version = 1, exportSchema = false)
abstract class SinfigDatabase : RoomDatabase() {
  abstract fun savedSpotDao(): SavedSpotDao

  companion object {
    @Volatile
    private var instance: SinfigDatabase? = null

    fun getInstance(context: Context): SinfigDatabase =
      instance ?: synchronized(this) {
        instance ?: Room.databaseBuilder(
          context.applicationContext,
          SinfigDatabase::class.java,
          "sinfig_spots.db",
        ).build().also { instance = it }
      }
  }
}

class SpotRepository(private val dao: SavedSpotDao) {
  val spots: Flow<List<SavedSpot>> =
    dao.observeAll().map { entities -> entities.map { it.toDomain() } }

  suspend fun saveSpot(spot: SavedSpot): Long = dao.insert(SavedSpotEntity.fromDomain(spot))

  suspend fun deleteSpot(id: Long) = dao.deleteById(id)

  suspend fun updateSpot(id: Long, name: String, note: String) =
    dao.updateNameAndNote(id, name, note)
}
