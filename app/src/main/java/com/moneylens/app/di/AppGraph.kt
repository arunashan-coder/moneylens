package com.moneylens.app.di

import android.content.Context
import com.moneylens.app.data.AppDatabase
import com.moneylens.app.data.FinanceRepository
import com.moneylens.app.data.Prefs
import com.moneylens.app.ingest.IngestionEngine
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * One process-wide object graph shared by the UI (through Hilt) and by broadcast receivers and
 * workers (which run without an Activity). Everything is created lazily on first use.
 */
class AppGraph private constructor(val app: Context) {
    val prefs: Prefs by lazy { Prefs(app) }
    val db: AppDatabase by lazy { AppDatabase.build(app) }
    val ingestion: IngestionEngine by lazy { IngestionEngine(db, prefs) }
    val repo: FinanceRepository by lazy { FinanceRepository(app, db, prefs, ingestion) }
    val backup: com.moneylens.app.data.BackupManager by lazy { com.moneylens.app.data.BackupManager(db, prefs, app.filesDir) }

    companion object {
        @Volatile private var instance: AppGraph? = null
        fun get(context: Context): AppGraph = instance ?: synchronized(this) {
            instance ?: AppGraph(context.applicationContext).also { instance = it }
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides @Singleton
    fun graph(@ApplicationContext context: Context): AppGraph = AppGraph.get(context)

    @Provides @Singleton
    fun repo(graph: AppGraph): FinanceRepository = graph.repo

    @Provides @Singleton
    fun prefs(graph: AppGraph): Prefs = graph.prefs
}
