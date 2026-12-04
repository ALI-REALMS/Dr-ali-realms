package com.alirealms.impactfx;

import mchorse.bbs_mod.camera.clips.CameraClip;
import mchorse.bbs_mod.camera.data.Position;
import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.settings.values.core.ValueLink;
import mchorse.bbs_mod.settings.values.core.ValueString;
import mchorse.bbs_mod.settings.values.numeric.ValueBoolean;
import mchorse.bbs_mod.settings.values.numeric.ValueFloat;
import mchorse.bbs_mod.settings.values.numeric.ValueInt;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.clips.ClipContext;

/** Changes the skin (texture) of a replay with a transition: colour fade or pixel dissolve. Works with ANY texture you pick. */
public class SkinClip extends CameraClip
{
    public final ValueInt actor = new ValueInt("actor", 1, 1, 64);
    /** the skin the character turns into */
    public final ValueLink to = new ValueLink("to", null);
    /** the skin it starts from; empty = whatever the character wears right now */
    public final ValueLink from = new ValueLink("from", null);
    /** typed paths (used when not empty), e.g. assets:textures/skin.png */
    public final ValueString toPath = new ValueString("toPath", "");
    public final ValueString fromPath = new ValueString("fromPath", "");
    /** 0 = colour fade, 1 = pixel dissolve */
    public final ValueInt tween = new ValueInt("tween", 1, 0, 1);
    public final ValueBoolean flash = new ValueBoolean("flash", true);
    public final ValueInt flashColor = new ValueInt("flashColor", 0xFFFFFF);
    public final ValueFloat flashWidth = new ValueFloat("flashWidth", 0.15F, 0.02F, 0.6F);
    public final ValueBoolean emission = new ValueBoolean("emission", true);
    public final ValueInt emissionPct = new ValueInt("emissionPct", 100, 0, 100);
    /** size of the dissolving blocks in texels (1, 2, 4, 8 ...) */
    public final ValueInt block = new ValueInt("block", 1, 1, 32);
    /** 0 = every block at random, 1 = a wave that spreads from the origin */
    public final ValueFloat spread = new ValueFloat("spread", 0F, 0F, 1F);
    public final ValueFloat originX = new ValueFloat("originX", 0.5F, 0F, 1F);
    public final ValueFloat originY = new ValueFloat("originY", 0.5F, 0F, 1F);
    public final ValueInt seed = new ValueInt("seed", 7, 0, 9999);

    public SkinClip()
    {
        super();

        this.add(this.actor);
        this.add(this.to);
        this.add(this.from);
        this.add(this.toPath);
        this.add(this.fromPath);
        this.add(this.tween);
        this.add(this.flash);
        this.add(this.flashColor);
        this.add(this.flashWidth);
        this.add(this.emission);
        this.add(this.emissionPct);
        this.add(this.block);
        this.add(this.spread);
        this.add(this.originX);
        this.add(this.originY);
        this.add(this.seed);

        this.title.set(ImpactAddon.SKIN_LABEL);
        this.duration.set(30);
    }

    private static boolean isError(Link l)
    {
        return l != null && l.path != null && l.path.endsWith("error.png");
    }

    private static Link resolve(String path, Link picked)
    {
        if (path != null && !path.trim().isEmpty())
        {
            try
            {
                return Link.create(path.trim());
            }
            catch (Throwable t)
            {
                return null;
            }
        }

        return isError(picked) ? null : picked;
    }

    /** the skin the character turns into (typed path wins over the picked one; BBS's "error" texture is ignored) */
    public Link toLink()
    {
        return resolve(this.toPath.get(), this.to.get());
    }

    public Link fromLink()
    {
        return resolve(this.fromPath.get(), this.from.get());
    }

    @Override
    protected void applyClip(ClipContext context, Position position)
    {}

    @Override
    protected Clip create()
    {
        return new SkinClip();
    }
}
