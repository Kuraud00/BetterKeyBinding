package com.kura.betterkeybinding;

import com.kura.betterkeybinding.proxy.CommonProxy;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.SidedProxy;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import org.apache.logging.log4j.Logger;

// guiFactory: 让 Forge 在「Mods 列表」里自动挂一个 Config 按钮，指向同一个界面
@Mod(modid = BetterKeyBinding.MODID,
        name = BetterKeyBinding.NAME,
        version = BetterKeyBinding.VERSION,
        useMetadata = true,
        guiFactory = "com.kura.betterkeybinding.client.gui.KeyBindingGuiFactory")
public class BetterKeyBinding
{
    public static final String MODID = "betterkeybinding";
    public static final String NAME = "Better Key Binding";
    public static final String VERSION = "1.0";

    @SidedProxy(clientSide = "com.kura.betterkeybinding.proxy.ClientProxy",
            serverSide = "com.kura.betterkeybinding.proxy.CommonProxy")
    public static CommonProxy proxy;

    private static Logger logger;

    public static Logger logger()
    {
        return logger;
    }

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event)
    {
        logger = event.getModLog();
        proxy.preInit(event);
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event)
    {
        proxy.init(event);
    }
}
