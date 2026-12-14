package com.framed.clone.data
import androidx.room.*
@Entity(tableName = "frames")
data class FrameEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val path: String)
@Dao interface FrameDao {
    @Insert suspend fun insert(f: FrameEntity)
    @Query("SELECT * FROM frames") suspend fun all(): List<FrameEntity>
}
@Database(entities = [FrameEntity::class], version = 1)
abstract class AppDatabase : RoomDatabase() { abstract fun dao(): FrameDao }
