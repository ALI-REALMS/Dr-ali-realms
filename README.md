# BBS Lip Sync (addon for the BBS mod)

An independent BBS addon (mod id `bbslipsync`, Minecraft 1.21.1, Fabric). It is not related to impactfx.

## Use
1. Put a wav or ogg file in the BBS audio folder.
2. Put the `Mouth` or `Mouth RIG` model of [bbs-lip-sync](https://github.com/Wemppy4/bbs-lip-sync) in your BBS models folder and attach it to the `Head` bone of the character.
3. In a film add the **Lip Sync** clip, write the audio file name, choose texture (Mouth) or pose (Mouth RIG), then press **Generate**.
4. A keyframe preset is saved. In the `texture` (or `pose`) track put the cursor on the tick where the audio starts, right click, Presets, and pick it.

The mouth is chosen from the loudness and sharpness of the voice, so it works with any language (no speech recognition).

## Credits
Idea and mouth models: bbs-lip-sync by Wemppy4.
