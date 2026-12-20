# NavenModern SkyBoxes

OptiFine-style skybox support extracted from NavenModern.

## Contents

- `SkyBoxes.java` — module settings and lifecycle.
- `SkyBoxRenderer.java` — OptiFine `sky.properties` loading, texture handling, blending, rotation, fade timing, and six-face sky rendering.
- `MixinLevelRenderer.java` — render hook and resource-reload cache cleanup.
- `integration/` — host-project registration notes.

## Target

- Minecraft 1.20.1
- Java 17
- Forge 1.20.1
- SpongePowered Mixin
- NavenModern module framework

This is source code for integration into NavenModern or a compatible client. It is not a standalone Forge mod.

## Install

1. Copy the Java files into the matching package paths under `src/main/java`.
2. Register `new SkyBoxes()` in `ModuleManager`.
3. Add `MixinLevelRenderer` to the client list in the existing `Naven-Modern.mixins.json`.
4. Rebuild the client.

See `integration/INTEGRATION.txt` for the exact registration points and host-side dependencies.
