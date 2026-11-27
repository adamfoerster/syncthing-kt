package com.adamfoerster.meshsync.core.domain.model

/**
 * One file the core could not sync in a folder (`/rest/folder/errors`). [message] is the core's own text
 * (for example "permission denied"), kept as is so the user sees exactly what went wrong.
 * [path] is relative to the folder root.
 */
data class FolderError(
    val path: String,
    val message: String,
)
