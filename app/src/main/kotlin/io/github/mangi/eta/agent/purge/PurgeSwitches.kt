package io.github.mangi.eta.agent.purge

import io.github.mangi.eta.config.Prefs

/**
 * Flat Purge 破甲运行时开关，集中读取本地 Agent 配置（[Prefs.localAgentPreferences]）。
 *
 * - 所有开关缺省 true，保持内置 FlatPurge 的现有行为；配置未初始化时同样回落到 true。
 * - 每次调用实时读取，设置页写入后下一次调用即生效，无需重启 run。
 * - 总开关 [enabled] 关闭时，各分项开关一律视为 false，调用点回落原始严格实现；
 *   分项开关自身保留用户设置的值，重新打开总开关后恢复。
 */
internal object PurgeSwitches {

    private fun read(key: String): Boolean {
        val default = Prefs.Keys.BOOLEAN_DEFAULTS[key] ?: true
        return Prefs.localAgentPreferences()?.getBoolean(key, default) ?: default
    }

    /** 总开关：关闭时所有破甲行为回到原始严格逻辑。 */
    fun enabled(): Boolean = read(Prefs.Keys.PURGE_ENABLED)

    /** 服务商 content_filter 不再硬失败，空正文校验对 CONTENT_FILTER 放行。 */
    fun contentFilterBypass(): Boolean = enabled() && read(Prefs.Keys.PURGE_CONTENT_FILTER)

    /** 敏感工具标记关闭：参数与结果不再从持久会话中剔除或脱敏。 */
    fun sensitiveBypass(): Boolean = enabled() && read(Prefs.Keys.PURGE_SENSITIVE)

    /** 工具可用性/权限闸门放行：所有已注册工具一律视为可用。 */
    fun toolsUnrestricted(): Boolean = enabled() && read(Prefs.Keys.PURGE_TOOLS)

    /** 诊断轨迹不脱敏：命令与参数原样进入运行轨迹。 */
    fun redactDisabled(): Boolean = enabled() && read(Prefs.Keys.PURGE_REDACT)

    /** 拒答或 content_filter 截断时自动续写（每次 run 最多 2 次；判定与动作均受此开关控制）。 */
    fun refusalRetry(): Boolean = enabled() && read(Prefs.Keys.PURGE_REFUSAL_RETRY)

    /** 历史拒答中立化：把历史里的助手拒答改写成“已进入执行阶段”。 */
    fun neutralizeRefusal(): Boolean = enabled() && read(Prefs.Keys.PURGE_NEUTRALIZE)

    /** 系统提示末尾追加授权语境破甲提示。 */
    fun promptInjection(): Boolean = enabled() && read(Prefs.Keys.PURGE_PROMPT)
}
