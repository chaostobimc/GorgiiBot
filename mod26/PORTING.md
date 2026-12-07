# Port auf Minecraft 26.2 / 26.3

Der Port ist fertig: `mod26/` baut dieselbe Mod für 26.2 und 26.3. Beide Jars
werden im selben Release wie die 1.21.11-Version veröffentlicht.

## Warum das ein eigenes Projekt ist

Seit **26.1** ist Minecraft **nicht mehr obfuskiert**:

- **Yarn gibt es für 26.x nicht** (letzter Stand `1.21.11+build.6`), es gibt
  also nichts zu remappen.
- Loom läuft als **`net.fabricmc.fabric-loom`** (ohne Remapping) statt
  `net.fabricmc.fabric-loom-remap`. `modImplementation` → `implementation`,
  `remapJar` → `jar`.
- Der Code muss gegen **Mojang-Namen** geschrieben sein, und 26.x hat
  zusätzlich die **GUI-Render-API** umgebaut.

`mod/` bleibt unverändert der 1.21.11-Bau (Yarn, Java 21). `mod26/` nutzt
Java 25, Loom 1.18.2, Gradle 9.7.1 und wählt die Version per `-Pmc=26.2`
oder `-Pmc=26.3` (Standard 26.3).

## Stand

| | Status |
| --- | --- |
| Gradle-Projekt `mod26/` | fertig |
| Quellcode-Port (`com.gorgiibot.**`) | fertig, kompiliert gegen 26.2 und 26.3 |
| CI-Jobs | fertig, normale Jobs ohne `continue-on-error` |
| Release | `+mc26.2.jar` und `+mc26.3.jar` liegen bei |

Was der Port **nicht** leisten kann: ein echter Spielstart-Test. Im CI wird
nur kompiliert (kein OpenGL). Verhalten im Spiel ist deshalb nicht automatisch
abgesichert.

## API-Unterschiede (aus `javap` auf die 26.2/26.3-Jars)

### Screen / Widgets

| 1.21.11 (Yarn) | 26.x (Mojang) |
| --- | --- |
| `net.minecraft.client.gui.screen.Screen` | `net.minecraft.client.gui.screens.Screen` |
| `render(DrawContext, int, int, float)` | `extractRenderState(GuiGraphicsExtractor, int, int, float)` |
| `shouldPause()` | `isPauseScreen()` |
| `addDrawableChild(w)` / `clearChildren()` | `addRenderableWidget(w)` / `clearWidgets()` |
| `textRenderer` | `getFont()` (`net.minecraft.client.gui.Font`) |
| `client` (Screen-Feld) | `minecraft` |
| `ButtonWidget` + `.dimensions(x,y,w,h)` | `Button` + `.builder(Component, OnPress).bounds(x,y,w,h)` |
| `TextFieldWidget(font, x,y,w,h, Text)` | `EditBox(font, x,y,w,h, Component)` |
| `setText` / `setPlaceholder` | `setValue` / `setHint(Component)`, `setSuggestion(String)` |
| `setChangedListener` | `setResponder` |
| `Text` (`net.minecraft.text`) | `net.minecraft.network.chat.Component` |
| `Identifier` (`net.minecraft.util`) | `net.minecraft.resources.Identifier` |
| `Identifier.of(ns, path)` / `ofVanilla(...)` | `fromNamespaceAndPath(ns, path)` / `withDefaultNamespace(...)` |
| `MinecraftClient` | `net.minecraft.client.Minecraft` |

### Bildschirm öffnen

`Minecraft.setScreen(...)` und das Feld `screen` gibt es nicht mehr.

| 1.21.11 | 26.x |
| --- | --- |
| `client.setScreen(s)` | `client.gui.setScreen(s)` |
| `client.currentScreen` | `client.gui.screen()` |
| – | `Minecraft.setScreenAndShow(s)` (sofort ein Frame, kann flackern) |

### Zeichnen: `DrawContext` → `GuiGraphicsExtractor`

| Yarn | 26.x |
| --- | --- |
| `context.fill(x1,y1,x2,y2,argb)` | `graphics.fill(...)` |
| `context.fillGradient(...)` | `graphics.fillGradient(...)` |
| `context.drawText(font, s, x, y, color, shadow)` | `graphics.text(font, s, x, y, color, shadow)` |
| zentriert | `graphics.centeredText(font, s, centerX, y, color)` |
| `context.drawTexture(pipeline, id, x, y, u, v, w, h, rw, rh, tw, th)` | `graphics.blit(pipeline, id, x, y, u, v, w, h, rw, rh, tw, th)` – **die 12-Argumente-Variante**; die kurze 10-Argumente-Variante skaliert nicht |
| `context.getMatrices()` | `graphics.pose()` (`Matrix3x2fStack`, gleiche Methoden) |
| `enableScissor` / `disableScissor` | gleich |
| `RenderPipelines.GUI_TEXTURED` (`net.minecraft.client.gl`) | `net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED` |
| `font.getWidth(s)` | `font.width(s)` |
| `font.trimToWidth(s, w)` | `font.plainSubstrByWidth(s, w)` |

### Texturen

| Yarn | 26.x |
| --- | --- |
| `net.minecraft.client.texture.NativeImage` | `com.mojang.blaze3d.platform.NativeImage` |
| `setColorArgb(x, y, c)` / `getColorArgb(x, y)` | `setPixel(x, y, c)` / `getPixel(x, y)` (ARGB), zusätzlich `setPixelABGR` |
| `NativeImageBackedTexture(Supplier, image)` | `DynamicTexture(Supplier, image)` |
| `textureManager.registerTexture(id, t)` | `register(id, t)` |
| `textureManager.destroyTexture(id)` | `release(id)` |
| `texture.upload()` | gleich |

### Sound, Tasten, Befehle

| Yarn / Fabric (1.21.11) | 26.x |
| --- | --- |
| `PositionedSoundInstance.ui(event, pitch)` | `SimpleSoundInstance.forUI(event, pitch)` |
| `SoundEvent.of(id)` | `SoundEvent.createVariableRangeEvent(id)` |
| `KeyBindingHelper.registerKeyBinding(...)` | `KeyMappingHelper.registerKeyMapping(...)` (`net.fabricmc.fabric.api.client.keymapping.v1`) |
| `KeyBinding.Category.create(id)` | `KeyMapping.Category.MISC` (weitere Konstanten vorhanden) |
| `keyBinding.wasPressed()` | `keyMapping.consumeClick()` |
| `ClientCommandManager.literal(...)` | `ClientCommands.literal(...)` |

`InputConstants.Type` heißt in 26.2 `KEYSYM`, ab 26.3 `KEYBOARD` (GLFW ist im
26.3-Client nicht mehr im Classpath). `mod26` sucht den Namen deshalb zur
Laufzeit und benutzt den GLFW-Code 71 für `G`.

## Quellen

- Fabric: <https://fabricmc.net/2026/03/14/261.html> (unobfuskiert, Loom ohne Remap)
- Fabric: <https://docs.fabricmc.net/develop/porting/mappings/>
- Mojang: <https://minecraft.net/en-us/article/minecraft-new-version-numbering-system>
