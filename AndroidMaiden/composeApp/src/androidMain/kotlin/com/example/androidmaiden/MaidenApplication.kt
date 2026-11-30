package com.example.androidmaiden

import android.app.*
import android.content.*
import com.example.androidmaiden.di.*
import com.example.androidmaiden.platform.job.*
import org.koin.android.ext.koin.*
import org.koin.core.context.*

/** Initializes app dependencies when Android starts the UI or a background worker. */
class MaidenApplication : Application() {
    /** Starts durable reminder reconciliation for the process. */
    override fun onCreate() {
        super.onCreate()
        initKoin(this)
        GlobalContext.get().get<TodoReminderReconciler>().start()
    }
}

/** Initializes Koin once for the application or an IDE preview. */
internal fun initKoin(context: Context) {
    /* Check whether Koin has already been started, including after activity recreation. */
    if (GlobalContext.getKoinApplicationOrNull() == null) {
        startKoin {
            androidContext(context.applicationContext ?: context)
            modules(sharedModule, networkModule, platformModule, presentationModule, androidPresentationModule)
        }
    }
}
