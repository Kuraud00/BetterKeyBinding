package com.kura.betterkeybinding.client.gui;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * 一个「文本行」滚动面板：画行、选中/悬停高亮、右侧附加文字、滚动条、命中判定。
 *
 * <p>行分三种：普通条目（可点、可选中）、分组标题（不可点，带下划线）、缩进子条目。
 * 每行可以挂一个 {@code tag}，调用方靠它把行映射回自己的数据对象。
 *
 * <p>故意不继承 {@code GuiSlot}：GuiSlot 把 width/height 同时当作屏幕尺寸
 * （用于换算鼠标坐标）和列表宽度（用于居中），放到任意子矩形里需要大量补偿。
 * 这里行高固定、按整行滚动、只画完整可见行，不需要 glScissor，也没有坐标陷阱。
 */
@SideOnly(Side.CLIENT)
public class ScrollPane
{
    /** 行首标记：无 / 收起（向右的小三角）/ 展开（向下的小三角）。 */
    public static final int MARKER_NONE = 0;
    public static final int MARKER_COLLAPSED = 1;
    public static final int MARKER_EXPANDED = 2;

    /** 右侧附加文字的默认颜色（键名用的暖黄）。 */
    public static final int DEFAULT_DETAIL_COLOR = 0xF0D060;

    /** 冲突行的底色与左侧色条。 */
    private static final int WARNING_FILL = 0x3CFF4444;
    private static final int WARNING_BAR = 0xFFFF4A4A;
    private static final int WARNING_LABEL = 0xFFD2D2;
    private static final int WARNING_DETAIL = 0xFF5555;

    /** 一行。 */
    public static final class Row
    {
        public final String label;
        public final String detail;
        public final boolean header;
        public final boolean warning;
        public final int indent;
        public final int marker;
        public final int detailColor;
        public final Object tag;

        private Row(String label, String detail, boolean header, boolean warning, int indent,
                int marker, int detailColor, Object tag)
        {
            this.label = label;
            this.detail = detail;
            this.header = header;
            this.warning = warning;
            this.indent = indent;
            this.marker = marker;
            this.detailColor = detailColor;
            this.tag = tag;
        }

        /** 普通条目；detail 为 null 表示不画右侧文字。 */
        public static Row item(String label, String detail, int indent, Object tag)
        {
            return new Row(label, detail, false, false, indent, MARKER_NONE, DEFAULT_DETAIL_COLOR, tag);
        }

        /** 普通条目，可指定右侧文字颜色（捕获中变成黄色）。 */
        public static Row item(String label, String detail, int indent, Object tag, int detailColor)
        {
            return new Row(label, detail, false, false, indent, MARKER_NONE, detailColor, tag);
        }

        /** 冲突条目：整行底色 + 左侧红条 + 文字泛红，比只改键名颜色显眼得多。 */
        public static Row warning(String label, String detail, int indent, Object tag)
        {
            return new Row(label, detail, false, true, indent, MARKER_NONE, WARNING_DETAIL, tag);
        }

        /** 可展开/收起的条目：行首多画一个小三角，文字右移让位。 */
        public static Row node(String label, String detail, int indent, boolean expanded, Object tag)
        {
            return new Row(label, detail, false, false, indent,
                    expanded ? MARKER_EXPANDED : MARKER_COLLAPSED, DEFAULT_DETAIL_COLOR, tag);
        }

        /** 分组标题：不可点、不带 tag。 */
        public static Row header(String label)
        {
            return header(label, 0);
        }

        /** 分组标题，可缩进（搜索结果里的二级分类标题用）。 */
        public static Row header(String label, int indent)
        {
            return new Row(label, null, true, false, indent, MARKER_NONE, DEFAULT_DETAIL_COLOR, null);
        }

        public boolean isHeader()
        {
            return this.header;
        }
    }

    private final List<Row> rows = new ArrayList<>();

    private int x;
    private int y;
    private int width;
    private int height;
    private int rowHeight = 18;

    /** 第一行可见行的下标。 */
    private int scroll;
    private int selected = -1;
    private int hovered = -1;

    public void setBounds(int x, int y, int width, int height)
    {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.clampScroll();
    }

    public void setRows(List<Row> newRows)
    {
        this.rows.clear();
        this.rows.addAll(newRows);

        if (this.selected >= this.rows.size())
        {
            this.selected = -1;
        }

        this.clampScroll();
    }

    public void setSelected(int index)
    {
        this.selected = index;
    }

    public int getSelected()
    {
        return this.selected;
    }

    public void setScroll(int scroll)
    {
        this.scroll = scroll;
        this.clampScroll();
    }

    public boolean isEmpty()
    {
        return this.rows.isEmpty();
    }

    public Row rowAt(int index)
    {
        return index >= 0 && index < this.rows.size() ? this.rows.get(index) : null;
    }

    public boolean contains(int mouseX, int mouseY)
    {
        return mouseX >= this.x && mouseX < this.x + this.width
                && mouseY >= this.y && mouseY < this.y + this.height;
    }

    /** 「可见行数」依赖面板高度，尺寸变化后要重算。 */
    public int getVisibleRows()
    {
        return Math.max(1, (this.height - 2) / this.rowHeight);
    }

    /** 命中的行下标；没命中返回 -1。 */
    public int indexAt(int mouseX, int mouseY)
    {
        if (!this.contains(mouseX, mouseY))
        {
            return -1;
        }

        int slot = (mouseY - this.y - 1) / this.rowHeight;

        if (slot < 0 || slot >= this.getVisibleRows())
        {
            return -1;
        }

        int index = this.scroll + slot;
        return index < this.rows.size() ? index : -1;
    }

    /** 滚轮：dWheel > 0 是向上滚。 */
    public void scrollByWheel(int dWheel)
    {
        if (dWheel == 0)
        {
            return;
        }

        this.scroll += dWheel > 0 ? -1 : 1;
        this.clampScroll();
    }

    public void draw(Minecraft mc, int mouseX, int mouseY)
    {
        FontRenderer font = mc.fontRenderer;
        this.hovered = this.indexAt(mouseX, mouseY);

        int visible = this.getVisibleRows();

        for (int slot = 0; slot < visible; slot++)
        {
            int index = this.scroll + slot;

            if (index >= this.rows.size())
            {
                break;
            }

            Row row = this.rows.get(index);
            int top = this.y + slot * this.rowHeight;

            if (row.isHeader())
            {
                font.drawString(row.label, this.x + 5 + row.indent, top + 5, 0xFFD080);
                Gui.drawRect(this.x + 4 + row.indent, top + this.rowHeight - 3,
                        this.x + this.width - 4, top + this.rowHeight - 2, 0x40FFFFFF);
                continue;
            }

            int bottom = top + this.rowHeight - 1;

            if (row.warning)
            {
                Gui.drawRect(this.x + 1, top, this.x + this.width - 1, bottom, WARNING_FILL);
            }

            if (index == this.selected)
            {
                Gui.drawRect(this.x + 1, top, this.x + this.width - 1, bottom, 0x60FFFFFF);
            }
            else if (index == this.hovered)
            {
                Gui.drawRect(this.x + 1, top, this.x + this.width - 1, bottom, 0x28FFFFFF);
            }

            // 左侧色条画在选中/悬停蒙版之上，保证任何状态下都能一眼看到
            if (row.warning)
            {
                Gui.drawRect(this.x + 1, top, this.x + 4, bottom, WARNING_BAR);
            }

            String detail = row.detail == null ? "" : row.detail;
            int detailWidth = detail.isEmpty() ? 0 : font.getStringWidth(detail);

            int textX = this.x + 5 + row.indent;
            int labelWidth = this.width - 10 - row.indent - (detail.isEmpty() ? 0 : detailWidth + 6);

            if (row.marker != MARKER_NONE)
            {
                this.drawMarker(textX + 1, top + 7, row.marker == MARKER_EXPANDED);
                textX += 8;
                labelWidth -= 8;
            }

            int color = row.warning
                    ? WARNING_LABEL
                    : (index == this.selected ? 0xFFFFFF : (row.indent > 0 ? 0xA8A8A8 : 0xC8C8C8));

            font.drawString(this.fit(font, row.label, labelWidth), textX, top + 5, color);

            if (!detail.isEmpty())
            {
                font.drawString(detail, this.x + this.width - 5 - detailWidth, top + 5, row.detailColor);
            }
        }

        this.drawScrollbar();
    }

    /**
     * 画一个 3x5 的小三角：展开时向下（▼），收起时向右（▶）。
     * 不用字符是因为默认字体不一定带这些字形，画矩形最稳。
     */
    private void drawMarker(int x, int y, boolean expanded)
    {
        for (int i = 0; i < 3; i++)
        {
            if (expanded)
            {
                Gui.drawRect(x + i, y + i, x + 5 - i, y + i + 1, 0xFFE0E0E0);
            }
            else
            {
                Gui.drawRect(x + i, y + i, x + i + 1, y + 5 - i, 0xFFE0E0E0);
            }
        }
    }

    private void drawScrollbar()
    {
        int visible = this.getVisibleRows();
        int total = this.rows.size();

        if (total <= visible)
        {
            return;
        }

        int barX = this.x + this.width - 4;
        int top = this.y + 1;
        int bottom = this.y + this.height - 1;
        int track = bottom - top;
        int thumb = Math.max(10, track * visible / total);
        int maxScroll = total - visible;
        int thumbY = top + (maxScroll <= 0 ? 0 : (track - thumb) * this.scroll / maxScroll);

        Gui.drawRect(barX, top, barX + 2, bottom, 0x50000000);
        Gui.drawRect(barX, thumbY, barX + 2, thumbY + thumb, 0x90FFFFFF);
    }

    private void clampScroll()
    {
        int maxScroll = Math.max(0, this.rows.size() - this.getVisibleRows());
        this.scroll = Math.max(0, Math.min(this.scroll, maxScroll));
    }

    private String fit(FontRenderer font, String text, int maxWidth)
    {
        if (maxWidth <= 0 || font.getStringWidth(text) <= maxWidth)
        {
            return text;
        }

        return font.trimStringToWidth(text, Math.max(0, maxWidth - 6)) + "...";
    }
}
