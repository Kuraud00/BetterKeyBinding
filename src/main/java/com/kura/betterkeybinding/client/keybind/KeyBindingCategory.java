package com.kura.betterkeybinding.client.keybind;

import java.util.Collections;
import java.util.List;
import net.minecraft.client.settings.KeyBinding;

/**
 * 一个来源下的一组绑定（对应一个 keyCategory）。
 */
public final class KeyBindingCategory
{
    private final String sourceId;
    private final String id;
    private final String displayName;
    private final List<KeyBinding> bindings;

    public KeyBindingCategory(String sourceId, String id, String displayName, List<KeyBinding> bindings)
    {
        this.sourceId = sourceId;
        this.id = id;
        this.displayName = displayName;
        this.bindings = Collections.unmodifiableList(bindings);
    }

    /** 所属来源（资源域）。 */
    public String getSourceId()
    {
        return this.sourceId;
    }

    /** 原始分类 key，例如 "key.categories.movement"。 */
    public String getId()
    {
        return this.id;
    }

    public String getDisplayName()
    {
        return this.displayName;
    }

    public List<KeyBinding> getBindings()
    {
        return this.bindings;
    }

    public int size()
    {
        return this.bindings.size();
    }
}
