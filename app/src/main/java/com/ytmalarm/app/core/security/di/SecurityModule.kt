package com.ytmalarm.app.core.security.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.google.crypto.tink.Aead
import com.ytmalarm.app.core.security.EncryptedSessionStore
import com.ytmalarm.app.core.security.KeystoreAead
import com.ytmalarm.app.core.security.LazyAead
import com.ytmalarm.app.core.security.SessionDataStore
import com.ytmalarm.app.core.security.SessionStore
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class SecurityModule {

    @Binds
    @Singleton
    abstract fun bindSessionStore(impl: EncryptedSessionStore): SessionStore

    companion object {
        private const val SESSION_DATASTORE_NAME = "ytm_session"

        @Provides
        @Singleton
        @SessionDataStore
        fun provideSessionDataStore(
            @ApplicationContext context: Context,
        ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            produceFile = { context.preferencesDataStoreFile(SESSION_DATASTORE_NAME) },
        )

        @Provides
        @Singleton
        fun provideSessionAead(
            @ApplicationContext context: Context,
        ): Aead = LazyAead { KeystoreAead.create(context) }
    }
}
