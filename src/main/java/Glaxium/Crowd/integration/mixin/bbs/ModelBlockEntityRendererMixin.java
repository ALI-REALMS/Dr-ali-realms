package Glaxium.Crowd.integration.mixin.bbs;

import mchorse.bbs_mod.blocks.entities.ModelBlockEntity;
import mchorse.bbs_mod.blocks.entities.ModelProperties;
import mchorse.bbs_mod.client.renderer.ModelBlockEntityRenderer;
import mchorse.bbs_mod.forms.entities.IEntity;
import mchorse.bbs_mod.utils.pose.Transform;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ModelBlockEntityRenderer.class)
public class ModelBlockEntityRendererMixin
{
    @Inject(method = "render", at = @At("HEAD"))
    private void bbsCrowd$syncModelBlockEntityPosition(ModelBlockEntity entity, float tickDelta, MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light, int overlay, CallbackInfo ci)
    {
        if (entity != null && entity.getWorld() != null)
        {
            IEntity iEntity = entity.getEntity();
            if (iEntity != null)
            {
                BlockPos pos = entity.getPos();
                ModelProperties properties = entity.getProperties();
                Transform transform = properties.getTransform();

                double x = pos.getX() + 0.5 + (transform != null ? transform.translate.x : 0.0);
                double y = pos.getY() + (transform != null ? transform.translate.y : 0.0);
                double z = pos.getZ() + 0.5 + (transform != null ? transform.translate.z : 0.0);

                iEntity.setPosition(x, y, z);
                iEntity.setWorld(entity.getWorld());
            }
        }
    }
}
