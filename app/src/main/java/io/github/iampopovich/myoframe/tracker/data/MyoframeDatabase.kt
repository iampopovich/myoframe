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
import javax.inject.Singleton

@Database(
    entities = [
        RoutineEntity::class, RoutineSlotEntity::class, WeekPlanEntity::class,
        SessionEntity::class, SetEntity::class, BodyWeightEntity::class, MediaEntity::class,
        PoseTrackEntity::class,
    ],
    version = 3,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)],
)
abstract class MyoframeDatabase : RoomDatabase() {
    abstract fun tracker(): TrackerDao
    abstract fun pose(): PoseDao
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
}
