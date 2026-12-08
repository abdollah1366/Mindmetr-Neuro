package ir.mindmetr.neuro.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable data class Content(
    val id: String, val kind: String, @SerialName("parent_id") val parentId: String? = null,
    val title: String, @SerialName("title_en") val titleEn: String,
    val body: String, val version: Int, val state: String,
    @SerialName("body_en") val bodyEn: String = "", val audiences: List<String> = emptyList(),
)

@Serializable data class ContentPage(
    val items: List<Content>, @SerialName("next_offset") val nextOffset: Int? = null,
)

@Serializable data class Credentials(val username: String, val password: String)
@Serializable data class Registration(val username: String, val password: String, val audience: String, val consent: String)
@Serializable data class Tokens(
    @SerialName("access_token") val access: String,
    @SerialName("refresh_token") val refresh: String,
    @SerialName("account_id") val accountId: String,
)
@Serializable data class Refresh(@SerialName("refresh_token") val refresh: String)
@Serializable data class Profile(val id: String, val username: String, val role: String, val audience: String, val consent: String?)
@Serializable data class Preferences(val audience: String, val consent: String?)
@Serializable data class LearningEvent(
    val id: String, val kind: String, val item: String, val value: String,
    @SerialName("base_version") val baseVersion: Int,
)
@Serializable data class SyncRequest(val events: List<LearningEvent>)
@Serializable data class LearningRecord(val kind: String, val item: String, val value: String, val version: Int)
@Serializable data class SyncResult(val records: List<LearningRecord>, val accepted: List<String>, val conflicts: List<String>)
@Serializable data class LinkCode(val token: String, @SerialName("expires_in") val expiresIn: Int)
