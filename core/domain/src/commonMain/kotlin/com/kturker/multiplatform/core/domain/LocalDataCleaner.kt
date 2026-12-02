package com.kturker.multiplatform.core.domain

/**
 * Removes one kind of the signed-in user's data from this device (a database's tables, the image cache). A module
 * binds its own in Koin; where the app has a sign-in, signing out and deleting the account run every one bound, so
 * the next user of the device finds nothing of the previous one.
 */
fun interface LocalDataCleaner {
    suspend fun clear()
}
