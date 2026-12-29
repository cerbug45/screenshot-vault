package com.baris.screenshotvault.di

import com.baris.screenshotvault.core.category.TextJudge
import com.baris.screenshotvault.data.category.Judge
import com.baris.screenshotvault.data.analysis.AnalysisControl
import com.baris.screenshotvault.data.analysis.AnalysisSettings
import com.baris.screenshotvault.data.analysis.AnalysisWork
import com.baris.screenshotvault.data.analysis.AndroidDeviceState
import com.baris.screenshotvault.data.analysis.DeviceState
import com.baris.screenshotvault.data.analysis.PrefsAnalysisSettings
import com.baris.screenshotvault.core.database.BackupDao
import com.baris.screenshotvault.core.database.ReminderDao
import com.baris.screenshotvault.data.reminder.ReminderAlarm
import com.baris.screenshotvault.data.reminder.ReminderCenter
import com.baris.screenshotvault.data.reminder.ReminderNotifier
import com.baris.screenshotvault.data.reminder.SystemReminderAlarm
import com.baris.screenshotvault.data.reminder.SystemReminderNotifier
import com.baris.screenshotvault.core.database.LifeDao
import com.baris.screenshotvault.core.database.VaultDao
import com.baris.screenshotvault.core.vault.DeviceKeys
import com.baris.screenshotvault.core.vault.VaultHeaderStore
import com.baris.screenshotvault.data.vault.AndroidDeviceKeys
import com.baris.screenshotvault.data.vault.PrefsVaultHeader
import com.baris.screenshotvault.data.vision.MlKitVisualAnalyzer
import com.baris.screenshotvault.data.vision.VisualAnalyzer
import com.baris.screenshotvault.data.vision.VisualScheduler
import com.baris.screenshotvault.data.vision.VisualSwitch
import com.baris.screenshotvault.data.vision.PrefsVisualSwitch
import com.baris.screenshotvault.data.vision.WorkManagerVisualScheduler
import android.content.Context
import android.os.LocaleList
import androidx.room3.Room
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.baris.screenshotvault.core.database.BuiltInCategories
import com.baris.screenshotvault.core.database.MIGRATION_1_2
import com.baris.screenshotvault.core.database.MIGRATION_2_3
import com.baris.screenshotvault.core.database.MIGRATION_3_4
import com.baris.screenshotvault.core.database.MIGRATION_4_5
import com.baris.screenshotvault.core.database.MIGRATION_5_6
import com.baris.screenshotvault.core.database.MIGRATION_6_7
import com.baris.screenshotvault.core.database.MIGRATION_7_8
import com.baris.screenshotvault.core.database.ImportDao
import com.baris.screenshotvault.core.database.InsightDao
import com.baris.screenshotvault.core.database.OrganizerDao
import com.baris.screenshotvault.core.database.ScreenshotDao
import com.baris.screenshotvault.core.database.VaultDatabase
import com.baris.screenshotvault.core.text.SearchNames
import com.baris.screenshotvault.data.image.AndroidImageStore
import com.baris.screenshotvault.data.image.ImageStore
import com.baris.screenshotvault.data.insight.SearchHistory
import com.baris.screenshotvault.data.insight.StoredSearchHistory
import com.baris.screenshotvault.data.importing.FolderAccess
import com.baris.screenshotvault.data.importing.FolderScanner
import com.baris.screenshotvault.data.importing.FolderWatch
import com.baris.screenshotvault.data.importing.ImportProcessor
import com.baris.screenshotvault.data.importing.PreferencesWatchList
import com.baris.screenshotvault.data.importing.WatchList
import com.baris.screenshotvault.data.importing.WatchScheduler
import com.baris.screenshotvault.data.importing.WorkManagerWatchScheduler
import com.baris.screenshotvault.data.importing.ImportScheduler
import com.baris.screenshotvault.data.importing.WorkManagerImportScheduler
import com.baris.screenshotvault.core.premium.Entitlements
import com.baris.screenshotvault.data.ocr.DeviceLanguages
import com.baris.screenshotvault.feature.premium.Premium
import com.baris.screenshotvault.data.ocr.OcrEngine
import com.baris.screenshotvault.data.ocr.PostponedFile
import com.baris.screenshotvault.data.ocr.PostponedImages
import com.baris.screenshotvault.data.ocr.MlKitOcrEngine
import com.baris.screenshotvault.data.ocr.OcrScheduler
import com.baris.screenshotvault.data.ocr.WorkManagerOcrScheduler
import com.baris.screenshotvault.data.repository.DefaultScreenshotRepository
import com.baris.screenshotvault.data.repository.RoomLibraryRepository
import com.baris.screenshotvault.domain.repository.LibraryRepository
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import com.baris.screenshotvault.feature.search.ResourceSearchNames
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

/** Overwrites what is deleted, so that the text of a deleted image does not stay behind in the free pages of the file. */
private class WipingDriver(private val driver: SQLiteDriver) : SQLiteDriver by driver {
    override fun open(fileName: String): SQLiteConnection = driver.open(fileName).also { it.execSQL("PRAGMA secure_delete = ON") }
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): VaultDatabase =
        Room.databaseBuilder<VaultDatabase>(context, "vault.db")
            .setDriver(WipingDriver(BundledSQLiteDriver()))
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
            .addCallback(BuiltInCategories)
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()

    @Provides
    fun provideScreenshotDao(database: VaultDatabase): ScreenshotDao = database.screenshotDao()

    @Provides
    fun provideImportDao(database: VaultDatabase): ImportDao = database.importDao()

    @Provides
    fun provideInsightDao(database: VaultDatabase): InsightDao = database.insightDao()

    @Provides
    fun provideVaultDao(database: VaultDatabase): VaultDao = database.vaultDao()

    @Provides
    fun provideLifeDao(database: VaultDatabase): LifeDao = database.lifeDao()

    @Provides
    fun provideReminderDao(database: VaultDatabase): ReminderDao = database.reminderDao()

    @Provides
    fun provideCloudDao(database: VaultDatabase): com.baris.screenshotvault.core.database.CloudDao = database.cloudDao()

    @Provides
    fun provideBackupDao(database: VaultDatabase): BackupDao = database.backupDao()

    @Provides
    fun provideOrganizerDao(database: VaultDatabase): OrganizerDao = database.organizerDao()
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
    abstract fun bindImportScheduler(impl: WorkManagerImportScheduler): ImportScheduler

    @Binds
    abstract fun bindFolderAccess(impl: FolderScanner): FolderAccess

    @Binds
    abstract fun bindPostponedImages(impl: PostponedFile): PostponedImages

    @Binds
    abstract fun bindWatchList(impl: PreferencesWatchList): WatchList

    @Binds
    abstract fun bindWatchScheduler(impl: WorkManagerWatchScheduler): WatchScheduler

    @Binds
    abstract fun bindOcrEngine(impl: MlKitOcrEngine): OcrEngine

    @Binds
    abstract fun bindTextJudge(impl: Judge): TextJudge

    @Binds
    abstract fun bindVisualAnalyzer(impl: MlKitVisualAnalyzer): VisualAnalyzer

    @Binds
    abstract fun bindVisualScheduler(impl: WorkManagerVisualScheduler): VisualScheduler

    @Binds
    abstract fun bindVisualSwitch(impl: PrefsVisualSwitch): VisualSwitch

    @Binds
    abstract fun bindAnalysisSettings(impl: PrefsAnalysisSettings): AnalysisSettings

    @Binds
    abstract fun bindDeviceState(impl: AndroidDeviceState): DeviceState

    @Binds
    abstract fun bindDeviceKeys(impl: AndroidDeviceKeys): DeviceKeys

    @Binds
    abstract fun bindVaultHeaderStore(impl: PrefsVaultHeader): VaultHeaderStore

    @Binds
    abstract fun bindReminderAlarm(impl: SystemReminderAlarm): ReminderAlarm

    @Binds
    abstract fun bindReminderNotifier(impl: SystemReminderNotifier): ReminderNotifier

    @Binds
    abstract fun bindSearchHistory(impl: StoredSearchHistory): SearchHistory

    @Binds
    abstract fun bindSearchNames(impl: ResourceSearchNames): SearchNames

    @Binds
    abstract fun bindOcrScheduler(impl: WorkManagerOcrScheduler): OcrScheduler
}

@Module
@InstallIn(SingletonComponent::class)
object DeviceModule {
    @Provides
    fun provideEntitlements(): Entitlements = Entitlements(Premium::has)

    @Provides
    fun provideDeviceLanguages(): DeviceLanguages = DeviceLanguages {
        val all = LocaleList.getDefault()
        (0 until all.size()).map { all[it].toLanguageTag() }
    }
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
    fun backupManager(): com.baris.screenshotvault.data.backup.BackupManager
}

/** WorkManager creates the workers itself, and Android the receiver, so they ask for their dependencies here. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface AnalysisEntryPoint {
    fun analysisWork(): AnalysisWork
    fun analysisControl(): AnalysisControl
    fun ocrScheduler(): OcrScheduler
    fun visualScheduler(): VisualScheduler
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface ImportEntryPoint {
    fun importProcessor(): ImportProcessor
    fun folderWatch(): FolderWatch
    fun importScheduler(): ImportScheduler
    fun ocrScheduler(): OcrScheduler
}

/** Android creates the receiver itself, so it asks for its dependencies here. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface ReminderEntryPoint {
    fun reminders(): ReminderCenter

    @ApplicationScope
    fun scope(): CoroutineScope
}
