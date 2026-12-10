package com.bank.resilient.data.local.converter

import androidx.room.TypeConverter
import com.bank.resilient.domain.model.TransactionStatus
import java.math.BigDecimal
import java.util.UUID

// Ensina o SQLite/Room a salvar tipos ricos (BigDecimal, UUID, Enum) sem perder precisão
class RoomConverters {
    // Salva BigDecimal como String exata ("150.00") para nunca haver erro de arredondamento Double
    @TypeConverter fun fromBigDecimal(value: BigDecimal?): String? = value?.toPlainString()
    @TypeConverter fun toBigDecimal(value: String?): BigDecimal? = value?.let { BigDecimal(it) }

    @TypeConverter fun fromUUID(uuid: UUID?): String? = uuid?.toString()
    @TypeConverter fun toUUID(uuidString: String?): UUID? = uuidString?.let { UUID.fromString(it) }

    @TypeConverter fun fromStatus(status: TransactionStatus): String = status.name
    @TypeConverter fun toStatus(value: String): TransactionStatus = TransactionStatus.valueOf(value)
}
