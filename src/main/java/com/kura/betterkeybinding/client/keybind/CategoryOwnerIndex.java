package com.kura.betterkeybinding.client.keybind;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;

/**
 * 「分类 → 来源（资源域 / modid）」索引。
 *
 * <p>不做任何分类白名单：扫描所有资源域的语言文件，谁在
 * {@code assets/<域>/lang/<语言>.lang} 里提供了 {@code key.categories.xxx=...}，
 * 这个分类就归属谁。原版也因此自然归到 {@code minecraft} 域，
 * mod 用自己的域注册分类也一样自动归到自己的域。
 *
 * <p>结果缓存在静态字段里；资源包重载后调用 {@link #invalidate()} 重建。
 */
public final class CategoryOwnerIndex
{
    private static final String CATEGORY_PREFIX = "key.categories.";

    /** category key -> 资源域。注意不是线程安全的，但只在客户端主线程用。 */
    private static Map<String, String> owners;

    private CategoryOwnerIndex()
    {
    }

    /** 找不到归属时返回 null，由调用方决定退化策略。 */
    public static String ownerOf(String category)
    {
        Map<String, String> map = ownerIndex();

        return map == null ? null : map.get(category);
    }

    public static void invalidate()
    {
        owners = null;
    }

    private static Map<String, String> ownerIndex()
    {
        if (owners == null)
        {
            Minecraft mc = Minecraft.getMinecraft();

            if (mc == null || mc.getResourceManager() == null)
            {
                return null;
            }

            owners = scan(mc);
        }

        return owners;
    }

    private static Map<String, String> scan(Minecraft mc)
    {
        Map<String, String> result = new HashMap<>();
        IResourceManager manager = mc.getResourceManager();
        List<String> locales = localeCandidates(mc);

        for (String domain : manager.getResourceDomains())
        {
            for (String locale : locales)
            {
                ResourceLocation location = new ResourceLocation(domain, "lang/" + locale);

                try (InputStream stream = manager.getResource(location).getInputStream())
                {
                    collect(stream, domain, result);
                }
                catch (Exception ignored)
                {
                    // 这个域没有这个语言文件，正常情况
                }
            }
        }

        return result;
    }

    private static void collect(InputStream stream, String domain, Map<String, String> result)
            throws IOException
    {
        BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
        String line;

        while ((line = reader.readLine()) != null)
        {
            if (line.isEmpty() || line.charAt(0) == '#')
            {
                continue;
            }

            int separator = line.indexOf('=');

            if (separator <= 0)
            {
                continue;
            }

            String key = line.substring(0, separator).trim();

            if (key.startsWith(CATEGORY_PREFIX))
            {
                result.putIfAbsent(key, domain);
            }
        }
    }

    private static List<String> localeCandidates(Minecraft mc)
    {
        Set<String> locales = new LinkedHashSet<>();

        try
        {
            locales.add(mc.getLanguageManager().getCurrentLanguage().getLanguageCode() + ".lang");
        }
        catch (Exception ignored)
        {
            // 语言管理器还没初始化，用默认
        }

        locales.add("en_us.lang");
        locales.add("en_US.lang");

        return new ArrayList<>(locales);
    }
}
