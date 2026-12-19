package com.example.aura.mixin;

import com.example.aura.AuraClient;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * First-person sword look: a bit smaller, lying tilted/horizontal, and a horizontal slash
 * instead of the vertical chop. Only for swords in the main hand.
 */
@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererMixin {

	/** Tilt of the sword (degrees). 90 = fully horizontal. Change to taste. */
	private static final float AURA_TILT = 70.0f;
	/** Size of the sword in hand. */
	private static final float AURA_SCALE = 0.72f;
	/** How much the sword is raised (blocks). */
	private static final float AURA_LIFT = 0.25f;
	/** How far the slash sweeps (degrees). */
	private static final float AURA_SWEEP = 70.0f;

	@Inject(method = "applyItemArmAttackTransform", at = @At("HEAD"), cancellable = true, require = 0)
	private void aura$horizontalSwing(PoseStack poseStack, HumanoidArm arm, float swingProgress, CallbackInfo ci) {
		if (!AuraClient.swordTweak) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		if (arm != mc.player.getMainArm()) return;
		if (!mc.player.getMainHandItem().is(ItemTags.SWORDS)) return;

		int side = arm == HumanoidArm.RIGHT ? 1 : -1;
		float s = Mth.sin(Mth.sqrt(swingProgress) * (float) Math.PI); // 0 -> 1 -> 0 during the swing

		// a bit higher, then smaller
		poseStack.translate(0.0f, AURA_LIFT, 0.0f);
		poseStack.scale(AURA_SCALE, AURA_SCALE, AURA_SCALE);
		// lie the sword down (tilted, not vertical)
		poseStack.mulPose(Axis.ZP.rotationDegrees(side * AURA_TILT));
		// horizontal slash: sweep sideways around the vertical axis, a bit forward
		poseStack.translate(0.0f, 0.0f, -s * 0.15f);
		poseStack.mulPose(Axis.YP.rotationDegrees(side * -s * AURA_SWEEP));

		ci.cancel();
	}
}
