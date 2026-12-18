package com.ytmalarm.app.data.alarm.di

import android.app.AlarmManager
import android.content.Context
import com.ytmalarm.app.data.alarm.AlarmRepository
import com.ytmalarm.app.data.alarm.DefaultAlarmRepository
import com.ytmalarm.app.service.AlarmScheduler
import com.ytmalarm.app.service.AndroidAlarmScheduler
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.Clock
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AlarmModule {

    @Binds
    @Singleton
    abstract fun bindAlarmScheduler(impl: AndroidAlarmScheduler): AlarmScheduler

    @Binds
    @Singleton
    abstract fun bindAlarmRepository(impl: DefaultAlarmRepository): AlarmRepository

    companion object {
        @Provides
        @Singleton
        fun provideClock(): Clock = Clock.systemDefaultZone()

        @Provides
        @Singleton
        fun provideAlarmManager(
            @ApplicationContext context: Context,
        ): AlarmManager = context.getSystemService(AlarmManager::class.java)
    }
}
