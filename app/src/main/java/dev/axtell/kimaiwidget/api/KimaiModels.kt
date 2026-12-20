package dev.axtell.kimaiwidget.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/**
 * The parts of Kimai 2.x API responses this app reads. Every other field is ignored
 * (the JSON parser runs with ignoreUnknownKeys), so newer Kimai versions that add
 * fields keep working. Shapes checked against Kimai 2.75.0 (fixtures in src/test/resources).
 */

/** A timesheet from /api/timesheets?full=true, /api/timesheets/active or /api/timesheets/recent. */
@Serializable
data class TimesheetDto(
    val id: Int,
    val begin: String,
    val end: String? = null,
    val duration: Long? = null,
    @SerialName("break") val breakSeconds: Long? = null,
    val description: String? = null,
    // "full" responses carry objects; plain responses carry ids. Kept raw and read through helpers.
    val project: JsonElement? = null,
    val activity: JsonElement? = null,
) {
    val projectId: Int? get() = refId(project)
    val activityId: Int? get() = refId(activity)
    val projectName: String? get() = refName(project)
    val activityName: String? get() = refName(activity)
    val customerName: String? get() = ((project as? JsonObject)?.get("customer") as? JsonObject)?.let { refName(it) }
    val projectColor: String? get() = refColor(project)
}

@Serializable
data class ProjectDto(
    val id: Int,
    val name: String,
    val parentTitle: String? = null,
    val visible: Boolean = true,
    val globalActivities: Boolean = true,
    @SerialName("color-safe") val colorSafe: String? = null,
)

@Serializable
data class ActivityDto(
    val id: Int,
    val name: String,
    val parentTitle: String? = null,
    val project: Int? = null,
    val visible: Boolean = true,
)

@Serializable
data class UserPreference(val name: String, val value: JsonElement? = null)

@Serializable
data class UserDto(
    val id: Int,
    val username: String,
    val alias: String? = null,
    val timezone: String? = null,
    val preferences: List<UserPreference> = emptyList(),
) {
    val displayName: String get() = alias?.takeIf { it.isNotBlank() } ?: username

    /** Kimai's own "first day of week" preference, e.g. "monday", if the server sends it. */
    val firstWeekday: String?
        get() = preferences.firstOrNull { it.name == "first_weekday" }?.value?.let {
            (it as? JsonPrimitive)?.contentOrNull
        }
}

@Serializable
data class VersionDto(val version: String, val versionId: Int? = null)

@Serializable
data class StartTimesheetRequest(val project: Int, val activity: Int)

@Serializable
data class KimaiErrorDto(val code: Int? = null, val message: String? = null)

private fun refId(e: JsonElement?): Int? = when (e) {
    null -> null
    is JsonObject -> (e["id"] as? JsonPrimitive)?.intOrNull
    is JsonPrimitive -> e.intOrNull
    else -> null
}

private fun refName(e: JsonElement?): String? =
    ((e as? JsonObject)?.get("name") as? JsonPrimitive)?.contentOrNull

private fun refColor(e: JsonElement?): String? {
    val o = e as? JsonObject ?: return null
    return (o["color"] as? JsonPrimitive)?.contentOrNull
        ?: (o["color-safe"] as? JsonPrimitive)?.contentOrNull
}
