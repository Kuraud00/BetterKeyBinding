package com.kura.betterkeybinding.client.keybind;

import java.util.Locale;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.client.settings.KeyModifier;
import org.lwjgl.input.Keyboard;

/**
 * 键码 / 修饰键到「能显示、能搜索」的文本。
 *
 * <p>一个键在游戏里有好几种叫法：{@code Keyboard.getKeyName} 给的是 LWJGL 名
 * （K / LSHIFT / SPACE），{@code GameSettings.getKeyDisplayString} 给的是本地化
 * 显示名（鼠标键、未绑定都在这里）。搜索时把两种都当候选串，用户按哪种习惯打都能命中。
 */
public final class KeyText
{
    /** 归一化时被丢掉的字符：用户打 "journey map" 和 "journeymap" 应该等价。 */
    private static final char[] SEPARATORS = {' ', '_', '-', '.', '+', '/', ':', ','};

    private KeyText()
    {
    }

    /** 完整显示名，带修饰键前缀，例如 "Ctrl+K"、"未绑定"。 */
    public static String display(KeyBinding binding)
    {
        return modifierPrefix(binding.getKeyModifier())
                + GameSettings.getKeyDisplayString(binding.getKeyCode());
    }

    public static String modifierPrefix(KeyModifier modifier)
    {
        if (modifier == null)
        {
            return "";
        }

        switch (modifier)
        {
            case CONTROL:
                return "Ctrl+";
            case SHIFT:
                return "Shift+";
            case ALT:
                return "Alt+";
            default:
                return "";
        }
    }

    /**
     * 一个绑定的全部可搜索叫法（已归一化）。
     *
     * <p>同时给出「裸键名」和「带修饰键前缀」的版本：搜 {@code K} 能命中所有修饰键组合，
     * 搜 {@code Ctrl+K} 只命中 Ctrl 组合——修饰键不参与过滤，只参与收窄。
     */
    public static String[] aliases(KeyBinding binding)
    {
        int code = binding.getKeyCode();
        String prefix = modifierPrefix(binding.getKeyModifier());
        // 鼠标键的 keyCode 是负数（-100 - 按钮号），Keyboard.getKeyName 会直接数组越界；
        // >= 256 是「只有字符没有键码」的绑定，LWJGL 也没有对应的名字。
        // 这两种情况退化成空串，只保留 GameSettings 的显示名——搜索照样能用。
        String keyName = code >= 0 && code < 256 ? Keyboard.getKeyName(code) : "";
        String display = GameSettings.getKeyDisplayString(code);

        return new String[] {
                normalize(keyName),
                normalize(display),
                normalize(prefix + keyName),
                normalize(prefix + display)
        };
    }

    /** 小写并去掉分隔符，方便做子串比较。 */
    public static String normalize(String text)
    {
        if (text == null)
        {
            return "";
        }

        String lower = text.toLowerCase(Locale.ROOT);
        StringBuilder builder = new StringBuilder(lower.length());

        for (int i = 0; i < lower.length(); i++)
        {
            char c = lower.charAt(i);

            if (!isSeparator(c))
            {
                builder.append(c);
            }
        }

        return builder.toString();
    }

    private static boolean isSeparator(char c)
    {
        for (char separator : SEPARATORS)
        {
            if (separator == c)
            {
                return true;
            }
        }

        return false;
    }
}
