package com.servermatch.velocity.ping;

import com.servermatch.common.model.RoomStatus;
import com.servermatch.velocity.config.StatusRule;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 将剥离后的 MOTD 文本按配置规则匹配为 RoomStatus。
 * 顺序遍历规则列表，首个命中即返回。无匹配时返回 UNKNOWN。
 */
public class MotdStatusParser {

    private final List<CompiledRule> compiledRules;

    public MotdStatusParser(List<StatusRule> rules) {
        this.compiledRules = rules.stream()
                .map(CompiledRule::from)
                .toList();
    }

    /**
     * 解析 MOTD 文本，返回匹配到的 RoomStatus。
     *
     * @param strippedMotd 已剥离颜色码的纯文本 MOTD
     * @return 匹配到的状态，无匹配时返回 UNKNOWN
     */
    public RoomStatus parse(String strippedMotd) {
        if (strippedMotd == null || strippedMotd.isEmpty()) {
            return RoomStatus.UNKNOWN;
        }

        for (CompiledRule rule : compiledRules) {
            if (rule.matches(strippedMotd)) {
                return rule.targetStatus;
            }
        }
        return RoomStatus.UNKNOWN;
    }

    /**
     * 预编译的匹配规则，避免每次 parse 时重复编译正则。
     */
    private record CompiledRule(
            RoomStatus targetStatus,
            StatusRule.MatchMode mode,
            String pattern,
            boolean ignoreCase,
            Pattern regexPattern
    ) {

        static CompiledRule from(StatusRule rule) {
            Pattern regex = null;
            // CompiledRule.from() 中 REGEX 分支替换为：
            if (rule.matchMode() == StatusRule.MatchMode.REGEX) {
                int flags = rule.ignoreCase() ? Pattern.CASE_INSENSITIVE : 0;
                regex = Pattern.compile(rule.pattern(), flags);
            }
            return new CompiledRule(
                    rule.targetStatus(), rule.matchMode(),
                    rule.pattern(), rule.ignoreCase(), regex
            );
        }

        boolean matches(String text) {
            return switch (mode) {
                case CONTAINS -> {
                    if (ignoreCase) {
                        yield text.toLowerCase(Locale.ROOT)
                                .contains(pattern.toLowerCase(Locale.ROOT));
                    }
                    yield text.contains(pattern);
                }
                case EXACT -> {
                    if (ignoreCase) {
                        // equalsIgnoreCase 内部已用 Character 逐字符比较，
                        // 但为严格一致性改用显式 Locale.ROOT
                        yield text.toLowerCase(Locale.ROOT)
                                .equals(pattern.toLowerCase(Locale.ROOT));
                    }
                    yield text.equals(pattern);
                }
                case REGEX -> {
                    if (regexPattern != null) {
                        yield regexPattern.matcher(text).find();
                    }
                    // 正则编译失败，不匹配
                    yield false;
                }
            };
        }
    }
}