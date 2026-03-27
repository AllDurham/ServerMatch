package com.servermatch.common.protocol.dto;

import com.servermatch.common.model.ActionResultType;

/**
 * Velocity→Paper: 匹配/加入操作的结果。
 *
 * @param requestId         对应请求的 ID
 * @param resultType        业务结果类型（Paper 端据此 switch 分支处理）
 * @param serverId          成功时为目标服务器 ID，失败时可为 null
 * @param serverDisplayName 成功时为显示名，失败时可为 null
 * @param reason            附加文本说明，仅用于展示，不作为逻辑判断依据
 */
public record ActionResultResponse(
        String requestId,
        ActionResultType resultType,
        String serverId,
        String serverDisplayName,
        String reason
) {
}