package com.kura.betterkeybinding.proxy;

import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;

/**
 * 服务端也会加载的代理。所有 GUI 相关内容都不能出现在这个类里，
 * 否则专用服务器会在类加载阶段就崩掉。
 */
public class CommonProxy
{
    public void preInit(FMLPreInitializationEvent event)
    {
    }

    public void init(FMLInitializationEvent event)
    {
    }
}
