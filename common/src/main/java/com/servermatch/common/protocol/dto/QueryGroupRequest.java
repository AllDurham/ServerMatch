package com.servermatch.common.protocol.dto;

/**
 * Paper→Velocity: 请求某分组全部房间详情。
 *
 * @param requestId 请求唯一标识
 * @param groupId   分组 ID
 */
public record QueryGroupRequest(
        String requestId,
        String groupId
) {
}