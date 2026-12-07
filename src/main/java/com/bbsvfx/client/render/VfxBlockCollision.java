package com.bbsvfx.client.render;

import com.bbsvfx.vfx.sim.VfxWorldCollision;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.CollisionView;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.List;

/** Sweeps a particle's collision bounds against Minecraft block shapes in world coordinates. */
record VfxBlockCollision(CollisionView world) implements VfxWorldCollision
{
    @Override
    public Hit sweep(Vector3fc from, Vector3fc to, float radius)
    {
        Vec3d start = new Vec3d(from.x(), from.y(), from.z());
        Vec3d end = new Vec3d(to.x(), to.y(), to.z());
        if (start.squaredDistanceTo(end) < 1e-10)
        {
            return null;
        }

        // Bound the search for malformed particle sizes.
        double extent = Math.max(0D, Math.min(2D, radius));
        Box bounds = new Box(start, end).expand(extent + 0.001D);
        List<Box> obstacles = new ArrayList<>();
        Hit overlap = null;
        double overlapDistance = Double.POSITIVE_INFINITY;
        Vec3d motion = end.subtract(start);
        for (VoxelShape shape : this.world.getBlockCollisions(null, bounds))
        {
            for (Box box : shape.getBoundingBoxes())
            {
                Box expanded = box.expand(extent);
                obstacles.add(expanded);
                if (expanded.contains(start))
                {
                    Hit contact = resolveOverlap(expanded, start, motion);
                    if (contact != null)
                    {
                        double distance = start.squaredDistanceTo(
                            contact.position().x(), contact.position().y(), contact.position().z());
                        if (distance < overlapDistance)
                        {
                            overlap = contact;
                            overlapDistance = distance;
                        }
                    }
                }
            }
        }

        if (overlap != null)
        {
            return overlap;
        }
        BlockHitResult hit = Box.raycast(obstacles, start, end, BlockPos.ORIGIN);
        if (hit == null)
        {
            return null;
        }
        Vec3d point = hit.getPos();
        return new Hit(new Vector3f((float) point.x, (float) point.y, (float) point.z), hit.getSide().getUnitVector());
    }

    private static Hit resolveOverlap(Box box, Vec3d start, Vec3d motion)
    {
        double nearX = start.x - box.minX;
        double farX = box.maxX - start.x;
        double nearY = start.y - box.minY;
        double farY = box.maxY - start.y;
        double nearZ = start.z - box.minZ;
        double farZ = box.maxZ - start.z;
        double x = Math.min(nearX, farX);
        double y = Math.min(nearY, farY);
        double z = Math.min(nearZ, farZ);
        Vector3f normal = new Vector3f();
        double distance;
        if (x <= y && x <= z)
        {
            normal.x = nearX < farX ? -1F : 1F;
            distance = x;
        }
        else if (y <= z)
        {
            normal.y = nearY < farY ? -1F : 1F;
            distance = y;
        }
        else
        {
            normal.z = nearZ < farZ ? -1F : 1F;
            distance = z;
        }
        if (motion.x * normal.x + motion.y * normal.y + motion.z * normal.z >= 0D)
        {
            return null;
        }
        Vector3f point = new Vector3f((float) start.x, (float) start.y, (float) start.z);
        return new Hit(point.fma((float) distance, normal), normal);
    }
}
