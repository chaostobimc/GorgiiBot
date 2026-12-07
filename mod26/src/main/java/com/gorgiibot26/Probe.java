package com.gorgiibot26;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/**
 * Temporäre Datei: prüft die verbleibenden Mojang-API-Namen für 26.x
 * (Sounds, Keybinding, Texturen, Render-Pipelines). Wird nach dem Port gelöscht.
 */
public class Probe extends Screen implements ClientModInitializer {
    protected Probe() {
        super(Component.literal("probe"));
    }

    @Override
    protected void init() {
        this.clearWidgets();
        Button button = Button.builder(Component.literal("x"), b -> {
        }).bounds(0, 0, 10, 20).build();
        this.addRenderableWidget(button);
        EditBox box = new EditBox(this.getFont(), 0, 0, 50, 20, Component.literal("x"));
        box.setMaxLength(10);
        box.setValue("a");
        box.setHint(Component.literal("h"));
        box.setSuggestion("s");
        box.setResponder(s -> {
        });
        this.addRenderableWidget(box);
        box.setX(button.getX() + box.getWidth());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, 1, 1, 0xFFFFFFFF);
        graphics.text(this.getFont(), "x", 0, 0, 0xFFFFFFFF, true);
        graphics.centeredText(this.getFont(), "x", 0, 0, 0xFFFFFFFF);
        graphics.fillGradient(0, 0, 1, 1, 0xFF000000, 0xFF000000);
        graphics.blit(RenderPipelines.GUI_TEXTURED, Identifier.fromNamespaceAndPath("a", "b"),
                0, 0, 0f, 0f, 1, 1, 1, 1);
        graphics.enableScissor(0, 0, 1, 1);
        graphics.disableScissor();
        var pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(0f, 0f);
        pose.rotate(0f);
        pose.popMatrix();
        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @SuppressWarnings("unused")
    private void textures() {
        NativeImage image = new NativeImage(NativeImage.Format.RGBA, 8, 8, false);
        image.setPixelRGBA(0, 0, 0xFFFFFFFF);
        int color = image.getPixelRGBA(0, 0, 0);
        Minecraft client = Minecraft.getInstance();
        DynamicTexture texture = new DynamicTexture(() -> "gorgiibot", image);
        Identifier id = Identifier.fromNamespaceAndPath("gorgiibot", "probe");
        client.getTextureManager().register(id, texture);
        texture.upload();
        client.getTextureManager().release(id);
        image.close();
        String ignored = String.valueOf(color);
    }

    private void sounds() {
        SoundEvent event = SoundEvent.createVariableRangeEvent(
                Identifier.withDefaultNamespace("block.note_block.hat"));
        Minecraft client = Minecraft.getInstance();
        client.getSoundManager().play(SimpleSoundInstance.forUI(event, 1.0f));
    }

    @Override
    public void onInitializeClient() {
        KeyMapping mapping = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.gorgiibot.giveaway",
                InputConstants.Type.KEYSYM, 71, KeyMapping.Category.MISC));
        String ignored = mapping.getName();
    }
}
