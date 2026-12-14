package eu.kanade.tachiyomi.data.backup.models

import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber

/** Torii: a manga of another source joined to a title of the shelf. */
@Serializable
class BackupToriiTarget(
    @ProtoNumber(1) var source: Long,
    @ProtoNumber(2) var url: String,
    @ProtoNumber(3) var title: String = "",
)

/** Torii: the sources joined to a title of the shelf, found again by its source and address. */
@Serializable
class BackupToriiJoin(
    @ProtoNumber(1) var source: Long,
    @ProtoNumber(2) var url: String,
    @ProtoNumber(3) var joined: List<BackupToriiTarget> = emptyList(),
)

/** Torii: a cover the user picked for a title, kept as the image itself. */
@Serializable
class BackupToriiCover(
    @ProtoNumber(1) var source: Long,
    @ProtoNumber(2) var url: String,
    @ProtoNumber(3) var image: ByteArray,
)
