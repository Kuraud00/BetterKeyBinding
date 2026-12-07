package com.kura.betterkeybinding.client.gui;

import com.kura.betterkeybinding.client.keybind.BindingIndex;
import com.kura.betterkeybinding.client.keybind.FuzzyMatcher;
import com.kura.betterkeybinding.client.keybind.KeyBindingCategory;
import com.kura.betterkeybinding.client.keybind.KeyBindingGroups;
import com.kura.betterkeybinding.client.keybind.KeyBindingSource;
import com.kura.betterkeybinding.client.keybind.KeyText;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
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
 *
 * <p>两个搜索的作用范围不同，控件位置也不同：
 * <ul>
 *   <li>左栏标题下的输入框是「筛选」——只过滤左栏这棵树，范围就是这一栏；</li>
 *   <li>顶部工具栏里的「全局按键」是「搜索」——查全游戏所有绑定，结果占满内容区
 *       （左栏让位），所以控件放在两栏之外的全局位置，避免让人以为它只筛右栏。</li>
 * </ul>
 */
@SideOnly(Side.CLIENT)
public class GuiKeyBinding extends GuiScreen
{
    private static final int BTN_DONE = 0;
    private static final int BTN_CHANGE = 1;
    private static final int BTN_RESET = 2;
    private static final int BTN_CAPTURE = 3;
    private static final int BTN_BACK = 4;

    /** 右栏底部操作条的高度（放按钮）。 */
    private static final int ACTION_BAR_HEIGHT = 26;

    /** 内容区外边距：上面留给标题 / 工具栏，下面留给 Done，左右留一点白。 */
    private static final int MARGIN_TOP = 40;
    private static final int MARGIN_BOTTOM = 40;
    private static final int MARGIN_SIDE = 10;

    /** 左右两栏之间的空隙。 */
    private static final int GAP = 8;

    /** 左栏宽度的取值区间；右栏至少要留 RIGHT_MIN。 */
    private static final int LEFT_MIN = 100;
    private static final int LEFT_MAX = 160;
    private static final int RIGHT_MIN = 120;

    /** 浏览模式下标题区高度：标题行 + 左栏筛选框。 */
    private static final int BROWSE_HEADER = 38;

    /** 搜索结果模式只有一个标题行。 */
    private static final int SEARCH_HEADER = 18;

    /** 子分类相对父节点的缩进（像素）。 */
    private static final int CHILD_INDENT = 10;

    /** 顶部工具栏：按钮高 20，输入框高 16，垂直居中。 */
    private static final int TOOLBAR_Y = 10;
    private static final int FIELD_HEIGHT = 16;
    private static final int CAPTURE_WIDTH = 44;

    /** 打开这个界面的父界面（原版 Options 或 Mods 列表），关闭时回退给它。 */
    private final GuiScreen parent;

    private final ScrollPane sourcePane = new ScrollPane();
    private final ScrollPane bindingPane = new ScrollPane();

    private List<KeyBindingSource> sources = new ArrayList<>();
    private List<KeyBindingSource> visibleSources = new ArrayList<>();
    private BindingIndex index = BindingIndex.build(new ArrayList<>());

    private List<ScrollPane.Row> sourceRows = new ArrayList<>();
    private List<ScrollPane.Row> bindingRows = new ArrayList<>();

    private KeyBindingSource selectedSource;
    private KeyBindingCategory selectedCategory;
    private KeyBinding selectedBinding;

    /** 正在等待新按键的目标；非 null 表示处于「改键」捕获模式。 */
    private KeyBinding pending;

    /** 正在等待按键来填充搜索框；与 pending 互斥。 */
    private boolean capturingSearchKey;

    private GuiButton btnChange;
    private GuiButton btnReset;
    private GuiButton btnCapture;
    private GuiButton btnBack;

    /** 已展开的来源 id；默认全部收起，点一下父节点才展开。 */
    private final Set<String> expandedSources = new HashSet<>();

    // ---- 搜索状态：文本单独存一份，重建 GuiTextField 时用它恢复 ----
    private String keyQuery = "";
    private String modQuery = "";
    private String appliedKeyQuery = "";
    private boolean keySearchActive;
    private int keyResultCount;
    private boolean keySearchFocused;
    private boolean modSearchFocused;

    private GuiTextField keySearch;
    private GuiTextField modFilter;

    /** 改键后原结果消失时的一行提示，几秒后自动过期。 */
    private String statusText;
    private long statusExpiry;

    // ---- 布局坐标：全部在 layout() 里算好，drawScreen 只负责用 ----
    private int paneTop;
    private int paneBottom;
    private int headerHeight;
    private int listLeft;
    private int listRight;
    private int detailLeft;
    private int detailRight;

    private int keyFieldX;
    private int keyFieldY;
    private int keyFieldW;
    private int modFieldX;
    private int modFieldY;
    private int modFieldW;

    private int captureX;
    private int captureY;

    private int actionX;
    private int actionY;
    private int actionWidth;

    public GuiKeyBinding(GuiScreen parent)
    {
        this.parent = parent;
    }

    @Override
    public void initGui()
    {
        // 1.12.2 的 GuiScreen 不会替你清空 buttonList，重写 initGui 必须自己清
        this.buttonList.clear();

        this.keySearchActive = !this.keyQuery.trim().isEmpty();
        this.appliedKeyQuery = this.keyQuery.trim();
        this.keyResultCount = 0;

        this.sources = KeyBindingGroups.build(this.mc);
        this.index = BindingIndex.build(this.sources);
        this.visibleSources = this.computeVisibleSources();

        this.layout();
        this.createButtons();

        // 窗口缩放 / 改 GUI Scale 会重建，尽量保留原来的选择
        String previousSourceId = this.selectedSource == null ? null : this.selectedSource.getId();
        String previousCategoryId = this.selectedCategory == null ? null : this.selectedCategory.getId();

        KeyBindingSource source = this.findSource(previousSourceId);

        if (source == null || !this.visibleSources.contains(source))
        {
            source = this.visibleSources.isEmpty() ? null : this.visibleSources.get(0);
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

    /** 布局随时可能因为「进入 / 退出搜索」重算，所以按钮单独创建，重算时只挪位置。 */
    private void createButtons()
    {
        this.buttonList.add(new GuiButton(BTN_DONE,
                this.width / 2 - 100, this.height - 27, 200, 20,
                I18n.format("gui.done")));

        this.btnChange = new GuiButton(BTN_CHANGE, 0, 0, this.actionWidth, 20,
                I18n.format("gui.betterkeybinding.change"));
        this.btnReset = new GuiButton(BTN_RESET, 0, 0, this.actionWidth, 20,
                I18n.format("gui.betterkeybinding.reset"));
        this.btnBack = new GuiButton(BTN_BACK, 0, 0, this.actionWidth, 20,
                I18n.format("gui.betterkeybinding.search.back"));
        this.btnCapture = new GuiButton(BTN_CAPTURE, 0, 0, CAPTURE_WIDTH, 20,
                I18n.format("gui.betterkeybinding.search.capture"));

        this.buttonList.add(this.btnChange);
        this.buttonList.add(this.btnReset);
        this.buttonList.add(this.btnBack);
        this.buttonList.add(this.btnCapture);

        this.applyButtonLayout();
        this.updateActionButtons();
    }

    /**
     * 重算所有几何量并重建输入框。
     *
     * <p>GuiTextField 的宽高只能在构造时给，所以每次布局变化都重建一次；
     * 文本和焦点存在字段里，重建不会丢。
     */
    private void layout()
    {
        boolean keyFocus = this.keySearchFocused;
        boolean modFocus = this.modSearchFocused && !this.keySearchActive;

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

        int browseDetailWidth = Math.max(0, contentRight - (this.listRight + GAP));

        // 搜索时右栏吃满内容区，左栏让位
        this.detailLeft = this.keySearchActive ? contentLeft : this.listRight + GAP;
        this.detailRight = contentRight;
        this.headerHeight = this.keySearchActive ? SEARCH_HEADER : BROWSE_HEADER;

        int rowsTop = this.paneTop + this.headerHeight;
        int rowsHeight = this.paneBottom - rowsTop - 1;

        this.sourcePane.setBounds(this.listLeft + 1, rowsTop,
                Math.max(0, this.listRight - this.listLeft - 2), Math.max(0, rowsHeight));
        this.bindingPane.setBounds(this.detailLeft + 1, rowsTop,
                Math.max(0, this.detailRight - this.detailLeft - 2),
                Math.max(0, rowsHeight - ACTION_BAR_HEIGHT));

        // 工具栏只跟屏幕宽度有关，两种模式下位置一致
        this.captureX = contentRight - CAPTURE_WIDTH;
        this.captureY = TOOLBAR_Y;
        this.keyFieldW = Math.min(180, Math.max(90, this.width / 3));
        this.keyFieldX = this.captureX - 6 - this.keyFieldW;
        this.keyFieldY = TOOLBAR_Y + 2;

        this.modFieldX = this.listLeft + 5;
        this.modFieldY = this.paneTop + 20;
        this.modFieldW = Math.max(20, this.listRight - this.listLeft - 10);

        // 三个按钮的槽位宽度按「较窄的浏览模式」算：两种模式下宽高一致，切换时只挪位置
        this.actionWidth = Math.max(40, Math.min(100, (browseDetailWidth - 24) / 3));
        this.actionX = this.detailLeft + 6;
        this.actionY = this.paneBottom - 22;

        this.keySearch = this.createField(0, this.keyFieldX, this.keyFieldY, this.keyFieldW,
                FIELD_HEIGHT, this.keyQuery, keyFocus);
        this.modFilter = this.createField(1, this.modFieldX, this.modFieldY, this.modFieldW,
                FIELD_HEIGHT, this.modQuery, modFocus);

        this.applyButtonLayout();
    }

    private GuiTextField createField(int id, int x, int y, int width, int height, String text, boolean focused)
    {
        GuiTextField field = new GuiTextField(id, this.fontRenderer, x, y, width, height);
        field.setEnableBackgroundDrawing(false);
        field.setMaxStringLength(48);
        field.setText(text == null ? "" : text);
        field.setCursorPosition(text == null ? 0 : text.length());
        field.setFocused(focused);
        return field;
    }

    /** 按钮重建只发生在 initGui，这里只挪位置、切显示，避免在事件循环里改动 buttonList。 */
    private void applyButtonLayout()
    {
        if (this.btnChange != null)
        {
            this.btnChange.x = this.actionX;
            this.btnChange.y = this.actionY;
        }

        if (this.btnReset != null)
        {
            this.btnReset.x = this.actionX + this.actionWidth + 6;
            this.btnReset.y = this.actionY;
        }

        if (this.btnBack != null)
        {
            this.btnBack.x = this.actionX + 2 * (this.actionWidth + 6);
            this.btnBack.y = this.actionY;
            this.btnBack.visible = this.keySearchActive;
        }

        if (this.btnCapture != null)
        {
            this.btnCapture.x = this.captureX;
            this.btnCapture.y = this.captureY;
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks)
    {
        this.drawDefaultBackground();
        this.drawToolbar();

        int headerLine = this.paneTop + this.headerHeight - 1;

        if (this.keySearchActive)
        {
            this.drawListBackground(this.detailLeft, this.paneTop, this.detailRight, this.paneBottom);

            this.drawString(this.fontRenderer,
                    this.fit(this.rightTitle(), this.detailRight - this.detailLeft - 10),
                    this.detailLeft + 6, this.paneTop + 6, 0xFFFFFF);

            this.drawRect(this.detailLeft + 1, headerLine, this.detailRight - 1, headerLine + 1, 0x50FFFFFF);

            this.bindingPane.draw(this.mc, mouseX, mouseY);

            int actionLine = this.paneBottom - ACTION_BAR_HEIGHT - 1;
            this.drawRect(this.detailLeft + 4, actionLine, this.detailRight - 4, actionLine + 1, 0x40FFFFFF);

            if (this.bindingPane.isEmpty())
            {
                this.drawCenteredString(this.fontRenderer,
                        I18n.format("gui.betterkeybinding.search.empty", this.appliedKeyQuery),
                        (this.detailLeft + this.detailRight) / 2,
                        (this.paneTop + this.paneBottom) / 2, 0x707070);
            }
        }
        else
        {
            this.drawListBackground(this.listLeft, this.paneTop, this.listRight, this.paneBottom);
            this.drawListBackground(this.detailLeft, this.paneTop, this.detailRight, this.paneBottom);

            this.drawString(this.fontRenderer,
                    this.fit(this.leftTitle(), this.listRight - this.listLeft - 10),
                    this.listLeft + 6, this.paneTop + 6, 0xFFFFFF);

            this.drawString(this.fontRenderer,
                    this.fit(this.rightTitle(), this.detailRight - this.detailLeft - 10),
                    this.detailLeft + 5, this.paneTop + 6, 0xFFFFFF);

            this.drawSearchField(this.modFilter, this.modFieldX, this.modFieldY,
                    I18n.format("gui.betterkeybinding.filter.mod"));

            this.drawRect(this.listLeft + 1, headerLine, this.listRight - 1, headerLine + 1, 0x50FFFFFF);
            this.drawRect(this.detailLeft + 1, headerLine, this.detailRight - 1, headerLine + 1, 0x50FFFFFF);

            int actionLine = this.paneBottom - ACTION_BAR_HEIGHT - 1;
            this.drawRect(this.detailLeft + 4, actionLine, this.detailRight - 4, actionLine + 1, 0x40FFFFFF);

            this.sourcePane.draw(this.mc, mouseX, mouseY);
            this.bindingPane.draw(this.mc, mouseX, mouseY);

            if (this.bindingPane.isEmpty())
            {
                String hint = this.selectedSource == null
                        ? I18n.format("gui.betterkeybinding.hint")
                        : I18n.format("gui.betterkeybinding.list.empty");

                this.drawCenteredString(this.fontRenderer, hint,
                        (this.detailLeft + this.detailRight) / 2,
                        (this.paneTop + this.paneBottom) / 2, 0x707070);
            }

            if (this.sourcePane.isEmpty() && !this.modQuery.trim().isEmpty())
            {
                this.drawCenteredString(this.fontRenderer, I18n.format("gui.betterkeybinding.filter.empty"),
                        (this.listLeft + this.listRight) / 2,
                        (this.paneTop + this.paneBottom) / 2, 0x707070);
            }
        }

        // 按钮画在最后一步，才不会被面板盖住
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    /** 顶部工具栏：标题靠左，全局按键搜索靠右；不随搜索模式变化。 */
    private void drawToolbar()
    {
        String label = I18n.format("gui.betterkeybinding.search.key");
        int labelWidth = this.fontRenderer.getStringWidth(label);
        int labelX = this.keyFieldX - 4 - labelWidth;

        int titleMax = (labelX > 4 ? labelX : this.keyFieldX) - 12 - 8;

        if (titleMax > 24)
        {
            this.drawString(this.fontRenderer, this.fit(I18n.format("gui.betterkeybinding.title"), titleMax),
                    12, 16, 0xFFFFFF);
        }

        if (labelX > 4)
        {
            this.drawString(this.fontRenderer, label, labelX, 16, 0xA0A0A0);
        }

        // 输入框不画底，加一条淡线当「这里可以点」的提示
        this.drawRect(this.keyFieldX, this.keyFieldY + FIELD_HEIGHT,
                this.keyFieldX + this.keyFieldW, this.keyFieldY + FIELD_HEIGHT + 1, 0x50FFFFFF);

        this.drawSearchField(this.keySearch, this.keyFieldX, this.keyFieldY,
                I18n.format("gui.betterkeybinding.search.hint"));
    }

    /** 输入框自己不画底，靠面板底衬；空且未聚焦时补一行占位提示。 */
    private void drawSearchField(GuiTextField field, int x, int y, String placeholder)
    {
        if (field == null)
        {
            return;
        }

        field.drawTextBox();

        if (field.getText().isEmpty() && !field.isFocused())
        {
            // 关闭了背景绘制时 GuiTextField 从 x 开始画字，占位符也对齐到 x
            this.drawString(this.fontRenderer, placeholder, x, y + 4, 0x707070);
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

    /**
     * 左栏行：来源 + （分类数 > 1 时）缩进的子分类。
     *
     * <p>筛选状态下强制展开，但不写回 expandedSources：
     * 清空筛选后恢复用户手动展开的状态。
     */
    private void rebuildSourceRows()
    {
        this.sourceRows = new ArrayList<>();
        boolean filtering = !this.modQuery.trim().isEmpty();

        for (KeyBindingSource source : this.visibleSources)
        {
            boolean expandable = source.getCategories().size() > 1;
            boolean expanded = expandable && (filtering || this.expandedSources.contains(source.getId()));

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

    /** 模组模糊筛选：只影响左栏树；空查询返回完整列表。 */
    private List<KeyBindingSource> computeVisibleSources()
    {
        String query = this.modQuery.trim();

        if (query.isEmpty())
        {
            return this.sources;
        }

        List<KeyBindingSource> result = new ArrayList<>();
        final String normalized = query;

        for (KeyBindingSource source : this.sources)
        {
            if (FuzzyMatcher.score(normalized, source.getDisplayName(), source.getId()) >= 0)
            {
                result.add(source);
            }
        }

        result.sort(Comparator
                .comparingInt((KeyBindingSource source) -> FuzzyMatcher.score(
                        normalized, source.getDisplayName(), source.getId()))
                .thenComparing(Comparator.comparingInt(KeyBindingSource::total).reversed())
                .thenComparing(KeyBindingSource::getDisplayName, String.CASE_INSENSITIVE_ORDER));

        return result;
    }

    /** 点父节点时切换展开状态；没有子节点的来源、以及筛选状态下不响应。 */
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

    private void rebuildBindingRows(boolean resetScroll)
    {
        this.bindingRows = new ArrayList<>();

        if (this.keySearchActive)
        {
            this.appendKeySearchRows();
        }
        else
        {
            this.appendBrowseRows();
        }

        this.bindingPane.setRows(this.bindingRows);

        if (resetScroll)
        {
            this.bindingPane.setScroll(0);
        }
    }

    /** 右栏行：选中分类时只有该分类；选中来源时按分类分组并加标题。 */
    private void appendBrowseRows()
    {
        if (this.selectedSource == null)
        {
            return;
        }

        if (this.selectedCategory != null)
        {
            this.appendCategoryRows(this.selectedCategory);
            return;
        }

        boolean withHeaders = this.selectedSource.getCategories().size() > 1;

        for (KeyBindingCategory category : this.selectedSource.getCategories())
        {
            if (withHeaders)
            {
                this.bindingRows.add(ScrollPane.Row.header(category.getDisplayName()));
            }

            this.appendCategoryRows(category);
        }
    }

    private void appendCategoryRows(KeyBindingCategory category)
    {
        for (KeyBinding binding : category.getBindings())
        {
            boolean capturing = binding == this.pending;

            String keyName = capturing
                    ? "> " + I18n.format("gui.betterkeybinding.presskey") + " <"
                    : KeyText.display(binding);

            String label = I18n.format(binding.getKeyDescription());

            if (capturing)
            {
                this.bindingRows.add(ScrollPane.Row.item(label, keyName, 0, binding, 0xFFFF55));
            }
            else if (this.index.isConflict(binding))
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

    /**
     * 全局按键搜索结果：来源标题 → （分类数 > 1 时的）分类子标题 → 行动行。
     *
     * <p>顺序沿用树里已经排好的「来源 → 分类 → 行动名」；
     * 同一分类内先把不带修饰键的排前面，Ctrl+K / Shift+K 排后面。
     */
    private void appendKeySearchRows()
    {
        List<BindingIndex.Ref> matches = this.index.search(this.appliedKeyQuery);
        this.keyResultCount = matches.size();

        Map<KeyBindingSource, Map<KeyBindingCategory, List<BindingIndex.Ref>>> grouped = new LinkedHashMap<>();

        for (BindingIndex.Ref ref : matches)
        {
            grouped.computeIfAbsent(ref.source, key -> new LinkedHashMap<>())
                    .computeIfAbsent(ref.category, key -> new ArrayList<>())
                    .add(ref);
        }

        for (Map.Entry<KeyBindingSource, Map<KeyBindingCategory, List<BindingIndex.Ref>>> sourceEntry
                : grouped.entrySet())
        {
            KeyBindingSource source = sourceEntry.getKey();
            int count = 0;

            for (List<BindingIndex.Ref> list : sourceEntry.getValue().values())
            {
                count += list.size();
            }

            this.bindingRows.add(ScrollPane.Row.header(source.getDisplayName() + "  (" + count + ")"));

            boolean withCategoryHeader = source.getCategories().size() > 1;

            for (Map.Entry<KeyBindingCategory, List<BindingIndex.Ref>> categoryEntry
                    : sourceEntry.getValue().entrySet())
            {
                if (withCategoryHeader)
                {
                    this.bindingRows.add(ScrollPane.Row.header(
                            categoryEntry.getKey().getDisplayName(), CHILD_INDENT));
                }

                List<BindingIndex.Ref> refs = new ArrayList<>(categoryEntry.getValue());
                refs.sort(Comparator
                        .comparingInt((BindingIndex.Ref ref) -> modifierRank(ref.binding))
                        .thenComparing((BindingIndex.Ref ref) -> I18n.format(ref.binding.getKeyDescription()),
                                String.CASE_INSENSITIVE_ORDER));

                for (BindingIndex.Ref ref : refs)
                {
                    int indent = withCategoryHeader ? CHILD_INDENT * 2 : CHILD_INDENT;
                    String label = I18n.format(ref.binding.getKeyDescription());

                    if (ref.binding == this.pending)
                    {
                        String capturing = "> " + I18n.format("gui.betterkeybinding.presskey") + " <";
                        this.bindingRows.add(ScrollPane.Row.item(label, capturing, indent,
                                ref.binding, 0xFFFF55));
                    }
                    else if (this.index.isConflict(ref.binding))
                    {
                        this.bindingRows.add(ScrollPane.Row.warning(label,
                                KeyText.display(ref.binding), indent, ref.binding));
                    }
                    else
                    {
                        this.bindingRows.add(ScrollPane.Row.item(label,
                                KeyText.display(ref.binding), indent, ref.binding));
                    }
                }
            }
        }
    }

    private static int modifierRank(KeyBinding binding)
    {
        KeyModifier modifier = binding.getKeyModifier();
        return modifier == null || modifier == KeyModifier.NONE ? 0 : 1;
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException
    {
        if (this.pending != null)
        {
            // 改键捕获中：不允许改选中目标，否则会悄悄换掉 pending 的对象；按钮仍然可点
            super.mouseClicked(mouseX, mouseY, mouseButton);
            return;
        }

        // 搜索捕获中再点一下：先退出捕获。如果点的正是捕获按钮，交给按钮处理会再次开启，所以直接吞掉
        if (this.capturingSearchKey && mouseButton == 0)
        {
            this.capturingSearchKey = false;
            this.updateActionButtons();

            if (this.isInside(mouseX, mouseY, this.captureX, this.captureY, CAPTURE_WIDTH, 20))
            {
                return;
            }
        }

        if (this.keySearch != null
                && this.isInside(mouseX, mouseY, this.keyFieldX, this.keyFieldY, this.keyFieldW, FIELD_HEIGHT))
        {
            this.unfocusFields();
            this.keySearchFocused = true;
            this.keySearch.setFocused(true);
            this.keySearch.mouseClicked(mouseX, mouseY, mouseButton);
            return;
        }

        if (!this.keySearchActive && this.modFilter != null
                && this.isInside(mouseX, mouseY, this.modFieldX, this.modFieldY, this.modFieldW, FIELD_HEIGHT))
        {
            this.unfocusFields();
            this.modSearchFocused = true;
            this.modFilter.setFocused(true);
            this.modFilter.mouseClicked(mouseX, mouseY, mouseButton);
            return;
        }

        this.unfocusFields();

        if (mouseButton == 0 && !this.keySearchActive)
        {
            int sourceIndex = this.sourcePane.indexAt(mouseX, mouseY);

            if (sourceIndex >= 0 && sourceIndex < this.sourceRows.size())
            {
                Object tag = this.sourceRows.get(sourceIndex).tag;

                if (tag instanceof KeyBindingSource)
                {
                    KeyBindingSource source = (KeyBindingSource) tag;

                    if (this.modQuery.trim().isEmpty())
                    {
                        this.toggleExpanded(source);
                    }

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
        }

        if (mouseButton == 0)
        {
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

        if (!this.keySearchActive && this.sourcePane.contains(mouseX, mouseY))
        {
            this.sourcePane.scrollByWheel(dWheel);
        }
        else if (this.bindingPane.contains(mouseX, mouseY))
        {
            this.bindingPane.scrollByWheel(dWheel);
        }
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

    /** 改键/重置后：重建索引与键名、冲突色，并把选中态还原到同一行。 */
    private void onBindingChanged()
    {
        KeyBinding changed = this.selectedBinding;
        boolean wasListed = this.keySearchActive && this.rowIndexFor(changed) >= 0;

        // 键码变了，按键分桶和冲突集合都过期了，整体重建一次（O(n)，改键很低频）
        this.index = BindingIndex.build(this.sources);

        this.rebuildBindingRows(false);
        this.syncBindingSelection();
        this.updateActionButtons();

        // 搜索状态下改了键，这一行可能已经不再匹配：消失是正确行为，给一行提示解释一下
        if (wasListed && this.selectedBinding == null && changed != null)
        {
            this.showStatus(I18n.format("gui.betterkeybinding.search.moved", KeyText.display(changed)));
        }
    }

    /** 搜索框内容变化：切换模式（浏览 / 全宽结果）并重建右栏。 */
    private void onKeyQueryChanged()
    {
        String trimmed = this.keyQuery.trim();
        boolean active = !trimmed.isEmpty();
        boolean modeChanged = active != this.keySearchActive;

        this.keySearchActive = active;
        this.appliedKeyQuery = trimmed;
        this.keyResultCount = 0;
        // 用户重新输入了，旧的「已改为 X」提示就不再有意义
        this.statusText = null;

        if (active)
        {
            this.modSearchFocused = false;
        }

        if (modeChanged)
        {
            this.layout();
        }

        this.rebuildBindingRows(true);
        this.syncBindingSelection();
        this.updateActionButtons();
    }

    /** 左栏筛选变化：重算可见来源；当前选中项被筛掉时自动选第一个匹配项。 */
    private void onModQueryChanged()
    {
        if (this.keySearchActive)
        {
            return;
        }

        this.visibleSources = this.computeVisibleSources();

        if (this.selectedSource == null || !this.visibleSources.contains(this.selectedSource))
        {
            this.applySelection(this.visibleSources.isEmpty() ? null : this.visibleSources.get(0), null);
            return;
        }

        this.rebuildSourceRows();
        this.syncSourceSelection();
        this.updateActionButtons();
    }

    /** 把输入框里的文本同步到状态字段；只有真正变化时才重建。 */
    private void syncQueries()
    {
        if (this.keySearch != null)
        {
            String text = this.keySearch.getText();

            if (!text.equals(this.keyQuery))
            {
                this.keyQuery = text;
                this.onKeyQueryChanged();
            }
        }

        if (this.modFilter != null && !this.keySearchActive)
        {
            String text = this.modFilter.getText();

            if (!text.equals(this.modQuery))
            {
                this.modQuery = text;
                this.onModQueryChanged();
            }
        }
    }

    private void clearKeySearch()
    {
        this.keyQuery = "";
        this.appliedKeyQuery = "";
        this.keySearchActive = false;
        this.keySearchFocused = false;
        this.statusText = null;

        if (this.keySearch != null)
        {
            this.keySearch.setText("");
            this.keySearch.setFocused(false);
        }

        this.layout();
        this.rebuildBindingRows(true);
        this.syncBindingSelection();
        this.updateActionButtons();
    }

    /** 捕获到一个键：把它的显示名填进搜索框（带修饰键前缀）。 */
    private void setKeyQuery(String text)
    {
        this.keyQuery = text;

        if (this.keySearch != null)
        {
            this.keySearch.setText(text);
            this.keySearch.setCursorPosition(text.length());
        }

        this.onKeyQueryChanged();
    }

    private GuiTextField focusedField()
    {
        if (this.keySearchFocused && this.keySearch != null)
        {
            return this.keySearch;
        }

        if (!this.keySearchActive && this.modSearchFocused && this.modFilter != null)
        {
            return this.modFilter;
        }

        return null;
    }

    private void unfocusFields()
    {
        this.keySearchFocused = false;
        this.modSearchFocused = false;

        if (this.keySearch != null)
        {
            this.keySearch.setFocused(false);
        }

        if (this.modFilter != null)
        {
            this.modFilter.setFocused(false);
        }
    }

    /** Tab 在两个输入框之间切换（搜索模式下左栏隐藏，只切回按键框）。 */
    private void switchFieldFocus()
    {
        if (this.keySearchFocused)
        {
            this.keySearchFocused = false;
            this.keySearch.setFocused(false);

            if (!this.keySearchActive)
            {
                this.modSearchFocused = true;
                this.modFilter.setFocused(true);
            }

            return;
        }

        if (this.modSearchFocused && !this.keySearchActive)
        {
            this.modSearchFocused = false;
            this.modFilter.setFocused(false);
            this.keySearchFocused = true;
            this.keySearch.setFocused(true);
        }
    }

    /** 重建行之后，按 selectedBinding 找回行下标（行集合可能变了）。 */
    private void syncBindingSelection()
    {
        int index = this.rowIndexFor(this.selectedBinding);
        this.bindingPane.setSelected(index);

        // 行已经不在了（例如搜索状态下改了键）：选中态也要一起清掉，否则按钮还能点
        if (index < 0)
        {
            this.selectedBinding = null;
        }
    }

    private int rowIndexFor(KeyBinding binding)
    {
        if (binding == null)
        {
            return -1;
        }

        for (int i = 0; i < this.bindingRows.size(); i++)
        {
            if (this.bindingRows.get(i).tag == binding)
            {
                return i;
            }
        }

        return -1;
    }

    private void showStatus(String text)
    {
        this.statusText = text;
        this.statusExpiry = System.currentTimeMillis() + 6000L;
    }

    private void updateActionButtons()
    {
        boolean hasSelection = this.selectedBinding != null;
        boolean idle = this.pending == null;

        if (this.btnChange != null)
        {
            this.btnChange.enabled = hasSelection && idle;
            this.btnChange.displayString = this.pending != null
                    ? I18n.format("gui.betterkeybinding.presskey")
                    : I18n.format("gui.betterkeybinding.change");
        }

        if (this.btnReset != null)
        {
            this.btnReset.enabled = hasSelection && idle;
        }

        if (this.btnCapture != null)
        {
            this.btnCapture.enabled = idle;
            this.btnCapture.displayString = this.capturingSearchKey
                    ? I18n.format("gui.betterkeybinding.search.capturing")
                    : I18n.format("gui.betterkeybinding.search.capture");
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

    private String leftTitle()
    {
        String base = I18n.format("gui.betterkeybinding.pane.left");

        if (this.modQuery.trim().isEmpty())
        {
            return base;
        }

        return base + " · " + this.visibleSources.size() + "/" + this.sources.size();
    }

    private String rightTitle()
    {
        if (this.keySearchActive)
        {
            String title = I18n.format("gui.betterkeybinding.search.results")
                    + " · " + this.appliedKeyQuery
                    + " · " + I18n.format("gui.betterkeybinding.search.count", this.keyResultCount);

            if (this.statusText != null && System.currentTimeMillis() < this.statusExpiry)
            {
                title += " · " + this.statusText;
            }

            return title;
        }

        if (this.selectedSource == null)
        {
            return I18n.format("gui.betterkeybinding.pane.right");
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

    private boolean isInside(int mouseX, int mouseY, int x, int y, int width, int height)
    {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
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

        if (button.id == BTN_CAPTURE)
        {
            if (this.pending != null)
            {
                return;
            }

            this.capturingSearchKey = !this.capturingSearchKey;

            if (this.capturingSearchKey)
            {
                this.unfocusFields();
            }

            this.updateActionButtons();
            return;
        }

        if (button.id == BTN_BACK)
        {
            // 只改按钮位置 / 显隐，不动 buttonList —— 这里还在 GuiScreen 的按钮循环里
            this.clearKeySearch();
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
        // 改键捕获模式：吞掉这一次按键，写入绑定后立刻返回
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

        // 搜索捕获模式：这次按键只填搜索框，不改任何绑定
        if (this.capturingSearchKey)
        {
            if (keyCode == Keyboard.KEY_ESCAPE)
            {
                this.capturingSearchKey = false;
                this.updateActionButtons();
                return;
            }

            int code = keyCode;

            if (code == 0 && typedChar > 0)
            {
                code = typedChar + 256;
            }

            String text = GameSettings.getKeyDisplayString(code);
            this.setKeyQuery(KeyText.modifierPrefix(KeyModifier.getActiveModifier()) + text);
            this.capturingSearchKey = false;
            this.unfocusFields();
            this.updateActionButtons();
            return;
        }

        GuiTextField focused = this.focusedField();

        if (focused != null)
        {
            if (keyCode == Keyboard.KEY_ESCAPE)
            {
                // 第一次 ESC 清空查询 → 退出搜索；空框再按一次才失焦；再按才关界面
                if (!focused.getText().isEmpty())
                {
                    focused.setText("");
                    this.syncQueries();
                }
                else
                {
                    this.unfocusFields();
                }

                return;
            }

            if (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER)
            {
                this.unfocusFields();
                return;
            }

            if (keyCode == Keyboard.KEY_TAB)
            {
                this.switchFieldFocus();
                return;
            }

            if (focused.textboxKeyTyped(typedChar, keyCode))
            {
                this.syncQueries();
            }

            return;
        }

        // 非捕获态：ESC 先退出搜索，没搜索时回到父界面
        if (keyCode == Keyboard.KEY_ESCAPE)
        {
            if (this.keySearchActive)
            {
                this.clearKeySearch();
                return;
            }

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
        this.capturingSearchKey = false;

        if (this.mc != null && this.mc.gameSettings != null)
        {
            this.mc.gameSettings.saveOptions();
        }
    }
}
