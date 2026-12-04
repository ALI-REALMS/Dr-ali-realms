package com.alirealms.impactfx;

public final class PowerPresets
{
    public static final String[] NAMES = {
        "Golden aura", "Blue energy pillar", "Red shockwave", "Charge-up (white)", "Energy burst (purple)", "Dark orb",
        "Body aura: ice flame", "Body aura: red lightning", "Body aura: blue", "Body aura: white flame", "Body aura: pink", "Matrix void (cracks, black world, green code)",
        "Dissolve: top-down (cyan edge)", "Dissolve: top-down (fire)", "Dissolve: slices (gold)", "Dissolve: hologram (blue)"
    };

    private PowerPresets() {}

    public static void apply(PowerClip c, int i)
    {
        c.offX.set(0F); c.offY.set(0F); c.offZ.set(0F);
        c.scale.set(1F); c.speed.set(1F); c.intensity.set(1F);
        c.radius.set(0.8F); c.height.set(2F); c.count.set(24);

        switch (i)
        {
            case 0:
                c.type.set(0); c.core.set(0xFFF2A0); c.edge.set(0xFF9A00); c.count.set(30); c.height.set(2.4F);
                break;
            case 1:
                c.type.set(1); c.core.set(0xE6FBFF); c.edge.set(0x1E7BFF); c.radius.set(0.7F); c.height.set(30F);
                break;
            case 2:
                c.type.set(2); c.core.set(0xFFE0D0); c.edge.set(0xFF1E1E); c.radius.set(6F); c.speed.set(1.2F);
                break;
            case 3:
                c.type.set(3); c.core.set(0xFFFFFF); c.edge.set(0x8FD0FF); c.radius.set(2.5F); c.count.set(40); c.height.set(1.6F);
                break;
            case 4:
                c.type.set(4); c.core.set(0xFFFFFF); c.edge.set(0xB000FF); c.scale.set(1.6F); c.count.set(36); c.height.set(1.2F);
                break;
            case 5:
                c.type.set(5); c.core.set(0xD9A0FF); c.edge.set(0x2A0050); c.radius.set(0.9F); c.height.set(1.8F);
                break;
            case 6:
                c.type.set(6); c.core.set(0xFFFFFF); c.edge.set(0x3FB4FF); c.count.set(24);
                break;
            case 7:
                c.type.set(6); c.core.set(0xFFB0A0); c.edge.set(0xFF1010); c.count.set(70);
                break;
            case 8:
                c.type.set(6); c.core.set(0x9FC0FF); c.edge.set(0x1530FF); c.count.set(1);
                break;
            case 9:
                c.type.set(6); c.core.set(0xFFFFFF); c.edge.set(0xB0C0D0); c.count.set(1);
                break;
            case 10:
                c.type.set(6); c.core.set(0xFFC0D8); c.edge.set(0xFF2060); c.count.set(10);
                break;
            case 11:
                c.type.set(7); c.core.set(0xC8FFD0); c.edge.set(0x00FF41); c.radius.set(9F); c.height.set(16F); c.count.set(60);
                c.speed.set(1F); c.intensity.set(1.2F); c.offY.set(0.02F);
                break;
            case 12:
                c.type.set(8); c.core.set(0xFFFFFF); c.edge.set(0x00E5FF); c.radius.set(4F); c.height.set(1.9F); c.scale.set(18F); c.count.set(40);
                c.intensity.set(1.2F);
                break;
            case 13:
                c.type.set(8); c.core.set(0xFFF0A0); c.edge.set(0xFF4A00); c.radius.set(5F); c.height.set(1.9F); c.scale.set(14F); c.count.set(40);
                c.intensity.set(1.4F);
                break;
            case 14:
                c.type.set(9); c.core.set(0xFFF6C0); c.edge.set(0xFFB300); c.radius.set(4F); c.height.set(1.9F); c.scale.set(10F); c.count.set(14);
                c.intensity.set(1.4F);
                break;
            case 15:
                c.type.set(10); c.core.set(0x7FE8FF); c.edge.set(0x30B8FF); c.radius.set(4F); c.height.set(1.9F); c.scale.set(10F); c.count.set(42);
                c.intensity.set(1.3F);
                break;
            default:
                break;
        }
    }
}
