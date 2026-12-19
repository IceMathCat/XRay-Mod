package pro.mikey.xray.gui.utils;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import pro.mikey.xray.search.suggest.SuggestEngine;
import pro.mikey.xray.search.suggest.Suggestion;
import pro.mikey.xray.search.suggest.SuggestionStore;

import java.util.List;

/**
 * Search box with an address bar style candidate panel.
 *
 * <p>Clicking the box opens the panel. Rows come from {@link SuggestEngine} and
 * a row's displayed text may differ from the text it searches (a mod display
 * name becomes {@code @namespace}). Mouse: left applies, middle toggles the
 * favorite star, right copies the query, shift+right forgets the word. Keyboard:
 * up/down moves, page up/down flips pages, tab accepts the gray completion,
 * enter applies, escape closes only the panel.</p>
 */
public final class SearchSuggestBox {
    private static final int LINE_HEIGHT = 12;
    private static final int PADDING = 3;
    private static final int TITLE_HEIGHT = 11;
    private static final int MAX_VALUE_LENGTH = 96;

    private final Font font;
    private final EditBox editBox;
    private final Runnable onChanged;

    private List<SuggestEngine.Page> pages = List.of();
    private int page;
    private int selected = -1;
    private int hovered = -1;
    private String completion = "";
    private String lastInput = "\u0000";
    private boolean open;
    private boolean dirty = true;
    private boolean suppressNextOpen;
    private int settleTicks;
    private int resultCount;

    private int panelX;
    private int panelY;
    private int panelWidth;
    private int panelHeight;

    public SearchSuggestBox(Font font, int x, int y, int width, int height, Runnable onChanged) {
        this.font = font;
        this.onChanged = onChanged;
        this.editBox = new EditBox(font, x, y, width, height, Component.empty());
        this.editBox.setCanLoseFocus(true);
        this.editBox.setMaxLength(MAX_VALUE_LENGTH);
    }

    public EditBox editBox() {
        return editBox;
    }

    public String value() {
        return editBox.getValue();
    }

    public void setValue(String value) {
        String text = value == null ? "" : value;
        editBox.setValue(text);
        editBox.setCursorPosition(text.length());
        lastInput = text;
        suppressNextOpen = true;
        completion = "";
        dirty = true;
    }

    public void focus() {
        editBox.setFocused(true);
    }

    public void close() {
        open = false;
        selected = -1;
    }

    public void setResultCount(int resultCount) {
        this.resultCount = resultCount;
    }

    public void tick() {
        editBox.tick();

        String value = editBox.getValue();
        if (!value.equals(lastInput)) {
            lastInput = value;
            settleTicks = 0;
            page = 0;
            selected = -1;
            dirty = true;
            if (!value.isEmpty() && !suppressNextOpen) {
                open = true;
            }
            suppressNextOpen = false;
        }

        if (dirty) {
            rebuild();
            dirty = false;
        }

        if (++settleTicks == 40 && !value.isBlank()) {
            SuggestEngine.noteSettled(value, resultCount);
        }

        SuggestionStore.get().tick();
    }

    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        editBox.render(graphics, mouseX, mouseY, partialTicks);

        boolean usable = SuggestEngine.panelEnabled() && open && !pages.isEmpty();
        if (usable) {
            layoutPanel();
            renderPanel(graphics, mouseX, mouseY);
            hovered = hoveredRow(mouseX, mouseY);
        } else {
            hovered = -1;
        }

        if (open && SuggestEngine.panelEnabled()) {
            renderCompletion(graphics);
        }
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (open && !pages.isEmpty() && insidePanel(mouseX, mouseY)) {
            int row = rowAt(mouseY);
            if (row >= 0 && row < current().size()) {
                apply(current().get(row), button);
            }
            return true;
        }

        if (insideBox(mouseX, mouseY)) {
            editBox.setFocused(true);
            editBox.mouseClicked(mouseX, mouseY, button);
            if (button == 0) {
                open = true;
                dirty = true;
                page = 0;
                settleTicks = 0;
            }
            return true;
        }

        if (open) {
            open = false;
        }
        return false;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (!open || pages.size() <= 1) {
            return false;
        }
        if (!insidePanel(mouseX, mouseY) && !insideBox(mouseX, mouseY)) {
            return false;
        }
        flipPage(delta > 0 ? -1 : 1);
        return true;
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (open && !pages.isEmpty()) {
            if (keyCode == GLFW.GLFW_KEY_DOWN) {
                move(1);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_UP) {
                move(-1);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_PAGE_DOWN) {
                flipPage(1);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_PAGE_UP) {
                flipPage(-1);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_TAB) {
                acceptCompletion();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                applySelected();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                open = false;
                selected = -1;
                return true;
            }
        }

        return editBox.keyPressed(keyCode, scanCode, modifiers);
    }

    public boolean charTyped(char character, int modifiers) {
        return editBox.charTyped(character, modifiers);
    }

    // ---------------------------------------------------------------- render

    private void layoutPanel() {
        panelWidth = Math.max(editBox.getWidth(), 150);
        panelX = editBox.getX();

        int rows = current().size();
        panelHeight = TITLE_HEIGHT + rows * LINE_HEIGHT + PADDING;

        int below = editBox.getY() + editBox.getHeight() + 1;
        int screenHeight = Minecraft.getInstance().getWindow().getGuiScaledHeight();
        panelY = below + panelHeight <= screenHeight - 2 ? below : editBox.getY() - panelHeight - 1;
    }

    private void renderPanel(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.fill(panelX, panelY, panelX + panelWidth, panelY + panelHeight, 0xF0101010);
        graphics.fill(panelX, panelY, panelX + panelWidth, panelY + 1, 0xFF4A90D9);
        graphics.fill(panelX, panelY + panelHeight - 1, panelX + panelWidth, panelY + panelHeight, 0xFF4A90D9);
        graphics.fill(panelX, panelY, panelX + 1, panelY + panelHeight, 0xFF4A90D9);
        graphics.fill(panelX + panelWidth - 1, panelY, panelX + panelWidth, panelY + panelHeight, 0xFF4A90D9);

        String label = currentLabel() + "  " + (page + 1) + "/" + pages.size();
        graphics.drawString(font, label, panelX + 4, panelY + 3, 0xFF9AB6D4, false);
        graphics.drawString(font, "?", panelX + panelWidth - 9, panelY + 3, 0xFF9AB6D4, false);

        List<Suggestion> rows = current();
        for (int index = 0; index < rows.size(); index++) {
            int top = panelY + TITLE_HEIGHT + index * LINE_HEIGHT;
            if (index == selected) {
                graphics.fill(panelX + 1, top, panelX + panelWidth - 1, top + LINE_HEIGHT, 0xC02B6CB0);
            } else if (index == hovered) {
                graphics.fill(panelX + 1, top, panelX + panelWidth - 1, top + LINE_HEIGHT, 0x60305070);
            }

            Suggestion suggestion = rows.get(index);
            String badge = suggestion.source.badge;
            graphics.drawString(font, badge, panelX + 4, top + 2, suggestion.source.color, false);

            int textX = panelX + 4 + font.width(badge) + 3;
            int available = panelX + panelWidth - textX - 4;
            int reserve = suggestion.translates() ? Math.min(70, font.width(suggestion.query) + 4) : 0;
            String display = font.plainSubstrByWidth(suggestion.display, Math.max(24, available - reserve));
            int displayColor = suggestion.translates() ? 0xFFE8E8E8 : suggestion.source.color;
            graphics.drawString(font, display, textX, top + 2, displayColor, false);

            String trailing = suggestion.translates() ? suggestion.query : suggestion.hint;
            if (!trailing.isEmpty()) {
                int trailingX = panelX + panelWidth - 4 - font.width(trailing);
                if (trailingX > textX + font.width(display) + 4) {
                    graphics.drawString(font, trailing, trailingX, top + 2, 0xFF8A8A8A, false);
                }
            }
        }

        if (mouseX >= panelX + panelWidth - 14 && mouseX < panelX + panelWidth - 2 && mouseY >= panelY + 1 && mouseY < panelY + TITLE_HEIGHT) {
            graphics.renderTooltip(font, font.split(Component.translatable("xray.tooltips.suggest"), 190), mouseX, mouseY);
        }
    }

    private void renderCompletion(GuiGraphics graphics) {
        if (completion.isEmpty() || !editBox.isFocused()) {
            return;
        }

        String value = editBox.getValue();
        int textX = editBox.getX() + 4 + font.width(value);
        int limit = editBox.getX() + editBox.getWidth() - 5;
        if (textX + font.width(completion) > limit) {
            return;
        }

        int textY = editBox.getY() + (editBox.getHeight() - 8) / 2;
        graphics.drawString(font, completion, textX, textY, 0xFF7A7A7A, false);
    }

    // ---------------------------------------------------------------- actions

    private void move(int delta) {
        int size = current().size();
        if (size == 0) {
            return;
        }
        selected = selected < 0 ? 0 : Math.floorMod(selected + delta, size);
    }

    private void flipPage(int delta) {
        if (pages.size() <= 1) {
            return;
        }
        page = Math.floorMod(page + delta, pages.size());
        selected = -1;
    }

    private void acceptCompletion() {
        if (!completion.isEmpty()) {
            String filled = editBox.getValue() + completion;
            editBox.setValue(filled);
            editBox.setCursorPosition(filled.length());
            lastInput = filled;
            completion = "";
            dirty = true;
            if (onChanged != null) {
                onChanged.run();
            }
            return;
        }
        applySelected();
    }

    private void applySelected() {
        List<Suggestion> rows = current();
        int index = selected >= 0 ? selected : hovered;
        if (index >= 0 && index < rows.size()) {
            applyQuery(rows.get(index).query);
            return;
        }
        if (!completion.isEmpty()) {
            acceptCompletion();
        }
    }

    private void apply(Suggestion suggestion, int button) {
        if (button == 1) {
            if (Screen.hasShiftDown()) {
                SuggestionStore.get().forget(suggestion.display);
                dirty = true;
            } else {
                Minecraft.getInstance().keyboardHandler.setClipboard(suggestion.query);
            }
            return;
        }
        if (button == 2) {
            SuggestionStore.get().toggleFavorite(suggestion.display);
            dirty = true;
            return;
        }
        applyQuery(suggestion.query);
    }

    private void applyQuery(String query) {
        editBox.setValue(query);
        editBox.setCursorPosition(query.length());
        lastInput = query;
        suppressNextOpen = true;
        completion = "";
        open = false;
        selected = -1;
        dirty = true;
        if (onChanged != null) {
            onChanged.run();
        }
    }

    private void rebuild() {
        pages = SuggestEngine.pages(lastInput);
        if (pages.isEmpty()) {
            page = 0;
            selected = -1;
            completion = "";
            open = false;
            return;
        }

        if (page >= pages.size()) {
            page = pages.size() - 1;
        }
        if (selected >= current().size()) {
            selected = -1;
        }
        completion = SuggestEngine.inlineCompletion(lastInput, pages.get(0).items());
    }

    // ---------------------------------------------------------------- geometry

    private List<Suggestion> current() {
        if (pages.isEmpty()) {
            return List.of();
        }
        return pages.get(Math.min(page, pages.size() - 1)).items();
    }

    private String currentLabel() {
        if (pages.isEmpty()) {
            return "";
        }
        return pages.get(Math.min(page, pages.size() - 1)).label();
    }

    private boolean insideBox(double mouseX, double mouseY) {
        return mouseX >= editBox.getX() && mouseX < editBox.getX() + editBox.getWidth()
                && mouseY >= editBox.getY() && mouseY < editBox.getY() + editBox.getHeight();
    }

    private boolean insidePanel(double mouseX, double mouseY) {
        return mouseX >= panelX && mouseX < panelX + panelWidth && mouseY >= panelY && mouseY < panelY + panelHeight;
    }

    private int rowAt(double mouseY) {
        int index = (int) ((mouseY - (panelY + TITLE_HEIGHT)) / LINE_HEIGHT);
        return index >= 0 && index < current().size() ? index : -1;
    }

    private int hoveredRow(double mouseX, double mouseY) {
        if (!insidePanel(mouseX, mouseY)) {
            return -1;
        }
        return rowAt(mouseY);
    }
}
