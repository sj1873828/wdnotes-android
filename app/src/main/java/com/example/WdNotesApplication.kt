package com.example

import android.app.Application
import com.example.data.AppDatabase
import com.example.data.LocalFolderStorage
import com.example.data.NoteDao
import com.example.data.PreferencesManager
import com.example.data.repository.NotesRepository
import com.example.data.repository.NotesRepositoryImpl
import com.example.sync.SyncManager
import com.example.util.AppLogger
import com.example.webdav.WebDavClient

/**
 * Contenedor de Inyección de Dependencias manual (Service Locator).
 * Cero costo en tiempo de compilación y arranque rápido con lazy singletons.
 */
interface AppContainer {
    val database: AppDatabase
    val noteDao: NoteDao
    val preferencesManager: PreferencesManager
    val localFolderStorage: LocalFolderStorage
    val webDavClient: WebDavClient
    val syncManager: SyncManager
    val notesRepository: NotesRepository
}

class DefaultAppContainer(private val application: Application) : AppContainer {
    override val database: AppDatabase by lazy {
        AppDatabase.getInstance(application)
    }

    override val noteDao: NoteDao by lazy {
        database.noteDao()
    }

    override val preferencesManager: PreferencesManager by lazy {
        PreferencesManager(application)
    }

    override val localFolderStorage: LocalFolderStorage by lazy {
        LocalFolderStorage(application)
    }

    override val webDavClient: WebDavClient by lazy {
        WebDavClient()
    }

    override val syncManager: SyncManager by lazy {
        SyncManager(noteDao, webDavClient, preferencesManager, localFolderStorage)
    }

    override val notesRepository: NotesRepository by lazy {
        NotesRepositoryImpl(noteDao, syncManager)
    }
}

class WdNotesApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = DefaultAppContainer(this)
        AppLogger.init(this, container.preferencesManager)
        AppLogger.i("WdNotesApplication", "Aplicación nativa inicializada con contenedor ligero")
    }
}
