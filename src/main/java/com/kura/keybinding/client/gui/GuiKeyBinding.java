package com.kura.keybinding.client.gui;

import com.kura.keybinding.client.keybind.KeyBindingCategory;
import com.kura.keybinding.client.keybind.KeyBindingGroups;
import com.kura.keybinding.client.keybind.KeyBindingSource;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.client.settings.IKeyConflictContext;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.client.settings.KeyModifier;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/**
 * 按键绑定界面（面向多 mod 环境）。
 *
 * <p>左栏是分层索引：顶层 = 来源（资源域 / modid，原版算 minecraft），
 * 来源下有子分类时缩进列出（例如原版的 Movement / Gameplay / ...）。
 * 点顶层节点 → 右栏按分类分组显示（带分组标题）；点子分类 → 右栏只显示该分类。
 */
@SideOnly(Side.CLIENT)
public class GuiKeyBinding extends GuiScreen
{
    private static final int BTN_DONE = 0;
    private static final int BTN_CHANGE = 1;
    private static final int BTN_RESET = 2;

    /** 右栏底部操作条的高度（放两个按钮）。 */
    private static final int ACTION_BAR_HEIGHT = 26;

    /** 内容区外边距：上面留给标题，下面留给 Done，左右留一点白。 */
    private static final int MARGIN_TOP = 40;
    private static final int MARGIN_BOTTOM = 40;
    private static final int MARGIN_SIDE = 10;

    /** 左右两栏之间的空隙。 */
    private static final int GAP = 8;

    /** 左栏宽度的取值区间；右栏至少要留 RIGHT_MIN。 */
    private static final int LEFT_MIN = 100;
    private static final int LEFT_MAX = 160;
    private static final int RIGHT_MIN = 120;

    /** 面板顶部标题条的高度，行列表从这里往下开始。 */
    private static final int HEADER_HEIGHT = 18;

    /** 子分类相对父节点的缩进（像素）。 */
    private static final int CHILD_INDENT = 10;

    /** 打开这个界面的父界面（原版 Options 或 Mods 列表），关闭时回退给它。 */
    private final GuiScreen parent;

    private final ScrollPane sourcePane = new ScrollPane();
    private final ScrollPane bindingPane = new ScrollPane();

    private List<KeyBindingSource> sources = new ArrayList<>();
    private List<ScrollPane.Row> sourceRows = new ArrayList<>();
    private List<ScrollPane.Row> bindingRows = new ArrayList<>();

    private KeyBindingSource selectedSource;
    private KeyBindingCategory selectedCategory;
    private KeyBinding selectedBinding;

    /** 正在等待新按键的目标；非 null 表示处于捕获模式。 */
    private KeyBinding pending;

    private GuiButton btnChange;
    private GuiButton btnReset;

    /** 已展开的来源 id；默认全部收起，点一下父节点才展开。 */
    private final Set<String> expandedSources = new HashSet<>();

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

        // 左栏 = 内容区的 1/4，再夹到 [LEFT_MIN, LEFT_MAX]，最后保证右栏不小于 RIGHT_MIN
        int listWidth = contentWidth / 4;
        listWidth = Math.max(LEFT_MIN, Math.min(LEFT_MAX, listWidth));
        listWidth = Math.min(listWidth, contentWidth - GAP - RIGHT_MIN);

        this.listLeft = contentLeft;
        this.listRight = contentLeft + listWidth;
        this.detailLeft = this.listRight + GAP;
        this.detailRight = contentRight;

        int rowsTop = this.paneTop + HEADER_HEIGHT;
        int rowsHeight = this.paneBottom - rowsTop - 1;

        this.sourcePane.setBounds(this.listLeft + 1, rowsTop,
                this.listRight - this.listLeft - 2, rowsHeight);
        // 右栏底部留一条操作条给「修改按键 / 恢复默认」
        this.bindingPane.setBounds(this.detailLeft, rowsTop,
                this.detailRight - this.detailLeft, rowsHeight - ACTION_BAR_HEIGHT);

        int actionWidth = Math.min(100, (this.detailRight - this.detailLeft - 18) / 2);
        int actionY = this.paneBottom - 22;

        this.btnChange = new GuiButton(BTN_CHANGE, this.detailLeft + 6, actionY, actionWidth, 20,
                I18n.format("gui.keybinding.change"));
        this.btnReset = new GuiButton(BTN_RESET, this.detailLeft + 6 + actionWidth + 6, actionY,
                actionWidth, 20, I18n.format("gui.keybinding.reset"));

        this.buttonList.add(this.btnChange);
        this.buttonList.add(this.btnReset);

        // 窗口缩放 / 改 GUI Scale 会重建，尽量保留原来的选择
        String previousSourceId = this.selectedSource == null ? null : this.selectedSource.getId();
        String previousCategoryId = this.selectedCategory == null ? null : this.selectedCategory.getId();

        this.sources = KeyBindingGroups.build(this.mc);

        KeyBindingSource source = this.findSource(previousSourceId);

        if (source == null && !this.sources.isEmpty())
        {
            source = this.sources.get(0);
        }

        KeyBindingCategory category = null;

        if (source != null && previousCategoryId != null)
        {
            for (KeyBindingCategory candidate : source.getCategories())
            {
                if (candidate.getId().equals(previousCategoryId))
                {
                    category = candidate;
                    break;
                }
            }
        }

        this.applySelection(source, category);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks)
    {
        this.drawDefaultBackground();

        this.drawCenteredString(this.fontRenderer, I18n.format("gui.keybinding.title"),
                this.width / 2, 16, 0xFFFFFF);

        // 两个面板：深色渐变底 + 1px 描边
        this.drawListBackground(this.listLeft, this.paneTop, this.listRight, this.paneBottom);
        this.drawListBackground(this.detailLeft, this.paneTop, this.detailRight, this.paneBottom);

        // 面板标题条
        this.drawString(this.fontRenderer, I18n.format("gui.keybinding.pane.left"),
                this.listLeft + 6, this.paneTop + 6, 0xFFFFFF);

        this.drawString(this.fontRenderer, this.fit(this.rightTitle(), this.detailRight - this.detailLeft - 10),
                this.detailLeft + 5, this.paneTop + 6, 0xFFFFFF);

        int headerLine = this.paneTop + HEADER_HEIGHT - 1;
        this.drawRect(this.listLeft + 1, headerLine, this.listRight - 1, headerLine + 1, 0x50FFFFFF);
        this.drawRect(this.detailLeft + 1, headerLine, this.detailRight - 1, headerLine + 1, 0x50FFFFFF);

        // 操作条上方的分隔线
        int actionLine = this.paneBottom - ACTION_BAR_HEIGHT - 1;
        this.drawRect(this.detailLeft + 4, actionLine, this.detailRight - 4, actionLine + 1, 0x40FFFFFF);

        // 行列表
        this.sourcePane.draw(this.mc, mouseX, mouseY);
        this.bindingPane.draw(this.mc, mouseX, mouseY);

        if (this.bindingPane.isEmpty())
        {
            String hint = this.selectedSource == null
                    ? I18n.format("gui.keybinding.hint")
                    : I18n.format("gui.keybinding.list.empty");

            this.drawCenteredString(this.fontRenderer, hint,
                    (this.detailLeft + this.detailRight) / 2,
                    (this.paneTop + this.paneBottom) / 2, 0x707070);
        }

        // 按钮画在最后一步，才不会被面板盖住
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException
    {
        if (this.pending != null)
        {
            // 捕获中：不允许改选中目标，否则会悄悄换掉 pending 的对象；按钮仍然可点
            super.mouseClicked(mouseX, mouseY, mouseButton);
            return;
        }

        if (mouseButton == 0)
        {
            int sourceIndex = this.sourcePane.indexAt(mouseX, mouseY);

            if (sourceIndex >= 0 && sourceIndex < this.sourceRows.size())
            {
                Object tag = this.sourceRows.get(sourceIndex).tag;

                if (tag instanceof KeyBindingSource)
                {
                    KeyBindingSource source = (KeyBindingSource) tag;
                    this.toggleExpanded(source);
                    this.applySelection(source, null);
                    return;
                }

                if (tag instanceof KeyBindingCategory)
                {
                    KeyBindingCategory category = (KeyBindingCategory) tag;
                    this.applySelection(this.findSource(category.getSourceId()), category);
                    return;
                }
            }

            int bindingIndex = this.bindingPane.indexAt(mouseX, mouseY);

            if (bindingIndex >= 0 && bindingIndex < this.bindingRows.size())
            {
                Object tag = this.bindingRows.get(bindingIndex).tag;

                if (tag instanceof KeyBinding)
                {
                    this.bindingPane.setSelected(bindingIndex);
                    this.selectedBinding = (KeyBinding) tag;
                    // 选中变了就得刷新按钮可用性，否则按钮会一直停在初始的禁用状态
                    this.updateActionButtons();
                    return;
                }
            }
        }

        super.mouseClicked(mouseX, mouseY, mouseButton);
    }

    @Override
    public void handleMouseInput() throws IOException
    {
        super.handleMouseInput();

        int dWheel = Mouse.getEventDWheel();

        if (dWheel == 0 || this.mc.currentScreen != this)
        {
            return;
        }

        int mouseX = Mouse.getEventX() * this.width / this.mc.displayWidth;
        int mouseY = this.height - Mouse.getEventY() * this.height / this.mc.displayHeight - 1;

        if (this.sourcePane.contains(mouseX, mouseY))
        {
            this.sourcePane.scrollByWheel(dWheel);
        }
        else if (this.bindingPane.contains(mouseX, mouseY))
        {
            this.bindingPane.scrollByWheel(dWheel);
        }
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

    /** 左栏行：来源 + （分类数 > 1 且已展开时）缩进的子分类。 */
    private void rebuildSourceRows()
    {
        this.sourceRows = new ArrayList<>();

        for (KeyBindingSource source : this.sources)
        {
            boolean expandable = source.getCategories().size() > 1;
            boolean expanded = expandable && this.expandedSources.contains(source.getId());

            this.sourceRows.add(expandable
                    ? ScrollPane.Row.node(source.getDisplayName(), "(" + source.total() + ")",
                            0, expanded, source)
                    : ScrollPane.Row.item(source.getDisplayName(), "(" + source.total() + ")", 0, source));

            if (expanded)
            {
                for (KeyBindingCategory category : source.getCategories())
                {
                    this.sourceRows.add(ScrollPane.Row.item(category.getDisplayName(),
                            "(" + category.size() + ")", CHILD_INDENT, category));
                }
            }
        }

        this.sourcePane.setRows(this.sourceRows);
    }

    /** 点父节点时切换展开状态；没有子节点的来源不响应。 */
    private void toggleExpanded(KeyBindingSource source)
    {
        if (source.getCategories().size() <= 1)
        {
            return;
        }

        // add 返回 false 说明本来就在集合里 → 移除，即收起
        if (!this.expandedSources.add(source.getId()))
        {
            this.expandedSources.remove(source.getId());
        }
    }

    /** 右栏行：选中分类时只有该分类；选中来源时按分类分组并加标题。 */
    private void rebuildBindingRows(boolean resetScroll)
    {
        this.bindingRows = new ArrayList<>();
        Set<KeyBinding> conflicts = this.collectConflicts();

        if (this.selectedSource != null)
        {
            if (this.selectedCategory != null)
            {
                this.appendBindingRows(this.selectedCategory, conflicts);
            }
            else
            {
                boolean withHeaders = this.selectedSource.getCategories().size() > 1;

                for (KeyBindingCategory category : this.selectedSource.getCategories())
                {
                    if (withHeaders)
                    {
                        this.bindingRows.add(ScrollPane.Row.header(category.getDisplayName()));
                    }

                    this.appendBindingRows(category, conflicts);
                }
            }
        }

        this.bindingPane.setRows(this.bindingRows);

        if (resetScroll)
        {
            this.bindingPane.setScroll(0);
        }
    }

    private void appendBindingRows(KeyBindingCategory category, Set<KeyBinding> conflicts)
    {
        for (KeyBinding binding : category.getBindings())
        {
            boolean capturing = binding == this.pending;

            String keyName = capturing
                    ? "> " + I18n.format("gui.keybinding.presskey") + " <"
                    : GameSettings.getKeyDisplayString(binding.getKeyCode());

            String label = I18n.format(binding.getKeyDescription());

            if (capturing)
            {
                this.bindingRows.add(ScrollPane.Row.item(label, keyName, 0, binding, 0xFFFF55));
            }
            else if (conflicts.contains(binding))
            {
                // 冲突行：整行底色 + 左侧红条，比只改键名颜色显眼
                this.bindingRows.add(ScrollPane.Row.warning(label, keyName, 0, binding));
            }
            else
            {
                this.bindingRows.add(ScrollPane.Row.item(label, keyName, 0, binding));
            }
        }
    }

    /** 与同一按键 + 同一修饰键 + 冲突上下文重叠的其它绑定（跨来源，含原版）。 */
    private Set<KeyBinding> collectConflicts()
    {
        Set<KeyBinding> conflicts = new HashSet<>();
        KeyBinding[] all = this.mc.gameSettings.keyBindings;

        for (int i = 0; i < all.length; i++)
        {
            KeyBinding first = all[i];

            if (first.getKeyCode() == Keyboard.KEY_NONE)
            {
                continue;
            }

            for (int j = i + 1; j < all.length; j++)
            {
                KeyBinding second = all[j];

                if (first.getKeyCode() != second.getKeyCode())
                {
                    continue;
                }

                if (!sameModifier(first, second) || !contextsConflict(first, second))
                {
                    continue;
                }

                // 成对比较，双方一起记入 —— 不再依赖 conflicts() 的对称性
                conflicts.add(first);
                conflicts.add(second);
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

    private void applySelection(KeyBindingSource source, KeyBindingCategory category)
    {
        this.selectedSource = source;
        this.selectedCategory = category;
        this.selectedBinding = null;

        // 选中子分类时必须让父节点展开，否则行列表里找不到这一行（例如缩放窗口后恢复选择）
        if (source != null && category != null && source.getCategories().size() > 1)
        {
            this.expandedSources.add(source.getId());
        }

        this.rebuildBindingRows(true);
        this.bindingPane.setSelected(-1);
        // 展开状态可能刚变过，左栏行要跟着重建，再按新的行下标同步高亮
        this.rebuildSourceRows();
        this.syncSourceSelection();
        this.updateActionButtons();
    }

    /** 改键/重置后：刷新键名、冲突色，并把选中态还原到同一行。 */
    private void onBindingChanged()
    {
        this.rebuildBindingRows(false);
        this.syncBindingSelection();
        this.updateActionButtons();
    }

    /** 重建右栏行之后，按 selectedBinding 找回行下标（行集合可能变了）。 */
    private void syncBindingSelection()
    {
        int index = -1;

        if (this.selectedBinding != null)
        {
            for (int i = 0; i < this.bindingRows.size(); i++)
            {
                if (this.bindingRows.get(i).tag == this.selectedBinding)
                {
                    index = i;
                    break;
                }
            }
        }

        this.bindingPane.setSelected(index);
    }

    private void updateActionButtons()
    {
        boolean hasSelection = this.selectedBinding != null;
        boolean idle = this.pending == null;

        if (this.btnChange != null)
        {
            this.btnChange.enabled = hasSelection && idle;
            this.btnChange.displayString = this.pending != null
                    ? I18n.format("gui.keybinding.presskey")
                    : I18n.format("gui.keybinding.change");
        }

        if (this.btnReset != null)
        {
            this.btnReset.enabled = hasSelection && idle;
        }
    }

    /** 把左栏的高亮同步到当前选中的节点（分类优先，因为它是更具体的选择）。 */
    private void syncSourceSelection()
    {
        int index = -1;

        for (int i = 0; i < this.sourceRows.size(); i++)
        {
            Object tag = this.sourceRows.get(i).tag;

            if (this.selectedCategory != null ? tag == this.selectedCategory : tag == this.selectedSource)
            {
                index = i;
                break;
            }
        }

        this.sourcePane.setSelected(index);
    }

    private String rightTitle()
    {
        if (this.selectedSource == null)
        {
            return I18n.format("gui.keybinding.pane.right");
        }

        if (this.selectedCategory == null)
        {
            return this.selectedSource.getDisplayName();
        }

        return this.selectedSource.getDisplayName() + " / " + this.selectedCategory.getDisplayName();
    }

    private KeyBindingSource findSource(String id)
    {
        if (id == null)
        {
            return null;
        }

        for (KeyBindingSource source : this.sources)
        {
            if (source.getId().equals(id))
            {
                return source;
            }
        }

        return null;
    }

    private String fit(String text, int maxWidth)
    {
        if (maxWidth <= 0 || this.fontRenderer.getStringWidth(text) <= maxWidth)
        {
            return text;
        }

        return this.fontRenderer.trimStringToWidth(text, Math.max(0, maxWidth - 6)) + "...";
    }

    public List<KeyBindingSource> getSources()
    {
        return this.sources;
    }

    public KeyBindingSource getSelectedSource()
    {
        return this.selectedSource;
    }

    public KeyBindingCategory getSelectedCategory()
    {
        return this.selectedCategory;
    }

    public KeyBinding getSelectedBinding()
    {
        return this.selectedBinding;
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException
    {
        if (button.id == BTN_DONE)
        {
            this.mc.displayGuiScreen(this.parent);
            return;
        }

        if (button.id == BTN_CHANGE)
        {
            if (this.selectedBinding != null && this.pending == null)
            {
                this.pending = this.selectedBinding;
                this.onBindingChanged();
            }

            return;
        }

        if (button.id == BTN_RESET)
        {
            if (this.selectedBinding != null && this.pending == null)
            {
                this.applyDefault(this.selectedBinding);
                this.onBindingChanged();
            }
        }
    }

    /** 恢复默认：修饰键和键码都要回默认，否则 Ctrl+K 之类会残留。 */
    private void applyDefault(KeyBinding binding)
    {
        binding.setKeyModifierAndCode(binding.getKeyModifierDefault(), binding.getKeyCodeDefault());
        this.mc.gameSettings.setOptionKeyBinding(binding, binding.getKeyCodeDefault());
        KeyBinding.resetKeyBindingArrayAndHash();
        KeyBinding.unPressAllKeys();
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException
    {
        // 捕获模式：吞掉这一次按键，写入绑定后立刻返回
        if (this.pending != null)
        {
            int code = keyCode;

            if (code == Keyboard.KEY_ESCAPE)
            {
                code = Keyboard.KEY_NONE;          // ESC = 解绑，而不是关界面
            }
            else if (code == 0 && typedChar > 0)
            {
                code = typedChar + 256;            // 原版对"只有字符没有键码"的处理
            }

            this.pending.setKeyModifierAndCode(KeyModifier.getActiveModifier(), code);
            this.mc.gameSettings.setOptionKeyBinding(this.pending, code);
            KeyBinding.resetKeyBindingArrayAndHash();
            KeyBinding.unPressAllKeys();

            this.pending = null;
            this.onBindingChanged();
            return;
        }

        // 非捕获态：ESC 回到父界面，而不是直接回游戏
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
        // 别把捕获状态带出界面；改动在 setOptionKeyBinding 里已经写过一次，这里兜底再存一次
        this.pending = null;

        if (this.mc != null && this.mc.gameSettings != null)
        {
            this.mc.gameSettings.saveOptions();
        }
    }
}
