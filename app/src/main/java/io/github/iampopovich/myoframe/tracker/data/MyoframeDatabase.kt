package io.github.iampopovich.myoframe.tracker.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.iampopovich.myoframe.wellbeing.data.AthleteProfileEntity
import io.github.iampopovich.myoframe.wellbeing.data.LlmReportEntity
import io.github.iampopovich.myoframe.wellbeing.data.MoodEntryEntity
import io.github.iampopovich.myoframe.wellbeing.data.ProfileDao
import io.github.iampopovich.myoframe.wellbeing.data.ReactionTestEntity
import io.github.iampopovich.myoframe.wellbeing.data.WellbeingCheckEntity
import io.github.iampopovich.myoframe.wellbeing.data.WellbeingDao
import javax.inject.Singleton

@Database(
    entities = [
        RoutineEntity::class, RoutineSlotEntity::class, WeekPlanEntity::class,
        SessionEntity::class, SetEntity::class, BodyWeightEntity::class, MediaEntity::class,
        PoseTrackEntity::class,
        MoodEntryEntity::class, WellbeingCheckEntity::class, ReactionTestEntity::class, LlmReportEntity::class,
        AthleteProfileEntity::class,
    ],
    version = 6,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4),
        // v5: pose_track.displayName / durationMs / repSpec (nullable, old rows keep null).
        AutoMigration(from = 4, to = 5),
        // v6: athlete_profile (new table; assistant memory and summaries live in aikit's files, not here).
        AutoMigration(from = 5, to = 6),
    ],
)
abstract class MyoframeDatabase : RoomDatabase() {
    abstract fun tracker(): TrackerDao
    abstract fun pose(): PoseDao
    abstract fun wellbeing(): WellbeingDao
    abstract fun profile(): ProfileDao
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): MyoframeDatabase =
        Room.databaseBuilder(context, MyoframeDatabase::class.java, "myoframe.db").build()

    @Provides
    fun trackerDao(db: MyoframeDatabase): TrackerDao = db.tracker()

    @Provides
    fun poseDao(db: MyoframeDatabase): PoseDao = db.pose()

    @Provides
    fun wellbeingDao(db: MyoframeDatabase): WellbeingDao = db.wellbeing()

    @Provides
    fun profileDao(db: MyoframeDatabase): ProfileDao = db.profile()
}
