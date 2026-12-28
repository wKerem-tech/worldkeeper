package io.github.wkeremtech.worldkeeper;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** A searchable list of rows with an icon, two lines of text and an optional delete cross. */
public abstract class ListScreen extends Screen {
    /** {@code click} and {@code delete} may be null. */
    public record Row(ItemStack icon, Component title, Component detail, Runnable click, Runnable delete) {
    }

    protected final Screen parent;
    private final boolean searchable;
    private String query = "";
    private EditBox box;
    private Rows list;

    protected ListScreen(Component title, Screen parent, boolean searchable) {
        super(title);
        this.parent = parent;
        this.searchable = searchable;
    }

    /** @param query lower case, never null */
    protected abstract List<Row> rows(String query);

    /** Shown when there is nothing to list. */
    protected abstract Component emptyText();

    /** The sign at the end of a row that has a second action. */
    protected String cross() {
        return "✕";
    }

    protected List<Button> footer() {
        return List.of();
    }

    @Override
    protected void init() {
        int top = searchable ? 50 : 30;
        if (searchable) {
            int w = Math.min(240, width - 40);
            box = new EditBox(font, (width - w) / 2, 25, w, 18, Component.translatable("worldkeeper.search"));
            box.setMaxLength(64);
            box.setValue(query);
            box.setResponder(text -> {
                query = text;
                refresh();
            });
            addRenderableWidget(box);
            setInitialFocus(box);
        }
        list = addRenderableWidget(new Rows(minecraft, width, height - top - 34, top));

        List<Button> buttons = new ArrayList<>(footer());
        buttons.add(Button.builder(Component.translatable("gui.done"), b -> onClose()).build());
        int each = Math.min(110, (width - 20) / buttons.size() - 4);
        int x = (width - buttons.size() * (each + 4) + 4) / 2;
        for (Button button : buttons) {
            button.setX(x);
            button.setY(height - 27);
            button.setWidth(each);
            addRenderableWidget(button);
            x += each + 4;
        }
        refresh();
    }

    /** Puts text into the search field, as if the player had typed it. */
    protected final void search(String text) {
        box.setValue(text);
        setFocused(box);
    }

    protected final String query() {
        return query.trim();
    }

    protected final void refresh() {
        if (list != null) list.fill(rows(query.trim().toLowerCase(Locale.ROOT)));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        g.drawCenteredString(font, title, width / 2, 10, 0xFFFFFFFF);
        // The game hides its own hint while the field is focused, and this one always is.
        if (box != null && query.isEmpty()) {
            g.drawString(font, Component.translatable("worldkeeper.search"), box.getX() + 5, box.getY() + 5, 0xFF808080);
        }
        if (list.children().isEmpty()) {
            int w = Math.min(300, width - 40);
            var lines = font.split(emptyText(), w);
            int y = height / 2 - lines.size() * 6;
            for (var line : lines) {
                g.drawCenteredString(font, line, width / 2, y, 0xFFA0A0A0);
                y += 12;
            }
        }
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        boolean used = super.mouseReleased(event);
        // Clicking a row moves the focus there; give it back so the next letters land in the search field.
        if (box != null && getFocused() == list) setFocused(box);
        return used;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    private final class Rows extends ObjectSelectionList<Line> {
        Rows(Minecraft mc, int width, int height, int y) {
            super(mc, width, height, y, 28);
        }

        void fill(List<Row> rows) {
            double scroll = scrollAmount();
            replaceEntries(rows.stream().map(Line::new).toList());
            setScrollAmount(scroll);
        }

        @Override
        public int getRowWidth() {
            return Math.min(340, width - 30);
        }
    }

    private final class Line extends ObjectSelectionList.Entry<Line> {
        private final Row row;

        Line(Row row) {
            this.row = row;
        }

        @Override
        public void renderContent(GuiGraphics g, int mouseX, int mouseY, boolean hovered, float delta) {
            int x = getContentX();
            int y = getContentY();
            if (hovered) g.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), 0x30FFFFFF);
            int right = getContentRight() - (row.delete == null ? 2 : 16);
            int textX = x + 2;
            if (!row.icon.isEmpty()) {
                g.renderItem(row.icon, x + 2, y + 4);
                g.renderItemDecorations(font, row.icon, x + 2, y + 4);
                textX = x + 24;
            }
            g.enableScissor(textX, getY(), right, getY() + getHeight());
            g.drawString(font, row.title, textX, y + 2, 0xFFFFFFFF);
            g.drawString(font, row.detail, textX, y + 13, 0xFFA8A8A8);
            g.disableScissor();
            int room = right - textX;
            if (hovered && !(row.delete != null && overDelete(mouseX)) && (font.width(row.title) > room || font.width(row.detail) > room)) {
                // Whatever did not fit can be read by pointing at it.
                var full = new ArrayList<>(font.split(row.title, 260));
                full.addAll(font.split(row.detail, 260));
                g.setTooltipForNextFrame(font, full, mouseX, mouseY);
            }
            if (row.delete != null) {
                boolean over = hovered && overDelete(mouseX);
                g.drawString(font, cross(), getContentRight() - 11, y + 8, over ? 0xFFFF6060 : 0xFF909090);
            }
        }

        private boolean overDelete(double mouseX) {
            return row.delete != null && mouseX >= getContentRight() - 16;
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
            if (event.button() != 0) return false;
            Runnable action = overDelete(event.x()) ? row.delete : row.click;
            if (action == null) return false;
            action.run();
            if (minecraft.screen == ListScreen.this) refresh();
            return true;
        }

        @Override
        public Component getNarration() {
            return Component.empty().append(row.title).append(", ").append(row.detail);
        }
    }
}
