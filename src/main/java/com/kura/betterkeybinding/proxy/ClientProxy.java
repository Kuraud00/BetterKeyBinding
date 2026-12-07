package com.kura.betterkeybinding.proxy;

import com.kura.betterkeybinding.client.OptionsEntryHook;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
public class ClientProxy extends CommonProxy
{
    @Override
    public void preInit(FMLPreInitializationEvent event)
    {
        // 静态事件处理器：注册的是 Class 本身，不是实例
        MinecraftForge.EVENT_BUS.register(OptionsEntryHook.class);
    }

    @Override
    public void init(FMLInitializationEvent event)
    {
    }
}
