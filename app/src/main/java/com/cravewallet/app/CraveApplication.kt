package com.cravewallet.app

import android.app.Application
import com.cravewallet.app.data.BackendApi
import com.cravewallet.app.data.KeystoreSessionCipher
import com.cravewallet.app.data.Repository
import com.cravewallet.app.data.SessionCipher
import com.cravewallet.app.reminders.Notifications

open class CraveApplication : Application() {
    lateinit var repository: Repository
        private set

    /** Session values are encrypted with a key kept in the Android Keystore. */
    protected open fun sessionCipher(): SessionCipher = KeystoreSessionCipher()

    override fun onCreate() {
        super.onCreate()
        repository = Repository(this, BackendApi(this, sessionCipher()))
        Notifications.createChannel(this)
    }
}
