package com.example.matchlock_mod.mixin;

import com.example.matchlock_mod.MatchlockMod;
import com.example.matchlock_mod.MatchlockModClient;
import com.example.matchlock_mod.client.MusketArmAnimator;
import com.example.matchlock_mod.config.MatchlockModConfig;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import net.minecraft.util.Hand;
import net.minecraft.util.math.RotationAxis;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HeldItemRenderer.class)
public class HeldItemRendererMixin {
    // Tâm bone root [0, 8.6, 5.5] quy đổi sang không gian applyEquipOffset (display scale=0.75, translate=[-1.5, 2.25, -3.5])
    private static final float ROOT_PIVOT_X = -0.09375f;
    private static final float ROOT_PIVOT_Y =  0.16875f;
    private static final float ROOT_PIVOT_Z =  0.0390625f;
    private static final float GEO_PX_TO_HELD = 0.75f / 16.0f;

    @Inject(method = "renderFirstPersonItem", at = @At("HEAD"), cancellable = true)
    private void matchlockMod$hideSeparateOffhand(
        AbstractClientPlayerEntity player,
        float tickDelta,
        float pitch,
        Hand hand,
        float swingProgress,
        ItemStack item,
        float equipProgress,
        MatrixStack matrices,
        VertexConsumerProvider vertexConsumers,
        int light,
        CallbackInfo ci
    ) {
        if (hand == Hand.OFF_HAND && player.getMainHandStack().isOf(MatchlockMod.MATCHLOCK_MUSKET)) {
            ci.cancel();
        }
    }

    @Inject(
        method = "renderFirstPersonItem",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/render/item/HeldItemRenderer;renderItem(Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/render/model/json/ModelTransformationMode;ZLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
            shift = At.Shift.BEFORE
        )
    )
    private void matchlockMod$alignMusketCenterOrSight(
        AbstractClientPlayerEntity player,
        float tickDelta,
        float pitch,
        Hand hand,
        float swingProgress,
        ItemStack item,
        float equipProgress,
        MatrixStack matrices,
        VertexConsumerProvider vertexConsumers,
        int light,
        CallbackInfo ci
    ) {
        if (!item.isOf(MatchlockMod.MATCHLOCK_MUSKET) || hand != Hand.MAIN_HAND) {
            return;
        }
        float adsT = MatchlockModClient.getSmoothAimProgress(tickDelta);
        float inspectT = MusketArmAnimator.getInspectCenterFactor();
        if (adsT <= 0.001f && inspectT <= 0.001f) {
            return;
        }
        MatchlockModConfig cfg = MatchlockModConfig.get();
        int side = (player.getMainArm() == Arm.RIGHT) ? 1 : -1;

        // Chuẩn hóa nếu đang chuyển nhanh giữa inspect và ngắm (không bao giờ giật/cộng dồn kép)
        float denom = Math.max(1.0f, adsT + inspectT);
        float ox = (cfg.adsOffsetX * adsT + cfg.inspectOffsetX * inspectT) / denom;
        float oy = ((cfg.adsOffsetY + equipProgress * 0.6f) * adsT
            + (cfg.inspectOffsetY + equipProgress * 0.6f) * inspectT) / denom;
        float oz = (cfg.adsOffsetZ * adsT + cfg.inspectOffsetZ * inspectT) / denom;

        // Dịch trước renderItem nên CẢ SÚNG LẪN 2 TAY đều di chuyển mượt ra giữa màn hình
        matrices.translate(side * ox, oy, oz);
    }

    @Inject(
        method = "renderFirstPersonItem",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/render/item/HeldItemRenderer;renderItem(Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/render/model/json/ModelTransformationMode;ZLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
            shift = At.Shift.AFTER
        )
    )
    private void matchlockMod$renderTwoFirstPersonArms(
        AbstractClientPlayerEntity player,
        float tickDelta,
        float pitch,
        Hand hand,
        float swingProgress,
        ItemStack item,
        float equipProgress,
        MatrixStack matrices,
        VertexConsumerProvider vertexConsumers,
        int light,
        CallbackInfo ci
    ) {
        if (!item.isOf(MatchlockMod.MATCHLOCK_MUSKET) || hand != Hand.MAIN_HAND) {
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        PlayerEntityRenderer playerRenderer =
            (PlayerEntityRenderer) client.getEntityRenderDispatcher().getRenderer(player);
        Arm arm = player.getMainArm();
        int side = (arm == Arm.RIGHT) ? 1 : -1;

        MatchlockModConfig cfg = MatchlockModConfig.get();
        float follow = cfg.armFollowStrength;
        float aimT = MatchlockModClient.getSmoothAimProgress(tickDelta);
        MusketArmAnimator.ArmPose pose = MusketArmAnimator.sample(aimT);

        // Áp dụng transform của bone root (dấu -posX khớp quy ước GeckoLib 4) để 2 tay bám sát theo súng
        matrices.push();
        matrices.translate(side * ROOT_PIVOT_X, ROOT_PIVOT_Y, ROOT_PIVOT_Z);
        matrices.translate(
            side * (-pose.rootPosX) * GEO_PX_TO_HELD * follow,
            pose.rootPosY * GEO_PX_TO_HELD * follow,
            pose.rootPosZ * GEO_PX_TO_HELD * follow
        );
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(side * pose.rootRotZ * follow));
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(side * -pose.rootRotY * follow));
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-pose.rootRotX * follow));
        matrices.translate(-side * ROOT_PIVOT_X, -ROOT_PIVOT_Y, -ROOT_PIVOT_Z);

        // Tay trước đỡ ốp lót / thao tác mồi thuốc, đổ thuốc, rút & tống thông nòng, mở chảo inspect
        matrices.push();
        matrices.translate(
            side * (cfg.leftArmX + pose.leftAddX * follow),
            cfg.leftArmY + pose.leftAddY * follow,
            cfg.leftArmZ + pose.leftAddZ * follow
        );
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(side * (cfg.leftArmRotY + pose.leftAddRotY * follow)));
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(cfg.leftArmRotX + pose.leftAddRotX * follow));
        matrices.translate(side * -0.3125f, -0.125f, 0.0f);
        if (side > 0) {
            playerRenderer.renderLeftArm(matrices, vertexConsumers, light, player);
        } else {
            playerRenderer.renderRightArm(matrices, vertexConsumers, light, player);
        }
        matrices.pop();

        // Tay sau nắm cổ báng / bóp cò
        matrices.push();
        matrices.translate(
            side * (cfg.rightArmX + pose.rightAddX * follow),
            cfg.rightArmY + pose.rightAddY * follow,
            cfg.rightArmZ + pose.rightAddZ * follow
        );
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(side * (cfg.rightArmRotY + pose.rightAddRotY * follow)));
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(cfg.rightArmRotX + pose.rightAddRotX * follow));
        matrices.translate(side * 0.3125f, -0.125f, 0.0f);
        if (side > 0) {
            playerRenderer.renderRightArm(matrices, vertexConsumers, light, player);
        } else {
            playerRenderer.renderLeftArm(matrices, vertexConsumers, light, player);
        }
        matrices.pop();

        matrices.pop();
    }
}
