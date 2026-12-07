package pe.finanzaspe.app.data.remote.gmail

data class GmailMessageListItemDto(
    val id: String,
    val threadId: String?
)

data class GmailMessageDto(
    val id: String,
    val threadId: String?,
    val internalDate: Long,
    val payload: GmailPayloadDto?
)

data class GmailPayloadDto(
    val mimeType: String?,
    val filename: String?,
    val headers: List<GmailHeaderDto>,
    val body: GmailBodyDto?,
    val parts: List<GmailPayloadDto>
)

data class GmailHeaderDto(
    val name: String,
    val value: String
)

data class GmailBodyDto(
    val size: Int,
    val data: String?,
    val attachmentId: String?
)

data class GmailListResponseDto(
    val messages: List<GmailMessageListItemDto>,
    val nextPageToken: String?
)
