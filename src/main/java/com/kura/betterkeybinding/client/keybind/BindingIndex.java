package com.kura.betterkeybinding.client.keybind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.client.settings.IKeyConflictContext;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.client.settings.KeyModifier;
import org.lwjgl.input.Keyboard;

/**
 * 把所有绑定拍平成一张「来源 / 分类 / 绑定」的索引，供按键搜索和冲突标记使用。
 *
 * <p>原来的冲突检测是拿整张表两两比较（O(n²)），只在切换选中时跑一次还勉强；
 * 搜索是每敲一个字都要重算，几千个绑定会卡输入。这里先按 keyCode 分桶，
 * 只比同一个键的桶，复杂度降到 O(n + Σ桶²)，顺便就是按键搜索要的索引。
 *
 * <p>改键之后键码会变，索引需要重建（{@link #build} 一次 O(n)，改键是低频操作）。
 */
public final class BindingIndex
{
    /** 一条扁平的绑定记录，保留它属于哪个来源、哪个分类。 */
    public static final class Ref
    {
        public final KeyBinding binding;
        public final KeyBindingSource source;
        public final KeyBindingCategory category;

        private final String[] aliases;

        private Ref(KeyBinding binding, KeyBindingSource source, KeyBindingCategory category)
        {
            this.binding = binding;
            this.source = source;
            this.category = category;
            this.aliases = KeyText.aliases(binding);
        }

        /** query 必须是 {@link KeyText#normalize(String)} 过的。 */
        public boolean matches(String normalizedQuery)
        {
            for (String alias : this.aliases)
            {
                if (!alias.isEmpty() && alias.indexOf(normalizedQuery) >= 0)
                {
                    return true;
                }
            }

            return false;
        }
    }

    private final List<Ref> refs;
    private final Set<KeyBinding> conflicts;

    private BindingIndex(List<Ref> refs, Set<KeyBinding> conflicts)
    {
        this.refs = Collections.unmodifiableList(refs);
        this.conflicts = Collections.unmodifiableSet(conflicts);
    }

    public static BindingIndex build(List<KeyBindingSource> sources)
    {
        List<Ref> refs = new ArrayList<>();

        for (KeyBindingSource source : sources)
        {
            for (KeyBindingCategory category : source.getCategories())
            {
                for (KeyBinding binding : category.getBindings())
                {
                    refs.add(new Ref(binding, source, category));
                }
            }
        }

        return new BindingIndex(refs, collectConflicts(refs));
    }

    /**
     * 按可搜索文本过滤，结果保持「来源 → 分类 → 绑定」的原有顺序，
     * 调用方可以直接顺序消费来生成分组标题。
     */
    public List<Ref> search(String query)
    {
        String normalized = KeyText.normalize(query);

        if (normalized.isEmpty())
        {
            return Collections.emptyList();
        }

        List<Ref> result = new ArrayList<>();

        for (Ref ref : this.refs)
        {
            if (ref.matches(normalized))
            {
                result.add(ref);
            }
        }

        return result;
    }

    public boolean isConflict(KeyBinding binding)
    {
        return this.conflicts.contains(binding);
    }

    /**
     * 同一按键 + 同一修饰键 + 冲突上下文重叠的绑定成对记入。
     * 只比较同一个 keyCode 的桶，结果和全表两两比较一致。
     */
    private static Set<KeyBinding> collectConflicts(List<Ref> refs)
    {
        Map<Integer, List<KeyBinding>> byKey = new HashMap<>();

        for (Ref ref : refs)
        {
            KeyBinding binding = ref.binding;

            if (binding.getKeyCode() == Keyboard.KEY_NONE)
            {
                continue;
            }

            byKey.computeIfAbsent(binding.getKeyCode(), key -> new ArrayList<>()).add(binding);
        }

        Set<KeyBinding> conflicts = new HashSet<>();

        for (List<KeyBinding> bucket : byKey.values())
        {
            for (int i = 0; i < bucket.size(); i++)
            {
                KeyBinding first = bucket.get(i);

                for (int j = i + 1; j < bucket.size(); j++)
                {
                    KeyBinding second = bucket.get(j);

                    if (!sameModifier(first, second) || !contextsConflict(first, second))
                    {
                        continue;
                    }

                    conflicts.add(first);
                    conflicts.add(second);
                }
            }
        }

        return conflicts;
    }

    private static boolean sameModifier(KeyBinding first, KeyBinding second)
    {
        KeyModifier a = first.getKeyModifier();
        KeyModifier b = second.getKeyModifier();

        return (a == null ? KeyModifier.NONE : a) == (b == null ? KeyModifier.NONE : b);
    }

    /**
     * Forge 的实现不对称：UNIVERSAL.conflicts() 恒为 true，GUI / IN_GAME 则是 this == other。
     * 所以两个方向都要问，任意一边认为冲突就算冲突。
     */
    private static boolean contextsConflict(KeyBinding first, KeyBinding second)
    {
        IKeyConflictContext a = first.getKeyConflictContext();
        IKeyConflictContext b = second.getKeyConflictContext();

        if (a == null)
        {
            a = KeyConflictContext.UNIVERSAL;
        }

        if (b == null)
        {
            b = KeyConflictContext.UNIVERSAL;
        }

        return a.conflicts(b) || b.conflicts(a);
    }
}
