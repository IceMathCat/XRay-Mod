package pro.mikey.xray.gui.manage;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.ForgeRegistries;
import pro.mikey.xray.ClientController;
import pro.mikey.xray.gui.GuiSelectionScreen;
import pro.mikey.xray.gui.utils.GuiBase;
import pro.mikey.xray.gui.utils.ScrollingList;
import pro.mikey.xray.gui.utils.SearchSuggestBox;
import pro.mikey.xray.search.BlockSearchIndex;
import pro.mikey.xray.search.suggest.SuggestEngine;
import pro.mikey.xray.store.GameBlockStore;

import javax.annotation.Nullable;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

public class GuiBlockList extends GuiBase {
    private ScrollingBlockList blockList;
    private ArrayList<GameBlockStore.BlockWithItemStack> blocks;
    private EditBox search;
    private SearchSuggestBox searchBox;
    private String lastSearched = "";

    public GuiBlockList() {
        super(false);
        this.blocks = ClientController.gameBlockStore.getStore();
    }

    @Override
    public void init() {
        this.blockList = new ScrollingBlockList((getWidth() / 2) + 1, getHeight() / 2 - 12, 202, 185, this.blocks, this);
        addRenderableWidget(this.blockList);

        this.searchBox = new SearchSuggestBox(getFontRender(), getWidth() / 2 - 100, getHeight() / 2 + 85, 140, 18, this::reloadBlocks);
        search = this.searchBox.editBox();
        search.setFocused(true);
        this.setFocused(search);

        addRenderableWidget(Button.builder(Component.translatable("xray.single.cancel"), b -> {
            this.onClose();
            Minecraft.getInstance().setScreen(new GuiSelectionScreen());
        })
                .pos(getWidth() / 2 + 43, getHeight() / 2 + 84)
                .size(60, 20)
                .build());
    }

    @Override
    public void tick() {
        searchBox.tick();
        if (!search.getValue().equals(this.lastSearched))
            reloadBlocks();

        searchBox.setResultCount(blockList.children().size());
        super.tick();
    }

    private void reloadBlocks() {
        if (this.lastSearched.equals(search.getValue()))
            return;

        this.blockList.updateEntries(BlockSearchIndex.get().filter(this.blocks, GuiBlockList::blockId, search.getValue()));

        lastSearched = search.getValue();
        this.blockList.setScrollAmount(0);
    }

    @Override
    public void renderExtra(GuiGraphics graphics, int x, int y, float partialTicks) {
        searchBox.render(graphics, x, y, partialTicks);
        blockList.render(graphics, x, y, partialTicks);

        if (search.isMouseOver(x, y)) {
            // Wrapped to 190px so small windows and large GUI scales never
            // push the block of hints off screen; the text also carries newlines.
            graphics.renderTooltip(getFontRender(),
                    getFontRender().split(Component.translatable("xray.tooltips.search"), 190), x, y);
        }
    }

    private static String blockId(GameBlockStore.BlockWithItemStack entry) {
        ResourceLocation key = ForgeRegistries.BLOCKS.getKey(entry.getBlock());
        return key == null ? null : key.toString();
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (searchBox.mouseClicked(x, y, button)) {
            this.setFocused(this.search);
            return true;
        }

        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (searchBox.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (searchBox.mouseScrolled(mouseX, mouseY, delta)) {
            return true;
        }
        blockList.mouseScrolled(mouseX, mouseY, delta);
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    static class ScrollingBlockList extends ScrollingList<ScrollingBlockList.BlockSlot> {
        static final int SLOT_HEIGHT = 35;

        private final GuiBlockList owner;

        ScrollingBlockList(int x, int y, int width, int height, List<GameBlockStore.BlockWithItemStack> blocks, GuiBlockList owner) {
            super(x, y, width, height, SLOT_HEIGHT);
            this.owner = owner;
            this.updateEntries(blocks);
        }

        @Override
        public void setSelected(@Nullable BlockSlot entry) {
            if (entry == null)
                return;

            if (owner != null && owner.searchBox != null) {
                SuggestEngine.notePicked(owner.searchBox.value(), blockId(entry.getBlock()));
            }

            Minecraft.getInstance().player.closeContainer();
            Minecraft.getInstance().setScreen(new GuiAddBlock(entry.getBlock().getBlock(), GuiBlockList::new));
        }

        void updateEntries(List<GameBlockStore.BlockWithItemStack> blocks) {
            this.clearEntries(); // @mcp: clearEntries = clearEntries
            blocks.forEach(block -> this.addEntry(new BlockSlot(block, this)));
        }

        public static class BlockSlot extends AbstractSelectionList.Entry<ScrollingBlockList.BlockSlot> {
            GameBlockStore.BlockWithItemStack block;
            ScrollingBlockList parent;

            BlockSlot(GameBlockStore.BlockWithItemStack block, ScrollingBlockList parent) {
                this.block = block;
                this.parent = parent;
            }

            public GameBlockStore.BlockWithItemStack getBlock() {
                return block;
            }

            @Override
            public void render(GuiGraphics graphics, int entryIdx, int top, int left, int entryWidth, int entryHeight, int mouseX, int mouseY, boolean p_194999_5_, float partialTicks) {
                Font font = this.parent.minecraft.font;

                ResourceLocation resource = ForgeRegistries.BLOCKS.getKey(this.block.getBlock());
                String name = this.block.getBlock().getName().getString();
                String id = resource == null ? "" : resource.toString();

                graphics.drawString(font, font.plainSubstrByWidth(name, entryWidth - 45), left + 35, top + 7, Color.WHITE.getRGB());
                graphics.drawString(font, font.plainSubstrByWidth(id, entryWidth - 45), left + 35, top + 17, Color.GRAY.getRGB());

                graphics.renderItem(this.block.getItemStack(), left + 8, top + 7);
                graphics.renderItemDecorations(font, this.block.getItemStack(), left + 8, top + 7);

//                Lighting.setupFor3DItems();
//                this.parent.minecraft.getItemRenderer().renderAndDecorateItem(graphics, this.block.getItemStack(), left + 8, top + 7);
//                Lighting.setupForFlatItems();
            }

            @Override
            public boolean mouseClicked(double p_mouseClicked_1_, double p_mouseClicked_3_, int p_mouseClicked_5_) {
                this.parent.setSelected(this);
                return false;
            }
        }
    }
}
