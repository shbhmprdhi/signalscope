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
import com.example.core.model.NetworkKind
import com.example.core.model.SavedSpot
import com.example.core.model.ScanSessionMeta
import com.example.core.model.VoxelBin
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

@Entity(tableName = "scan_voxels")
data class ScanVoxelEntity(
  @PrimaryKey val voxelKey: Int,
  val azBin: Int,
  val elBin: Int,
  val centerAzimuthDeg: Float,
  val centerElevationDeg: Float,
  val bestScore: Float,
  val avgScore: Float,
  val bestRsrpDbm: Int?,
  val bestSinrDb: Int?,
  val bestRsrqDb: Int?,
  val bestRollDeg: Float,
  val bandLabel: String,
  val pci: Int?,
  val networkKindName: String,
  val sampleCount: Int,
  val lastUpdatedMs: Long,
) {
  fun toDomain(): VoxelBin = VoxelBin(
    azBin = azBin,
    elBin = elBin,
    centerAzimuthDeg = centerAzimuthDeg,
    centerElevationDeg = centerElevationDeg,
    bestScore = bestScore,
    avgScore = avgScore,
    bestRsrpDbm = bestRsrpDbm,
    bestSinrDb = bestSinrDb,
    bestRsrqDb = bestRsrqDb,
    bestRollDeg = bestRollDeg,
    bandLabel = bandLabel,
    pci = pci,
    networkKind = runCatching { NetworkKind.valueOf(networkKindName) }.getOrDefault(NetworkKind.NONE),
    sampleCount = sampleCount,
    lastUpdatedMs = lastUpdatedMs,
  )

  companion object {
    fun fromDomain(voxel: VoxelBin): ScanVoxelEntity = ScanVoxelEntity(
      voxelKey = voxel.key,
      azBin = voxel.azBin,
      elBin = voxel.elBin,
      centerAzimuthDeg = voxel.centerAzimuthDeg,
      centerElevationDeg = voxel.centerElevationDeg,
      bestScore = voxel.bestScore,
      avgScore = voxel.avgScore,
      bestRsrpDbm = voxel.bestRsrpDbm,
      bestSinrDb = voxel.bestSinrDb,
      bestRsrqDb = voxel.bestRsrqDb,
      bestRollDeg = voxel.bestRollDeg,
      bandLabel = voxel.bandLabel,
      pci = voxel.pci,
      networkKindName = voxel.networkKind.name,
      sampleCount = voxel.sampleCount,
      lastUpdatedMs = voxel.lastUpdatedMs,
    )
  }
}

@Entity(tableName = "scan_meta")
data class ScanMetaEntity(
  @PrimaryKey val id: Int = 1,
  val lastCellId: Long?,
  val lastTac: Int?,
  val lastPci: Int?,
  val lastOperator: String,
  val lastUpdatedMs: Long,
) {
  fun toDomain(): ScanSessionMeta = ScanSessionMeta(
    lastCellId = lastCellId,
    lastTac = lastTac,
    lastPci = lastPci,
    lastOperator = lastOperator,
    lastUpdatedMs = lastUpdatedMs,
  )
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

@Dao
interface ScanCacheDao {
  @Query("SELECT * FROM scan_voxels")
  suspend fun getAllVoxels(): List<ScanVoxelEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertVoxels(voxels: List<ScanVoxelEntity>)

  @Query("DELETE FROM scan_voxels")
  suspend fun clearVoxels()

  @Query("SELECT * FROM scan_meta WHERE id = 1 LIMIT 1")
  suspend fun getMeta(): ScanMetaEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun saveMeta(meta: ScanMetaEntity)

  @Query("DELETE FROM scan_meta")
  suspend fun clearMeta()
}

@Database(
  entities = [SavedSpotEntity::class, ScanVoxelEntity::class, ScanMetaEntity::class],
  version = 2,
  exportSchema = false,
)
abstract class SinfigDatabase : RoomDatabase() {
  abstract fun savedSpotDao(): SavedSpotDao
  abstract fun scanCacheDao(): ScanCacheDao

  companion object {
    @Volatile
    private var instance: SinfigDatabase? = null

    fun getInstance(context: Context): SinfigDatabase =
      instance ?: synchronized(this) {
        instance ?: Room.databaseBuilder(
          context.applicationContext,
          SinfigDatabase::class.java,
          "sinfig_spots.db",
        )
          .fallbackToDestructiveMigration(dropAllTables = true)
          .build()
          .also { instance = it }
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

class ScanCacheRepository(private val dao: ScanCacheDao) {
  suspend fun loadVoxels(): Map<Int, VoxelBin> =
    dao.getAllVoxels().associate { entity -> entity.voxelKey to entity.toDomain() }

  suspend fun loadMeta(): ScanSessionMeta? = dao.getMeta()?.toDomain()

  suspend fun saveSnapshot(voxels: Collection<VoxelBin>, meta: ScanSessionMeta) {
    if (voxels.isNotEmpty()) {
      dao.upsertVoxels(voxels.map { ScanVoxelEntity.fromDomain(it) })
    }
    dao.saveMeta(
      ScanMetaEntity(
        id = 1,
        lastCellId = meta.lastCellId,
        lastTac = meta.lastTac,
        lastPci = meta.lastPci,
        lastOperator = meta.lastOperator,
        lastUpdatedMs = meta.lastUpdatedMs,
      ),
    )
  }

  suspend fun clearAll() {
    dao.clearVoxels()
    dao.clearMeta()
  }
}
