package com.kura.betterkeybinding.client.keybind;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.ModContainer;

/**
 * 把 {@code GameSettings.keyBindings} 组织成「来源 -> 分类 -> 绑定」三层结构。
 *
 * <p>来源由 {@link CategoryOwnerIndex} 从资源文件反推，所以没有任何硬编码的
 * 分类名单：原版 6 个分类因为写在 {@code assets/minecraft/lang/*.lang} 里而归到
 * minecraft；某个 mod 如果按 {@code key.categories.<modid>.<子分类>} 的写法注册，
 * 也会自动在自己的来源下出现子分类。
 */
public final class KeyBindingGroups
{
    private static final String CATEGORY_PREFIX = "key.categories.";

    private KeyBindingGroups()
    {
    }

    public static List<KeyBindingSource> build(Minecraft mc)
    {
        // 来源 -> (分类 -> 绑定)
        Map<String, Map<String, List<KeyBinding>>> tree = new LinkedHashMap<>();

        for (KeyBinding binding : mc.gameSettings.keyBindings)
        {
            String category = binding.getKeyCategory();
            String sourceId = CategoryOwnerIndex.ownerOf(category);

            if (sourceId == null)
            {
                // 没有任何语言文件声明过这个分类：退化成「分类自己就是一个来源」，保证不丢数据
                sourceId = category;
            }

            tree.computeIfAbsent(sourceId, key -> new LinkedHashMap<>())
                    .computeIfAbsent(category, key -> new ArrayList<>())
                    .add(binding);
        }

        List<KeyBindingSource> sources = new ArrayList<>(tree.size());

        for (Map.Entry<String, Map<String, List<KeyBinding>>> entry : tree.entrySet())
        {
            String sourceId = entry.getKey();
            List<KeyBindingCategory> categories = new ArrayList<>();

            for (Map.Entry<String, List<KeyBinding>> categoryEntry : entry.getValue().entrySet())
            {
                List<KeyBinding> bindings = categoryEntry.getValue();

                // 组内按显示名排序，中英文都不会乱序
                bindings.sort(Comparator.comparing(
                        (KeyBinding kb) -> I18n.format(kb.getKeyDescription()),
                        String.CASE_INSENSITIVE_ORDER));

                categories.add(new KeyBindingCategory(sourceId, categoryEntry.getKey(),
                        categoryName(sourceId, categoryEntry.getKey()), bindings));
            }

            categories.sort(Comparator.comparing(KeyBindingCategory::getDisplayName,
                    String.CASE_INSENSITIVE_ORDER));

            sources.add(new KeyBindingSource(sourceId, sourceName(sourceId), categories));
        }

        sources.sort(Comparator.comparing(KeyBindingSource::getDisplayName,
                String.CASE_INSENSITIVE_ORDER));

        return sources;
    }

    /** 来源显示名：优先取 mod 的正式名字，取不到再退化。 */
    private static String sourceName(String sourceId)
    {
        try
        {
            ModContainer container = Loader.instance().getIndexedModList().get(sourceId);

            if (container != null && container.getName() != null && !container.getName().isEmpty())
            {
                return container.getName();
            }
        }
        catch (Exception ignored)
        {
            // Loader 还没就绪，走退化逻辑
        }

        return fallbackName(sourceId);
    }

    /** 分类显示名：优先译文；没译文就尽量把来源前缀也去掉。 */
    private static String categoryName(String sourceId, String category)
    {
        if (I18n.hasKey(category))
        {
            return I18n.format(category);
        }

        String ownPrefix = CATEGORY_PREFIX + sourceId + ".";

        if (category.startsWith(ownPrefix))
        {
            return category.substring(ownPrefix.length());
        }

        return fallbackName(category);
    }

    private static String fallbackName(String key)
    {
        if (I18n.hasKey(key))
        {
            return I18n.format(key);
        }

        return key.startsWith(CATEGORY_PREFIX) ? key.substring(CATEGORY_PREFIX.length()) : key;
    }
}
