# Unity Player integration

**Unity Playback** in BBS VFX settings uses the Windows x64 Unity Player for matching presets during Film playback and scrubbing. The Player advances each active particle system in a shared scene, renders the original Unity prefabs with URP, and returns color and depth over authenticated localhost. Requests run outside Minecraft's render thread. For small camera moves, the compositor reprojects the most recent compatible depth frame.

## Install into a Minecraft instance

- Place the Fabric addon JAR in `minecraft/mods`.
- Copy the complete built `vfx-runtime` directory into `minecraft/config/bbs`. Keep `BbsVfxPlayer.exe`, `UnityPlayer.dll`, `BbsVfxPlayer_Data`, and the other Player files together.
- Copy the generated `.bbsvfxbundle` and the corresponding `.bbsvfx.json` into `minecraft/config/bbs/vfx`, alongside the existing folders of Unity assets.

## Export new presets

In a Unity 6.6 URP project, place the runtime source under `Assets/BbsVfx`, and place the effect folders under `Assets/VfxPacks`. Keep prefab paths and their `.meta` files so references and existing BBS effect IDs resolve. Build for Windows x64 with `BbsVfxBuild.BuildWindows` and pass `-bbsOutput` with the destination folder. Pass `-bbsReuseBundles` when only the Player changed. The generated manifest gives each prefab the same ID as the raw folder importer, so existing BBS clips can resolve the native preset without edits.

The Player handles up to eight eligible clips per view, requesting frames at up to 30 Hz with up to 640 pixels on the longest edge. The compositor uses baked Unity particle depth where available, with a Replay anchor estimate for remaining pixels. Pending Unity frames stay on the Unity path. The Java renderer handles the effect picker, Minecraft block collisions, per-emitter timeline edits, additional clips past the limit, and batches the Player cannot load.
