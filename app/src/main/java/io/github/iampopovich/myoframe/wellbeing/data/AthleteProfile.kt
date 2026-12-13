package io.github.iampopovich.myoframe.wellbeing.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The athlete profile the user types in (v6): goals, injuries/limitations, preferences, equipment and free
 * text. One row (id = 1). Sent to the assistant as entered, never interpreted by the app.
 */
@Entity(tableName = "athlete_profile")
data class AthleteProfileEntity(
    @PrimaryKey val id: Int = 1,
    val goals: String = "",
    val injuries: String = "",
    val preferences: String = "",
    val equipment: String = "",
    val notes: String = "",
    val updatedAt: Long = 0,
) {
    fun isEmpty(): Boolean = listOf(goals, injuries, preferences, equipment, notes).all { it.isBlank() }
}

@Dao
interface ProfileDao {
    @Query("SELECT * FROM athlete_profile WHERE id = 1") fun profile(): Flow<AthleteProfileEntity?>
    @Query("SELECT * FROM athlete_profile WHERE id = 1") suspend fun profileOnce(): AthleteProfileEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(p: AthleteProfileEntity)
}

@Singleton
class ProfileRepository @Inject constructor(private val dao: ProfileDao) {
    val profile: Flow<AthleteProfileEntity?> = dao.profile()
    suspend fun get(): AthleteProfileEntity = dao.profileOnce() ?: AthleteProfileEntity()
    suspend fun save(p: AthleteProfileEntity) = dao.put(p.copy(id = 1, updatedAt = System.currentTimeMillis()))
}
