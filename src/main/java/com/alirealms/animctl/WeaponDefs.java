package com.alirealms.animctl;

/**
 * The weapons of the pack (bone names and points read from their model.bbs.json): where the muzzle and the shell door are,
 * which bone is the magazine, which one is the bolt or the pump.
 */
final class WeaponDefs
{
    static final int RIFLE = 0, PISTOL = 1, SHOTGUN = 2, HEAVY = 3;

    static final class Def
    {
        final String id, label;
        final int kind;
        /** points in model units (1/16 block); null = this weapon has none */
        final float[] muzzle, shell;
        final String mag, bolt;
        /** the bolt / pump moves when it fires (automatic action) */
        final boolean cycles;

        Def(String id, String label, int kind, float[] muzzle, float[] shell, String mag, String bolt, boolean cycles)
        {
            this.id = id;
            this.label = label;
            this.kind = kind;
            this.muzzle = muzzle;
            this.shell = shell;
            this.mag = mag;
            this.bolt = bolt;
            this.cycles = cycles;
        }
    }

    static final Def[] ALL = {
        new Def("asr", "asr (assault rifle)", RIFLE, new float[] {0, 8.8F, -15.5F}, new float[] {0.9F, 8.4F, -0.8F}, "mag_and_lefthand", "bolt", true),
        new Def("bq01", "bq01 (small pistol)", PISTOL, new float[] {0, 8.25F, 1.3F}, null, "mag_and_lefthand", null, false),
        new Def("c23", "c23 (long rifle)", RIFLE, new float[] {0, 5.6F, -37.25F}, new float[] {1.4F, 5F, 9.25F}, "mag_and_lefthand", "bolt", false),
        new Def("csg19", "csg19 (compact smg)", RIFLE, new float[] {0, 13.15F, -9.8F}, new float[] {0.46F, 13.5F, -0.2F}, "mag_and_lefthand", "bolt", true),
        new Def("fmc", "fmc (rifle)", RIFLE, new float[] {0, 10.3F, -21.7F}, null, "mag_and_lefthand", null, false),
        new Def("hsp", "hsp (pistol)", PISTOL, new float[] {0, 6.1F, -8.7F}, new float[] {0, 6.7F, 4.8F}, "mag_and_lefthand", "bolt", true),
        new Def("img31", "img31 (machine gun)", HEAVY, new float[] {0, 8.25F, -29.7F}, new float[] {0.96F, 6.9F, 4.25F}, "lefthand_and_mag", "bolt", true),
        new Def("ipm", "ipm (small smg)", PISTOL, new float[] {0, 8.7F, -5.7F}, new float[] {0, 8.8F, 0.7F}, "mag_and_lefthand", "kg", true),
        new Def("iss", "iss (pistol)", PISTOL, new float[] {0, 6.1F, -8.7F}, new float[] {0, 6.7F, 4.8F}, "mag_and_lefthand", "bolt", true),
        new Def("ras1", "ras1 (sniper)", RIFLE, new float[] {0, 12.3F, -32.3F}, null, "mag_and_lefthand", "bolt", false),
        new Def("rs1db", "rs1db (shotgun)", SHOTGUN, new float[] {0.06F, 14F, -28.9F}, null, "mag_and_lefthand", "pump", true),
        new Def("rs1mahe", "rs1mahe (long shotgun)", SHOTGUN, new float[] {0.06F, 14F, -36.9F}, null, "mag_and_lefthand", "pump", true),
        new Def("sqg10", "sqg10 (rifle)", RIFLE, new float[] {0, 12F, -19.2F}, null, "mag_and_lefthand", null, false),
        new Def("t70", "t70 (heavy cannon)", HEAVY, new float[] {5F, 14.5F, -99.7F}, null, null, null, false)
    };

    private WeaponDefs() {}

    static Def get(int i)
    {
        return ALL[Math.max(0, Math.min(ALL.length - 1, i))];
    }
}
