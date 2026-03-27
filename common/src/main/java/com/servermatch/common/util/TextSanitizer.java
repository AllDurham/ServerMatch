package com.servermatch.common.util;

import java.util.regex.Pattern;

/**
 * 文本清理工具。
 * 剥离常见的 Minecraft 颜色码（§/&amp;）和简单 MiniMessage 标签。
 * 注意：不保证覆盖所有复杂 MiniMessage 语法（如嵌套 gradient、click event 等），
 * 仅处理常见的单层标签，满足 MOTD 状态关键词匹配的需要。
 * <p>
 * 处理顺序（从最长匹配到最短匹配，避免残留）：
 * <ol>
 *   <li>§x§R§R§G§G§B§B hex 颜色码（14 字符）</li>
 *   <li>§c 传统颜色/格式码（2 字符）</li>
 *   <li>&amp;c 替代颜色码（2 字符）</li>
 *   <li>MiniMessage 标签 &lt;tag&gt; / &lt;/tag&gt;</li>
 *   <li>首尾空白裁剪 + 内部多余空格压缩</li>
 * </ol>
 */
public final class TextSanitizer {

    private TextSanitizer() {
    }

    /** §x§R§R§G§G§B§B hex 颜色码 */
    private static final Pattern SECTION_HEX =
            Pattern.compile("§x(§[0-9a-fA-F]){6}");

    /** §c 传统颜色/格式码 */
    private static final Pattern SECTION_COLOR =
            Pattern.compile("§[0-9a-fk-orA-FK-OR]");

    /** &c 替代颜色码 */
    private static final Pattern AMPERSAND_COLOR =
            Pattern.compile("&[0-9a-fk-orA-FK-OR]");

    /** MiniMessage 标签：<red>, </bold>, <gradient:#aabbcc:#ddeeff>, <click:...> 等 */
    private static final Pattern MINIMESSAGE_TAG =
            Pattern.compile("</?[a-zA-Z_][a-zA-Z0-9_:!#.\\-]*>");

    /** 连续多个空格 */
    private static final Pattern MULTI_SPACE =
            Pattern.compile(" {2,}");

    /**
     * 剥离所有已知颜色/格式标记，返回纯文本。
     *
     * @param input 原始文本，可能含各种颜色码；null 或空字符串安全
     * @return 剥离后的纯文本，永不为 null
     */
    public static String strip(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }

        String result = input;
        result = SECTION_HEX.matcher(result).replaceAll("");
        result = SECTION_COLOR.matcher(result).replaceAll("");
        result = AMPERSAND_COLOR.matcher(result).replaceAll("");
        result = MINIMESSAGE_TAG.matcher(result).replaceAll("");
        result = MULTI_SPACE.matcher(result).replaceAll(" ");
        return result.trim();
    }
}