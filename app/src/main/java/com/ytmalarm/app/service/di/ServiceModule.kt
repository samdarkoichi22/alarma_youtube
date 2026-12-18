package com.ytmalarm.app.service.di

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import com.ytmalarm.app.service.AlarmStreamPlayer
import com.ytmalarm.app.service.AndroidFallbackAudioController
import com.ytmalarm.app.service.ElapsedRealtimeClock
import com.ytmalarm.app.service.ExoPlayerAlarmStreamPlayer
import com.ytmalarm.app.service.FallbackAudioController
import com.ytmalarm.app.service.SystemElapsedRealtimeClock
import com.ytmalarm.app.service.TrackShuffler
import com.ytmalarm.app.ui.settings.AlarmPermissionsChecker
import com.ytmalarm.app.ui.settings.AndroidAlarmPermissionsChecker
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class ServiceModule {

    @Binds
    @Singleton
    abstract fun bindFallbackAudioController(
        impl: AndroidFallbackAudioController,
    ): FallbackAudioController

    @Binds
    abstract fun bindAlarmStreamPlayer(
        impl: ExoPlayerAlarmStreamPlayer,
    ): AlarmStreamPlayer

    @Binds
    @Singleton
    abstract fun bindElapsedRealtimeClock(
        impl: SystemElapsedRealtimeClock,
    ): ElapsedRealtimeClock

    @Binds
    @Singleton
    abstract fun bindAlarmPermissionsChecker(
        impl: AndroidAlarmPermissionsChecker,
    ): AlarmPermissionsChecker

    companion object {
        @Provides
        @Singleton
        fun provideTrackShuffler(): TrackShuffler = TrackShuffler { tracks -> tracks.shuffled() }

        @Provides
        @Singleton
        @IoDispatcher
        fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO

        @Provides
        @Singleton
        @MainDispatcher
        fun provideMainDispatcher(): CoroutineDispatcher = Dispatchers.Main.immediate

        @Provides
        @Singleton
        fun provideNotificationManager(
            @ApplicationContext context: Context,
        ): NotificationManager = requireNotNull(
            context.getSystemService(NotificationManager::class.java),
        ) { "NotificationManager system service unavailable" }

        @Provides
        @Singleton
        fun provideAudioManager(
            @ApplicationContext context: Context,
        ): AudioManager = requireNotNull(
            context.getSystemService(AudioManager::class.java),
        ) { "AudioManager system service unavailable" }
    }
}
