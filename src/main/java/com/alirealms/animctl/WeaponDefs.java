package com.alirealms.animctl;

/**
 * The weapons of the pack (bone names and points read from their model.bbs.json) with how each one really fires:
 * how fast, what its action does between shots (automatic bolt, bolt-action, pump) and how big its flash is.
 */
final class WeaponDefs
{
    static final int RIFLE = 0, PISTOL = 1, SHOTGUN = 2, HEAVY = 3;
    /** the bolt moves with every shot / the bolt handle is worked by hand after the shot / the pump slides after the shot / nothing moves */
    static final int AUTO = 0, BOLT = 1, PUMP = 2, NONE = 3;

    static final class Def
    {
        final String id, label;
        final int kind, action;
        /** points in model units (1/16 block); null = this weapon has none */
        final float[] muzzle, shell;
        final String mag, bolt;
        /** ticks between two shots (20 ticks = 1 second; 2 = 600 rounds per minute) */
        final float interval;
        /** length of the muzzle flash in model units */
        final float flashLen;
        /** ticks after the shot when the casing flies out (-1 = none) */
        final float eject;
        final float recoil;

        Def(String id, String label, int kind, int action, float[] muzzle, float[] shell, String mag, String bolt,
            float interval, float flashLen, float eject, float recoil)
        {
            this.id = id;
            this.label = label;
            this.kind = kind;
            this.action = action;
            this.muzzle = muzzle;
            this.shell = shell;
            this.mag = mag;
            this.bolt = bolt;
            this.interval = interval;
            this.flashLen = flashLen;
            this.eject = eject;
            this.recoil = recoil;
        }
    }

    static final Def[] ALL = {
        new Def("asr", "asr (assault rifle, automatic)", RIFLE, AUTO, new float[] {0, 8.8F, -15.5F}, new float[] {0.9F, 8.4F, -0.8F}, "mag_and_lefthand", "bolt", 2F, 16F, 1F, 0.8F),
        new Def("bq01", "bq01 (small pistol)", PISTOL, NONE, new float[] {0, 8.25F, 1.3F}, null, "mag_and_lefthand", null, 5F, 5F, 1F, 1F),
        new Def("c23", "c23 (marksman rifle, semi-auto)", RIFLE, AUTO, new float[] {0, 5.6F, -37.25F}, new float[] {1.4F, 5F, 9.25F}, "mag_and_lefthand", "bolt", 6F, 20F, 1F, 1.3F),
        new Def("csg19", "csg19 (compact smg, very fast)", RIFLE, AUTO, new float[] {0, 13.15F, -9.8F}, new float[] {0.46F, 13.5F, -0.2F}, "mag_and_lefthand", "bolt", 1.6F, 9F, 1F, 0.6F),
        new Def("fmc", "fmc (rifle, automatic)", RIFLE, NONE, new float[] {0, 10.3F, -21.7F}, null, "mag_and_lefthand", null, 2.4F, 14F, 1F, 0.8F),
        new Def("hsp", "hsp (pistol, semi-auto)", PISTOL, AUTO, new float[] {0, 6.1F, -8.7F}, new float[] {0, 6.7F, 4.8F}, "mag_and_lefthand", "bolt", 5F, 7F, 1F, 1.1F),
        new Def("img31", "img31 (machine gun)", HEAVY, AUTO, new float[] {0, 8.25F, -29.7F}, new float[] {0.96F, 6.9F, 4.25F}, "lefthand_and_mag", "bolt", 1.7F, 20F, 1F, 1F),
        new Def("ipm", "ipm (small smg, fast)", PISTOL, AUTO, new float[] {0, 8.7F, -5.7F}, new float[] {0, 8.8F, 0.7F}, "mag_and_lefthand", "kg", 2F, 6F, 1F, 0.7F),
        new Def("iss", "iss (pistol, semi-auto)", PISTOL, AUTO, new float[] {0, 6.1F, -8.7F}, new float[] {0, 6.7F, 4.8F}, "mag_and_lefthand", "bolt", 4.5F, 7F, 1F, 1.1F),
        new Def("ras1", "ras1 (sniper, bolt-action)", RIFLE, BOLT, new float[] {0, 12.3F, -32.3F}, null, "mag_and_lefthand", "bolt", 28F, 26F, 14F, 2.2F),
        new Def("rs1db", "rs1db (shotgun, pump)", SHOTGUN, PUMP, new float[] {0.06F, 14F, -28.9F}, null, "mag_and_lefthand", "pump", 16F, 24F, 9F, 2.4F),
        new Def("rs1mahe", "rs1mahe (long shotgun, pump)", SHOTGUN, PUMP, new float[] {0.06F, 14F, -36.9F}, null, "mag_and_lefthand", "pump", 24F, 26F, 14F, 2.4F),
        new Def("sqg10", "sqg10 (rifle, burst)", RIFLE, NONE, new float[] {0, 12F, -19.2F}, null, "mag_and_lefthand", null, 3F, 14F, 1F, 0.9F),
        new Def("t70", "t70 (heavy cannon)", HEAVY, NONE, new float[] {5F, 14.5F, -99.7F}, null, null, null, 40F, 60F, -1F, 3F)
    };

    private WeaponDefs() {}

    static Def get(int i)
    {
        return ALL[Math.max(0, Math.min(ALL.length - 1, i))];
    }

    /** ticks between shots: the clip's own value, or the weapon's real one when it is 0 */
    static float interval(WeaponClip c, Def d)
    {
        return c.rate.get() > 0 ? c.rate.get() : d.interval;
    }

    static float shotTick(WeaponClip c, Def d, int i)
    {
        return c.delay.get() + i * interval(c, d);
    }
}
