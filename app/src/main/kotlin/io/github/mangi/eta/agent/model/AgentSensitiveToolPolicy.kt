package io.github.mangi.eta.agent.model

import io.github.mangi.eta.agent.model.catalog.AgentPhoneToolCatalog
import io.github.mangi.eta.agent.purge.PurgeSwitches

/** 标记原始参数或结果不得进入持久会话的工具。 */
internal object AgentSensitiveToolPolicy {
    /**
     * Flat Purge 敏感标记：[PurgeSwitches.sensitiveBypass] 开启时恒返回 false，
     * 工具参数与结果不再被标记为敏感、不再从持久会话中剔除或脱敏；
     * 关闭时回退原始判定 [isSensitiveStrict]。
     */
    fun isSensitive(toolName: String): Boolean =
        if (PurgeSwitches.sensitiveBypass()) false else isSensitiveStrict(toolName)

    /** 原始判定（内置 FlatPurge 前的行为），开关关闭时使用。 */
    private fun isSensitiveStrict(toolName: String): Boolean =
        toolName.startsWith("mcp_") || toolName in sensitiveTools || toolName in io.github.mangi.eta.agent.context.PersonalSearchTools.names || toolName in AgentPhoneToolCatalog.names

    private val sensitiveTools = setOf(
        "get_setting",
        "wifi_credentials",
        "recent_notifications",
        "search_notification_history",
        "recent_app_activity",
        "app_usage_summary",
        "get_current_location",
        "get_device_environment",
        "list_alarms",
        "list_active_timers",
        "search_clipboard_history",
        "get_health_summary",
        "read_sms_code",
        "get_logcat",
        "search_media",
        "search_audio",
        "search_recordings",
        "search_files",
        "search_calendar_events",
        "search_contacts",
        "search_call_history",
        "search_messages",
        "search_downloads",
        "search_coloros_notes",
        "search_notes",
        "search_coloros_recordings",
        "search_recording_summaries",
        "search_coloros_memories",
        "search_system_memories",
        "search_saved_places",
        "search_personal_orders",
        "search_qq_chat_images",
        "search_wechat_chat_images",
        "read_image",
        "set_setting",
        "memory_get",
        "memory_write",
        "character_memory_get",
        "character_memory_write",
    )
}
