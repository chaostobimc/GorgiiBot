# Port auf Minecraft 26.2 / 26.3 – Stand und Fahrplan

## Warum das ein eigener Port ist

Seit **26.1** ist Minecraft **nicht mehr obfuskiert**. Damit gilt (Fabric-Doku,
Mojang-Ankündigung vom 2.12.2025):

- **Yarn existiert für 26.x nicht mehr** (letzter Stand: `1.21.11+build.6`),
  Ebenso kein `client_mappings`-Download. Es gibt also nichts zu remappen.
- Loom braucht die **Plugin-ID `net.fabricmc.fabric-loom`** (ohne Remapping)
  statt `net.fabricmc.fabric-loom-remap`. `modImplementation` → `implementation`,
  `remapJar` → `jar`.
- Der Code muss gegen **Mojang-Namen** geschrieben sein – und 26.x hat
  zusätzlich die **GUI-Render-API umgebaut**.

Deshalb liegt der 26.x-Code in einem eigenen Gradle-Projekt (`mod26/`), während
`mod/` unverändert 1.21.11 (Yarn) baut.

## Build-Stand

| | Status |
| --- | --- |
| Gradle-Projekt `mod26/` | fertig (Loom 1.18.2, Gradle 9.7.1, Java 25) |
| Versionen `-Pmc=26.2` / `-Pmc=26.3` | fertig (Fabric API 0.160.0+26.2 / 0.161.0+26.3) |
| CI-Jobs (experimentell, blockieren das Release nicht) | fertig |
| Quellcode-Port | **offen** |

## Verifizierte API (aus dem 26.3-Client-Jar, per `javap`)

### Screen / Widgets

| 1.21.11 (Yarn) | 26.x (Mojang) |
| --- | --- |
| `net.minecraft.client.gui.screen.Screen` | `net.minecraft.client.gui.screens.Screen` |
| `render(DrawContext, int, int, float)` | `extractRenderState(GuiGraphicsExtractor, int, int, float)` |
| `shouldPause()` | `isPauseScreen()` |
| `addDrawableChild(w)` | `addRenderableWidget(w)` |
| `textRenderer` | `getFont()` |
| `ButtonWidget` + `.dimensions(x,y,w,h)` | `Button` + `.builder(Component, OnPress).bounds(x,y,w,h)` |
| `TextFieldWidget(font, x,y,w,h, Text)` | `EditBox(font, x,y,w,h, Component)` |
| `setText` / `setPlaceholder` | `setValue` / `setHint(Component)` bzw. `setSuggestion(String)` |
| `text` (Yarn) | `net.minecraft.network.chat.Component` |
| `Identifier` (`net.minecraft.util`) | `net.minecraft.resources.Identifier`, `of(...)` → `fromNamespaceAndPath(ns, path)` |
| `MinecraftClient` | `net.minecraft.client.Minecraft` |

### Zeichnen: `DrawContext` → `GuiGraphicsExtractor`

| Yarn | 26.x |
| --- | --- |
| `context.fill(x1,y1,x2,y2,argb)` | `graphics.fill(...)` |
| `context.fillGradient(...)` | `graphics.fillGradient(...)` |
| `context.drawText(font, s, x, y, color, shadow)` | `graphics.text(font, s, x, y, color, shadow)` |
| zentriert | `graphics.centeredText(font, s, centerX, y, color)` |
| `context.drawTexture(RenderPipeline, id, x, y, u, v, w, h, texW, texH, ...)` | `graphics.blit(RenderPipeline, id, x, y, u, v, w, h, ...)` |
| `context.getMatrices()` | `graphics.pose()` (`Matrix3x2fStack`, gleiche Methoden) |
| `enableScissor` / `disableScissor` | gleich |
| `RenderPipelines.GUI_TEXTURED` | Pipeline-Paket umgezogen (`com.mojang.renderpearl.api.pipeline.*`) – genaue Konstante noch zu prüfen |
| `font.getWidth(s)` | `font.width(s)` |
| `font.trimToWidth(s, w)` | `font.plainSubstrByWidth(s, w)` |

### Texturen

| Yarn | 26.x |
| --- | --- |
| `net.minecraft.client.texture.NativeImage` | `com.mojang.blaze3d.platform.NativeImage` (gleiche Methoden, `setColorArgb` → `setPixelRGBA`) |
| `NativeImageBackedTexture(Supplier, image)` | `DynamicTexture(Supplier, image)` |
| `textureManager.registerTexture(id, t)` | `register(id, t)` |
| `textureManager.destroyTexture(id)` | `release(id)` |
| `DynamicTexture.upload()` | gleich |

### Sound / Keybinding / Commands (noch zu prüfen)

- `PositionedSoundInstance.ui(event, pitch)` → `SimpleSoundInstance.forUI(...)`
- `SoundEvent.of(id)` → `SoundEvent.createVariableRangeEvent(id)`
- `KeyMapping(String, InputConstants.Type, int, KeyMapping.Category)` –
  **InputConstants.Type.KEYSYM existiert in 26.3 nicht mehr**, stattdessen
  `Type.KEYBOARD`; Kategorie ist jetzt ein Enum-Objekt, kein String.
- Commands: `net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback`
  ist unverändert vorhanden (`ClientCommands.literal(...)`).

## Nächste Schritte

1. `mod26/src/main/java/com/gorgiibot/**` aus `mod/src/main/java` erzeugen und
   die Tabellen oben anwenden (`ChatLine`, `Participant`, `GorgiiConfig`,
   `GiveawayState`, `TwitchIrcClient` sind reines Java und laufen unverändert).
2. Render-Aufrufe in `GuiUtil`, `GiveawayScreen`, `RouletteView`,
   `WheelRenderer`, `WinnerScreen`, `SettingsScreen` umstellen.
3. Sound-, Keybinding- und Textur-Registrierung anpassen.
4. CI grün bekommen (Jobs heißen „Port in Arbeit“ und blockieren das Release
   nicht, bis sie laufen).
