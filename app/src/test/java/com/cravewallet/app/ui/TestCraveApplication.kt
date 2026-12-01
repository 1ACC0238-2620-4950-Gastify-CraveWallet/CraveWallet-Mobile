package com.cravewallet.app.ui

import com.cravewallet.app.CraveApplication
import com.cravewallet.app.data.TestSessionCipher

/** Robolectric has no Android Keystore; the app under test uses the reversible test cipher. */
class TestCraveApplication : CraveApplication() {
    override fun sessionCipher() = TestSessionCipher
}
