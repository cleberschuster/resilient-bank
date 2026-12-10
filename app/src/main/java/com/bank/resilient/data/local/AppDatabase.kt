package com.bank.resilient.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room3.Database
import androidx.room3.RoomDatabase
import com.bank.resilient.data.local.converter.RoomConverters
import com.bank.resilient.data.local.dao.TransactionDao
import com.bank.resilient.data.local.entity.TransactionEntity

@Database(entities = [TransactionEntity::class], version = 1, exportSchema = false)
@TypeConverters(RoomConverters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun transactionDao(): TransactionDao
}
