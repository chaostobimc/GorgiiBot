package com.gorgiibot26;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * Temporäre Datei: prüft die tatsächlichen Mojang-API-Namen für 26.x.
 * Wird nach dem Port gelöscht.
 */
public class Probe extends Screen implements ClientModInitializer {
    protected Probe() {
        super(Component.literal("probe"));
    }

    @Override
    protected void init() {
        Button button = Button.builder(Component.literal("x"), b -> {
        }).bounds(0, 0, 10, 20).build();
        this.addRenderableWidget(button);
        EditBox box = new EditBox(this.font, 0, 0, 10, 20, Component.literal("x"));
        box.setMaxLength(10);
        box.setValue("x");
        box.setSuggestion("y");
        box.setResponder(s -> {
        });
        this.addRenderableWidget(box);
        int coords = button.getX() + button.getY() + button.getWidth() + box.getWidth() + box.getX();
        String ignored = String.valueOf(coords);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, 1, 1, 0xFFFFFFFF);
        graphics.drawString(this.font, "x", 0, 0, 0xFFFFFFFF, true);
        graphics.drawCenteredString(this.font, "x", 0, 0, 0xFFFFFFFF);
        graphics.fillGradient(0, 0, 1, 1, 0xFF000000, 0xFF000000);
        graphics.blit(ResourceLocation.fromNamespaceAndPath("a", "b"), 0, 0, 0, 0, 1, 1, 1, 1);
        graphics.enableScissor(0, 0, 1, 1);
        graphics.disableScissor();
        var pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(0f, 0f);
        pose.rotate(0f);
        pose.popMatrix();
        int width = this.font.width("x");
        String trimmed = this.font.plainSubstrByWidth("x", 10);
        String ignored = width + trimmed;
        super.render(graphics, mouseX, mouseY, delta);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void removed() {
        super.removed();
    }

    @SuppressWarnings("unused")
    private void textures() {
        NativeImage image = new NativeImage(NativeImage.Format.RGBA, 8, 8, false);
        image.setPixelRGBA(0, 0, 0xFFFFFFFF);
        int color = image.getPixelRGBA(0, 0, 0);
        Minecraft client = Minecraft.getInstance();
        DynamicTexture texture = new DynamicTexture(() -> "gorgiibot", image);
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("gorgiibot", "probe");
        client.getTextureManager().register(id, texture);
        texture.upload();
        client.getTextureManager().release(id);
        client.execute(() -> {
        });
        image.close();
        String ignored = String.valueOf(color);
    }

    @Override
    public void onInitializeClient() {
        KeyMapping mapping = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.gorgiibot.giveaway",
                InputConstants.Type.KEYSYM, 71, "category.gorgiibot"));
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
        });
        String ignored = mapping.getName();
    }
}
