package com.develop.traiscore.di

import android.content.Context
import androidx.room.Room
import com.develop.traiscore.data.local.AppDatabase
import com.develop.traiscore.data.local.dao.BodyStatsDao
import com.develop.traiscore.data.local.dao.SessionDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton


@Module
@InstallIn(SingletonComponent::class)
class DatabaseModule {
    @Singleton
    @Provides
    fun provideRoomDatabase(@ApplicationContext appContext: Context): AppDatabase {
        return Room.databaseBuilder(
            appContext,
            AppDatabase::class.java,
            "trai_score_database"
        )
            .addMigrations(AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9)  // ← AGREGAR MIGRACIÓN
            .fallbackToDestructiveMigration()
            .build()
    }

    @Singleton
    @Provides
    fun provideRoutineDao(db: AppDatabase) = db.routineDao()

    @Singleton
    @Provides
    fun provideWorkoutDao(db: AppDatabase) = db.workoutDao()

    @Singleton
    @Provides
    fun provideExerciseDao(db: AppDatabase) = db.exerciseDao()

    @Singleton
    @Provides
    fun provideSessionDao(db: AppDatabase): SessionDao = db.sessionDao()

    // ← AGREGAR
    @Singleton
    @Provides
    fun provideBodyStatsDao(db: AppDatabase): BodyStatsDao = db.bodyStatsDao()
}