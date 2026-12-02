package com.kturker.multiplatform.core.room

import com.kturker.multiplatform.core.domain.LocalDataCleaner

/** Empties the database's tables that hold the signed-in user's data, the ones provideRoomDataCleaner names. */
class RoomDataCleaner internal constructor(private val clearTables: suspend () -> Unit) : LocalDataCleaner {
    override suspend fun clear() = clearTables()
}
