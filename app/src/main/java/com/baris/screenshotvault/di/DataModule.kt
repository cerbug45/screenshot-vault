package com.baris.screenshotvault.di

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.baris.screenshotvault.core.database.MIGRATION_1_2
import com.baris.screenshotvault.core.database.ScreenshotDao
import com.baris.screenshotvault.core.database.VaultDatabase
import com.baris.screenshotvault.data.image.AndroidImageStore
import com.baris.screenshotvault.data.image.ImageStore
import com.baris.screenshotvault.data.importing.ImportJournal
import com.baris.screenshotvault.data.importing.PreferencesImportJournal
import com.baris.screenshotvault.data.repository.DefaultScreenshotRepository
import com.baris.screenshotvault.data.repository.RoomLibraryRepository
import com.baris.screenshotvault.domain.repository.LibraryRepository
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): VaultDatabase =
        Room.databaseBuilder<VaultDatabase>(context, "vault.db")
            .setDriver(BundledSQLiteDriver())
            .addMigrations(MIGRATION_1_2)
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()

    @Provides
    fun provideScreenshotDao(database: VaultDatabase): ScreenshotDao = database.screenshotDao()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds
    abstract fun bindLibraryRepository(impl: RoomLibraryRepository): LibraryRepository

    @Binds
    @Singleton
    abstract fun bindScreenshotRepository(impl: DefaultScreenshotRepository): ScreenshotRepository

    @Binds
    abstract fun bindImageStore(impl: AndroidImageStore): ImageStore

    @Binds
    abstract fun bindImportJournal(impl: PreferencesImportJournal): ImportJournal
}

/** Lives as long as the process, so an import survives rotation and navigation. */
@Qualifier
annotation class ApplicationScope

@Module
@InstallIn(SingletonComponent::class)
object ScopeModule {
    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
}

/** Lets instrumented tests seed the app's real library. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface RepositoryEntryPoint {
    fun screenshotRepository(): ScreenshotRepository
}
