package com.kturker.multiplatform.feature.account.presentation.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.first

/**
 * The accounts whose server data DELETE /me has removed while their Firebase user may still be there, per user:
 * marked once the server has answered, cleared once Firebase has deleted the user. The app may be closed in between;
 * [AccountDeletionResume] finishes the deletion on the next start.
 */
interface PendingAccountDeletion {
    suspend fun mark(uid: String)

    suspend fun isPending(uid: String): Boolean

    suspend fun clear(uid: String)
}

/** Kept in DataStore: it has to outlive the process. */
internal class DataStorePendingAccountDeletion(private val dataStore: DataStore<Preferences>) : PendingAccountDeletion {

    // One key per user: another account on the same device keeps its own
    private fun key(uid: String) = booleanPreferencesKey("pendingAccountDeletion_$uid")

    override suspend fun mark(uid: String) {
        dataStore.edit { it[key(uid)] = true }
    }

    override suspend fun isPending(uid: String): Boolean = dataStore.data.first()[key(uid)] == true

    override suspend fun clear(uid: String) {
        dataStore.edit { it.remove(key(uid)) }
    }
}
