package com.gorgiibot;

import com.gorgiibot.gui.GiveawayScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;

/**
 * Client-Einstiegspunkt des GorgiiBot-Giveaway-Mods.
 *
 * <p>Registriert Taste (G), Client-Commands (/giveaway …) und Tick-Handler.
 * Der Mod ist rein clientseitig und braucht keinen Server-Mod.
 */
public class GorgiiBotClient implements ClientModInitializer {
    public static final String MOD_ID = "gorgiibot";

    public static KeyMapping openKey;
    public static GiveawayState state;

    @Override
    public void onInitializeClient() {
        state = new GiveawayState();

        openKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.gorgiibot.open", keyboardType(), GLFW_KEY_G, KeyMapping.Category.MISC));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            state.tick();
            while (openKey.consumeClick()) {
                handleOpenKey(client);
            }
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
                ClientCommands.literal("giveaway")
                        .executes(context -> {
                            Minecraft client = context.getSource().getClient();
                            client.execute(() -> client.gui.setScreen(new GiveawayScreen()));
                            return 1;
                        })
                        .then(ClientCommands.literal("rad").executes(context -> {
                            Minecraft client = context.getSource().getClient();
                            client.execute(() -> client.gui.setScreen(new GiveawayScreen(GiveawayScreen.View.WHEEL)));
                            return 1;
                        }))
                        .then(ClientCommands.literal("roulette").executes(context -> {
                            Minecraft client = context.getSource().getClient();
                            client.execute(() -> client.gui.setScreen(new GiveawayScreen(GiveawayScreen.View.ROULETTE)));
                            return 1;
                        }))
                        .then(ClientCommands.literal("teilnehmer").executes(context -> {
                            Minecraft client = context.getSource().getClient();
                            client.execute(() -> client.gui.setScreen(new GiveawayScreen(GiveawayScreen.View.PARTICIPANTS)));
                            return 1;
                        }))
                        .then(ClientCommands.literal("gesperrt").executes(context -> {
                            Minecraft client = context.getSource().getClient();
                            client.execute(() -> client.gui.setScreen(new GiveawayScreen(GiveawayScreen.View.BANNED)));
                            return 1;
                        }))
                        .then(ClientCommands.literal("einstellungen").executes(context -> {
                            Minecraft client = context.getSource().getClient();
                            client.execute(() -> client.gui.setScreen(new GiveawayScreen(GiveawayScreen.View.SETTINGS)));
                            return 1;
                        }))));
    }

    /** GLFW-Code der Taste G (GLFW selbst ist in 26.3 nicht mehr im Client-Classpath). */
    private static final int GLFW_KEY_G = 71;

    /**
     * 26.2 nennt den Tastatur-Typ {@code KEYSYM}, ab 26.3 heißt er {@code KEYBOARD}.
     * Deshalb zur Laufzeit nachsehen statt fest verdrahten.
     */
    private static InputConstants.Type keyboardType() {
        for (String name : new String[]{"KEYBOARD", "KEYSYM"}) {
            try {
                return (InputConstants.Type) InputConstants.Type.class.getField(name).get(null);
            } catch (ReflectiveOperationException ignored) {
                // nächster Name
            }
        }
        throw new IllegalStateException("InputConstants.Type hat weder KEYBOARD noch KEYSYM");
    }

    private void handleOpenKey(Minecraft client) {
        if (client.gui.screen() == null) {
            client.gui.setScreen(new GiveawayScreen());
        } else if (client.gui.screen() instanceof GiveawayScreen screen
                && !(screen.getFocused() instanceof EditBox)) {
            client.gui.setScreen(null);
        }
    }
}
