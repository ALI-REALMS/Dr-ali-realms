package Glaxium.Crowd.generator;

import Glaxium.Crowd.forms.CrowdForm;
import mchorse.bbs_mod.forms.entities.IEntity;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class CrowdGenerator
{
    public static List<CrowdAgent> generate(CrowdForm form, IEntity entity, boolean isPreview)
    {
        List<CrowdAgent> agents = new ArrayList<>();
        int count = Math.max(1, form.amount.get());
        int modelCount = form.parts.getList().size();
        long baseSeed = form.seed.get();

        int type = form.crowdType.get();
        boolean ground = form.ground.get();
        float upLimit = form.groundUpLimit.get();
        float downLimit = form.groundDownLimit.get();
        float posJitter = form.posJitter.get();
        float rotJitter = form.rotJitter.get();

        World world = (entity != null) ? entity.getWorld() : null;
        double originX = (entity != null) ? entity.getX() : 0.0;
        double originY = (entity != null) ? entity.getY() : 0.0;
        double originZ = (entity != null) ? entity.getZ() : 0.0;
        double entityYaw = (entity != null) ? entity.getYaw() : 0.0;
        double yawRad = Math.toRadians(-entityYaw);

        if (type == CrowdForm.TYPE_LINE)
        {
            int cols = Math.max(1, form.gridRowsX.get());
            int rows = Math.max(1, form.gridRowsZ.get());
            float spX = form.gridSpacingX.get();
            float spZ = form.gridSpacingZ.get();

            double totalW = (cols - 1) * spX;

            for (int r = 0; r < rows && agents.size() < count; r++)
            {
                for (int c = 0; c < cols && agents.size() < count; c++)
                {
                    int i = r * cols + c;

                    double x = (cols <= 1) ? 0.0 : (-totalW / 2.0 + c * spX);
                    double z = -r * spZ;
                    float yaw = 0.0F;

                    // Deterministic jitter and model index per agent index
                    Random agentRand = new Random(baseSeed ^ (i * 3123456789L));
                    if (posJitter > 0)
                    {
                        x += (agentRand.nextFloat() - 0.5) * 2.0 * posJitter;
                        z += (agentRand.nextFloat() - 0.5) * 2.0 * posJitter;
                    }
                    if (rotJitter > 0)
                    {
                        yaw += (agentRand.nextFloat() - 0.5) * 2.0F * rotJitter;
                    }

                    double worldX = originX + (x * Math.cos(yawRad) - z * Math.sin(yawRad));
                    double worldZ = originZ + (x * Math.sin(yawRad) + z * Math.cos(yawRad));
                    double y = computeGroundY(world, worldX, originY, worldZ, ground, upLimit, downLimit, isPreview);

                    int modelIdx = modelCount > 0 ? (int) (Math.abs(baseSeed * 6364136223846793005L + i * 1442695040888963407L) % modelCount) : 0;
                    agents.add(new CrowdAgent(x, y, z, yaw, modelIdx, worldX, worldZ));
                }
            }
        }
        else if (type == CrowdForm.TYPE_CIRCLE)
        {
            float r1 = Math.max(0.1F, form.circleRadius.get());
            float r2 = Math.max(0.0F, form.circleInnerRadius.get());
            float outerR = Math.max(r1, r2);
            float innerR = Math.min(r1, r2);
            float angleDeg = Math.max(1.0F, Math.min(360.0F, form.circleAngle.get()));
            int cols = Math.max(1, form.circleRowsX.get());
            int rows = Math.max(1, form.circleRowsZ.get());
            int facing = form.circleFacing.get();

            int agentCounter = 0;
            for (int r = 0; r < rows && agents.size() < count; r++)
            {
                double radius = (rows <= 1) ? outerR : (innerR + (r / (double) (rows - 1)) * (outerR - innerR));

                for (int j = 0; j < cols && agents.size() < count; j++)
                {
                    double thetaDeg;
                    if (angleDeg >= 360.0F)
                    {
                        double stagger = (rows > 1 && cols > 1) ? ((r % 2) * (180.0 / cols)) : 0.0;
                        thetaDeg = (j / (double) cols) * 360.0 + stagger;
                    }
                    else
                    {
                        thetaDeg = -angleDeg / 2.0 + (cols <= 1 ? 0.5 : (j / (double) (cols - 1))) * angleDeg;
                    }

                    double thetaRad = Math.toRadians(thetaDeg);
                    double x = radius * Math.sin(thetaRad);
                    double z = -radius * Math.cos(thetaRad);

                    float toCenterYaw = (float) Math.toDegrees(Math.atan2(-x, -z));
                    float yaw;
                    if (facing == 0) yaw = toCenterYaw;
                    else if (facing == 1) yaw = toCenterYaw + 180.0F;
                    else if (facing == 2) yaw = toCenterYaw + 90.0F;
                    else yaw = toCenterYaw - 90.0F;

                    Random agentRand = new Random(baseSeed ^ (agentCounter * 3123456789L));
                    if (posJitter > 0)
                    {
                        x += (agentRand.nextFloat() - 0.5) * 2.0 * posJitter;
                        z += (agentRand.nextFloat() - 0.5) * 2.0 * posJitter;
                    }
                    if (rotJitter > 0)
                    {
                        yaw += (agentRand.nextFloat() - 0.5) * 2.0F * rotJitter;
                    }

                    double worldX = originX + (x * Math.cos(yawRad) - z * Math.sin(yawRad));
                    double worldZ = originZ + (x * Math.sin(yawRad) + z * Math.cos(yawRad));
                    double y = computeGroundY(world, worldX, originY, worldZ, ground, upLimit, downLimit, isPreview);

                    int modelIdx = modelCount > 0 ? (int) (Math.abs(baseSeed * 6364136223846793005L + agentCounter * 1442695040888963407L) % modelCount) : 0;
                    agents.add(new CrowdAgent(x, y, z, yaw, modelIdx, worldX, worldZ));
                    agentCounter++;
                }
            }
        }
        else if (type == CrowdForm.TYPE_STADIUM)
        {
            int cols = Math.max(1, form.stadiumRowsX.get());
            int rows = Math.max(1, form.stadiumRowsZ.get());
            float spX = form.stadiumSpacingX.get();
            float spZ = form.stadiumSpacingZ.get();
            float stepX = form.stadiumStepX.get();
            float stepY = form.stadiumStepY.get();

            double totalW = (cols - 1) * spX;

            for (int r = 0; r < rows && agents.size() < count; r++)
            {
                for (int c = 0; c < cols && agents.size() < count; c++)
                {
                    int i = r * cols + c;

                    double x = (cols <= 1 ? 0.0 : (-totalW / 2.0 + c * spX)) + r * stepX;
                    double z = -r * spZ;
                    double y = r * stepY;
                    float yaw = 0.0F;

                    Random agentRand = new Random(baseSeed ^ (i * 3123456789L));
                    if (posJitter > 0)
                    {
                        x += (agentRand.nextFloat() - 0.5) * 2.0 * posJitter;
                        z += (agentRand.nextFloat() - 0.5) * 2.0 * posJitter;
                    }
                    if (rotJitter > 0)
                    {
                        yaw += (agentRand.nextFloat() - 0.5) * 2.0F * rotJitter;
                    }

                    double worldX = originX + (x * Math.cos(yawRad) - z * Math.sin(yawRad));
                    double worldZ = originZ + (x * Math.sin(yawRad) + z * Math.cos(yawRad));

                    int modelIdx = modelCount > 0 ? (int) (Math.abs(baseSeed * 6364136223846793005L + i * 1442695040888963407L) % modelCount) : 0;
                    agents.add(new CrowdAgent(x, y, z, yaw, modelIdx, worldX, worldZ));
                }
            }
        }

        return agents;
    }

    /**
     * Searches vertically around the actor's origin within [originY - downLimit, originY + upLimit]
     * to find the nearest solid block top surface and snaps the agent directly to it.
     */
    private static double computeGroundY(World world, double worldX, double originY, double worldZ, boolean ground, float upLimit, float downLimit, boolean isPreview)
    {
        if (!ground || isPreview || world == null)
        {
            return 0.0;
        }

        try
        {
            int bx = (int) Math.floor(worldX);
            int bz = (int) Math.floor(worldZ);

            if (!world.isChunkLoaded(bx >> 4, bz >> 4))
            {
                return 0.0;
            }

            int minY = Math.max(world.getBottomY(), (int) Math.floor(originY - downLimit));
            int maxY = Math.min(world.getTopY() - 1, (int) Math.floor(originY + upLimit));

            BlockPos.Mutable mutable = new BlockPos.Mutable();

            // Scan downwards to find ground surface within allowed limits
            for (int y = maxY; y >= minY; y--)
            {
                mutable.set(bx, y, bz);
                BlockState state = world.getBlockState(mutable);

                if (state.isAir() || !state.getFluidState().isEmpty())
                {
                    continue;
                }

                VoxelShape shape = state.getCollisionShape(world, mutable, ShapeContext.absent());
                if (shape.isEmpty())
                {
                    continue;
                }

                double surfaceY = y + shape.getMax(Direction.Axis.Y);
                if (surfaceY >= (originY - downLimit) && surfaceY <= (originY + upLimit))
                {
                    return surfaceY - originY;
                }
            }
        }
        catch (Throwable ignored)
        {
        }

        return 0.0;
    }
}
