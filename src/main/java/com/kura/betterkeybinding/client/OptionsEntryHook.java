package com.kura.betterkeybinding.client;

import com.kura.betterkeybinding.client.gui.GuiKeyBinding;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiOptions;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * 往原版「选项」界面里挂一个入口按钮。
 *
 * <p>依据：Forge 1.12.2 在 {@code GuiScreen#setWorldAndResolution} 里先发
 * {@code InitGuiEvent.Pre}，再调 {@code initGui()}，最后发
 * {@code InitGuiEvent.Post}。Post 的类注释原话是
 * "This event fires right after GuiScreen#initGui(). This is a good place to
 * alter a GuiScreen's component layout if desired."，所以在这里往
 * {@code getButtonList()} 里加按钮是官方认可的用法。
 */
@SideOnly(Side.CLIENT)
public final class OptionsEntryHook
{
    /** 原版选项界面已用掉 100~110 和 200，取个大一点的避免撞车。 */
    private static final int BUTTON_ID = 1000;

    private OptionsEntryHook()
    {
    }

    @SubscribeEvent
    public static void onInitGuiPost(GuiScreenEvent.InitGuiEvent.Post event)
    {
        if (!(event.getGui() instanceof GuiOptions))
        {
            return;
        }

        // 防御：同一个界面被重复初始化时不要叠按钮
        for (GuiButton button : event.getButtonList())
        {
            if (button.id == BUTTON_ID)
            {
                return;
            }
        }

        GuiScreen gui = event.getGui();

        // 1.12.2 原版选项界面的实际布局（反编译确认）：
        //   选项网格  y = height/6 - 12 + 24*i
        //   Skin/Sounds      height/6 + 42
        //   Video/Controls   height/6 + 66
        //   Language/Chat    height/6 + 90
        //   ResourcePacks/Snooper  height/6 + 114
        //   Done(200)        height/6 + 168
        // 138 这行在原版里是空的，正好塞一个和上面同样尺寸的按钮，且不需要 clamp。
        int x = gui.width / 2 - 155;
        int y = gui.height / 6 + 138;

        event.getButtonList().add(new GuiButton(BUTTON_ID, x, y, 150, 20,
                I18n.format("gui.betterkeybinding.open")));
    }

    /**
     * 用 Pre 而不是 Post：Post 只在「界面没有因为 actionPerformed 被换掉」时才会触发，
     * 在这里直接 displayGuiScreen 是拿不到 Post 的。Pre 可取消，取消后原版
     * GuiScreen#actionPerformed 不会执行，也就不会对未知 id 做任何处理。
     */
    @SubscribeEvent
    public static void onActionPerformedPre(GuiScreenEvent.ActionPerformedEvent.Pre event)
    {
        if (!(event.getGui() instanceof GuiOptions))
        {
            return;
        }

        if (event.getButton().id != BUTTON_ID)
        {
            return;
        }

        event.setCanceled(true);
        Minecraft.getMinecraft().displayGuiScreen(new GuiKeyBinding(event.getGui()));
    }
}
