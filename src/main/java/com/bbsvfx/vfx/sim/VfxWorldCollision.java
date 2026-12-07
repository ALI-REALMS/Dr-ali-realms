package com.bbsvfx.vfx.sim;

import org.joml.Vector3fc;

/** Finds the first contact along the particle's movement in world space. */
@FunctionalInterface
public interface VfxWorldCollision
{
    Hit sweep(Vector3fc from, Vector3fc to, float radius);

    record Hit(Vector3fc position, Vector3fc normal) {}
}
