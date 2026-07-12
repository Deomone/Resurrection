package com.ankh.client.screen;

import com.ankh.screen.CorpseAnkhScreenHandler;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.text.Text;

public class CorpseAnkhScreen extends HandledScreen<CorpseAnkhScreenHandler> {

    public CorpseAnkhScreen(CorpseAnkhScreenHandler handler, PlayerInventory inventory, Text title) {
        super(handler, inventory, title);
        this.backgroundWidth = 176;
        this.backgroundHeight = 133;
        this.playerInventoryTitleY = this.backgroundHeight - 94;
    }

    @Override
    protected void drawBackground(DrawContext context, float deltaTicks, int mouseX, int mouseY) {
        int x = (this.width - this.backgroundWidth) / 2;
        int y = (this.height - this.backgroundHeight) / 2;
        context.fill(x, y, x + this.backgroundWidth, y + this.backgroundHeight, 0xF0241D14);
        context.fill(x + 6, y + 6, x + this.backgroundWidth - 6, y + this.backgroundHeight - 6, 0xFF6B5535);
        context.fill(x + 7, y + 7, x + this.backgroundWidth - 7, y + this.backgroundHeight - 7, 0xFFC6B596);
        drawSlotBox(context, x + 80, y + 20);
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                drawSlotBox(context, x + 8 + col * 18, y + 51 + row * 18);
            }
        }
        for (int col = 0; col < 9; col++) {
            drawSlotBox(context, x + 8 + col * 18, y + 109);
        }
    }

    private static void drawSlotBox(DrawContext ctx, int sx, int sy) {
        ctx.fill(sx - 1, sy - 1, sx + 17, sy + 17, 0xFF373737);
        ctx.fill(sx, sy, sx + 16, sy + 16, 0xFF8B8B8B);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        this.drawMouseoverTooltip(context, mouseX, mouseY);
    }
}
