package com.kura.betterkeybinding.client.keybind;

import java.util.Collections;
import java.util.List;

/**
 * 左侧栏的顶层节点：一个来源（资源域 / modid）及其下属的所有分类。
 *
 * <p>分类数量为 1 时 UI 会退化成「顶层节点直接列出全部绑定」，
 * 避免出现一个和父节点同名的空壳子节点。
 */
public final class KeyBindingSource
{
    private final String id;
    private final String displayName;
    private final List<KeyBindingCategory> categories;

    public KeyBindingSource(String id, String displayName, List<KeyBindingCategory> categories)
    {
        this.id = id;
        this.displayName = displayName;
        this.categories = Collections.unmodifiableList(categories);
    }

    /** 资源域，也就是 modid（原版是 "minecraft"）。 */
    public String getId()
    {
        return this.id;
    }

    public String getDisplayName()
    {
        return this.displayName;
    }

    public List<KeyBindingCategory> getCategories()
    {
        return this.categories;
    }

    public int total()
    {
        int total = 0;

        for (KeyBindingCategory category : this.categories)
        {
            total += category.size();
        }

        return total;
    }
}
