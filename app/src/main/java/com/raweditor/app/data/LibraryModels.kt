package com.raweditor.app.data

/**
 * 照片库条目。照片本体复制在应用私有目录 library/photos/，缩略图在 library/thumbs/。
 */
data class LibraryPhoto(
    val id: String,
    val name: String,
    val storedPath: String,
    val thumbPath: String?,
    val width: Int,
    val height: Int,
    /** libraw 旋转标记 */
    val flip: Int,
    val iso: Int,
    /** 拍摄时间（epoch 毫秒，0=未知） */
    val capturedAt: Long,
    val importedAt: Long,
    /** 所属分组；null = 未分组 */
    val groupId: String?,
    val sizeBytes: Long,
    val rating: Int = 0,
    val favorite: Boolean = false,
    val make:String="", val model:String="", val lens:String="",
)

/** 照片分组（单分组模型：一张照片只属于一个组） */
data class PhotoGroup(
    val id: String,
    val name: String,
    /** 自动分组的日期键（yyyy-MM-dd）；手动组为 null */
    val dateKey: String?,
    val createdAt: Long,
)

/** 照片库完整索引 */
data class LibraryIndex(
    val photos: List<LibraryPhoto> = emptyList(),
    val groups: List<PhotoGroup> = emptyList(),
)
