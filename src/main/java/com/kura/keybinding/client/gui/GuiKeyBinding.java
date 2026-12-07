package com.kura.keybinding.client.gui;

import java.io.IOException;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * 按键绑定界面。当前是左右两栏布局的骨架：
 * 左侧窄栏（将来的按键列表）+ 右侧宽栏（将来的详情），底部一个 Done。
 * 观感对齐原版「Mods 列表」：左边一条深色列表，右边文字直接压在暗化的背景上。
 */
@SideOnly(Side.CLIENT)
public class GuiKeyBinding extends GuiScreen
{
    private static final int BTN_DONE = 0;

    /** 内容区外边距：上面留给标题，下面留给 Done，左右留一点白。 */
    private static final int MARGIN_TOP = 40;
    private static final int MARGIN_BOTTOM = 40;
    private static final int MARGIN_SIDE = 10;

    /** 左右两栏之间的空隙。 */
    private static final int GAP = 8;

    /** 左栏宽度的取值区间；右栏至少要留 RIGHT_MIN，窗口再小也不能被挤没。 */
    private static final int LEFT_MIN = 100;
    private static final int LEFT_MAX = 160;
    private static final int RIGHT_MIN = 120;

    /** 打开这个界面的父界面（原版 Options 或 Mods 列表），关闭时回退给它。 */
    private final GuiScreen parent;

    // ---- 布局坐标：全部在 initGui 里算好，drawScreen 只负责用 ----
    private int paneTop;
    private int paneBottom;
    private int listLeft;
    private int listRight;
    private int detailLeft;
    private int detailRight;

    public GuiKeyBinding(GuiScreen parent)
    {
        this.parent = parent;
    }

    @Override
    public void initGui()
    {
        // 1.12.2 的 GuiScreen 不会替你清空 buttonList，重写 initGui 必须自己清
        this.buttonList.clear();

        this.buttonList.add(new GuiButton(BTN_DONE,
                this.width / 2 - 100, this.height - 27, 200, 20,
                I18n.format("gui.done")));

        // 上下边界：夹在标题和 Done 之间
        this.paneTop = MARGIN_TOP;
        this.paneBottom = this.height - MARGIN_BOTTOM;

        int contentLeft = MARGIN_SIDE;
        int contentRight = this.width - MARGIN_SIDE;
        int contentWidth = contentRight - contentLeft;

        // 左栏宽度做三次收敛：
        //   1) 先取内容区的 1/4，让左右比例接近 1:3
        //   2) 夹到 [LEFT_MIN, LEFT_MAX]，避免窗口很宽时左栏跟着变胖
        //   3) 再保证右栏不小于 RIGHT_MIN，避免窗口很窄时右栏消失
        int listWidth = contentWidth / 4;
        listWidth = Math.max(LEFT_MIN, Math.min(LEFT_MAX, listWidth));
        listWidth = Math.min(listWidth, contentWidth - GAP - RIGHT_MIN);

        this.listLeft = contentLeft;
        this.listRight = contentLeft + listWidth;
        this.detailLeft = this.listRight + GAP;
        this.detailRight = contentRight;
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks)
    {
        this.drawDefaultBackground();

        this.drawCenteredString(this.fontRenderer, I18n.format("gui.keybinding.title"),
                this.width / 2, 16, 0xFFFFFF);

        // 左栏：原版滚动列表那套深色渐变底 + 1px 描边
        this.drawListBackground(this.listLeft, this.paneTop, this.listRight, this.paneBottom);

        // 左栏标题、空列表占位
        this.drawString(this.fontRenderer, I18n.format("gui.keybinding.pane.left"),
                this.listLeft + 6, this.paneTop + 6, 0xFFFFFF);
        this.drawCenteredString(this.fontRenderer, I18n.format("gui.keybinding.list.empty"),
                (this.listLeft + this.listRight) / 2,
                (this.paneTop + this.paneBottom) / 2, 0x707070);

        // 右栏：原版 Mods 列表右侧是不画底板的，文字直接落在暗化背景上
        this.drawString(this.fontRenderer, I18n.format("gui.keybinding.pane.right"),
                this.detailLeft, this.paneTop + 2, 0xFFFFFF);
        this.drawString(this.fontRenderer, I18n.format("gui.keybinding.hint"),
                this.detailLeft, this.paneTop + 2 + this.fontRenderer.FONT_HEIGHT + 4, 0x909090);

        // 按钮画在最后一步，才不会被面板盖住
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    /**
     * 画一栏「滚动列表」的底板：深灰渐变 + 1px 黑边。
     * 颜色取自原版 GuiSlot#drawBackground 用的那两个 ARGB 值。
     */
    private void drawListBackground(int left, int top, int right, int bottom)
    {
        this.drawGradientRect(left, top, right, bottom, 0xC0101010, 0xD0101010);

        // drawRect 的 right/bottom 是开区间，所以右边和下边的线要从 right-1 / bottom-1 起画
        this.drawRect(left, top, right, top + 1, 0xFF000000);
        this.drawRect(left, bottom - 1, right, bottom, 0xFF000000);
        this.drawRect(left, top, left + 1, bottom, 0xFF000000);
        this.drawRect(right - 1, top, right, bottom, 0xFF000000);
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException
    {
        if (button.id == BTN_DONE)
        {
            this.mc.displayGuiScreen(this.parent);
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException
    {
        // ESC：回到父界面，而不是直接回游戏
        if (keyCode == 1)
        {
            this.mc.displayGuiScreen(this.parent);
            return;
        }

        super.keyTyped(typedChar, keyCode);
    }

    @Override
    public void onGuiClosed()
    {
        // 后面在这里把改动写进配置文件
    }
}
