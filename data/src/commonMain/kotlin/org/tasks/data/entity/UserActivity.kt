package org.tasks.data.entity

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.PrimaryKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.tasks.CommonParcelable
import org.tasks.CommonParcelize
import org.tasks.data.Redacted
import org.tasks.data.db.Table

@Serializable
@CommonParcelize
@Entity(tableName = "userActivity")
data class UserActivity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "_id")
    @Transient
    var id: Long? = null,
    @ColumnInfo(name = "remoteId")
    var remoteId: String? = Task.NO_UUID,
    @Redacted
    @ColumnInfo(name = "message")
    var message: String? = "",
    @ColumnInfo(name = "picture")
    var picture: String? = "",
    @ColumnInfo(name = "target_id")
    @Transient
    var targetId: String? = Task.NO_UUID,
    @ColumnInfo(name = "created_at")
    var created: Long? = 0L,
) : CommonParcelable {
    companion object {
        val TABLE = Table("userActivity")
        val ID = TABLE.column("_id")
        val TASK = TABLE.column("target_id")
        val MESSAGE = TABLE.column("message")
    }
}