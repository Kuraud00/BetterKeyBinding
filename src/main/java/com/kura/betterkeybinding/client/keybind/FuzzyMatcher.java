package com.kura.betterkeybinding.client.keybind;

import java.util.Locale;

/**
 * 模组名的模糊匹配：归一化 + 子串 / 子序列打分。
 *
 * <p>1.12.2 没有拼音库，所以不做「中文拼音首字母」这种匹配；能处理的是：
 * 大小写、空格与 {@code _ - . +} 之类的分隔符差异，以及「字符按顺序出现即可」
 * 的子序列匹配（{@code jmap} 能命中 {@code JourneyMap}）。
 *
 * <p>分数越小越靠前：0 = 完全相同，1 = 前缀，2.. = 子串（越靠前越好），
 * 20.. = 子序列（缺口越少越好），-1 = 不匹配。
 */
public final class FuzzyMatcher
{
    private FuzzyMatcher()
    {
    }

    /** 多个候选串取最好成绩；全不匹配返回 -1。 */
    public static int score(String query, String... targets)
    {
        String normalizedQuery = normalize(query);

        if (normalizedQuery.isEmpty())
        {
            return 0;
        }

        int best = -1;

        for (String target : targets)
        {
            int score = scoreOne(normalizedQuery, normalize(target));

            if (score >= 0 && (best < 0 || score < best))
            {
                best = score;
            }
        }

        return best;
    }

    private static int scoreOne(String query, String target)
    {
        if (target.isEmpty())
        {
            return -1;
        }

        if (target.equals(query))
        {
            return 0;
        }

        if (target.startsWith(query))
        {
            return 1;
        }

        int index = target.indexOf(query);

        if (index >= 0)
        {
            // 位置越靠前越好，但别让惩罚盖过前缀命中
            return 2 + Math.min(index, 10);
        }

        int position = 0;
        int gaps = 0;

        for (int i = 0; i < query.length(); i++)
        {
            int found = target.indexOf(query.charAt(i), position);

            if (found < 0)
            {
                return -1;
            }

            gaps += found - position;
            position = found + 1;
        }

        return 20 + Math.min(gaps, 40);
    }

    public static String normalize(String text)
    {
        return KeyText.normalize(text == null ? "" : text.toLowerCase(Locale.ROOT));
    }
}
