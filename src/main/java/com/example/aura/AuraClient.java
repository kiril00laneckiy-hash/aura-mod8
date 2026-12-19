package com.example.aura;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.glfw.GLFW;

public class AuraClient implements ClientModInitializer {

	// ---- settings (toggled in the menu) ----
	/** KillAura + AutoAim are ONE feature. */
	public static boolean killAura = false;
	/** Hold W -> run after the target (plain vanilla movement, no velocity tricks). */
	public static boolean chase = true;
	public static boolean highlight = true;
	public static boolean autoAxe = true;
	public static boolean autoShield = true;
	/** Smaller, horizontal sword with a horizontal swing animation (first person). */
	public static boolean swordTweak = true;
	/** Visual effects (client-side particles). */
	public static boolean wings = true;
	public static boolean fog = true;
	public static boolean stars = true;
	/** Dark purple "night" tint over the world. */
	public static boolean nightSky = true;
	public static double range = 4.2;
	/** How far away we look for a target to aim at / chase. */
	public static double followRange = 8.0;

	private static KeyMapping menuKey;
	private static KeyMapping toggleKey;
	private static AbstractClientPlayer target;
	private static boolean shieldHeld = false;
	private static int shieldHold = 0;
	private static int axeHold = 0;
	private static int returnSlot = -1;

	// screen shake control: view bobbing is switched off while the aura is active
	private static Boolean savedBob = null;

	@Override
	public void onInitializeClient() {
		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("auramod", "main"));
		menuKey = KeyBindingHelper.registerKeyBinding(
				new KeyMapping("key.auramod.menu", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT, category));
		toggleKey = KeyBindingHelper.registerKeyBinding(
				new KeyMapping("key.auramod.toggle", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, category));

		ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
		HudRenderCallback.EVENT.register((graphics, tickCounter) -> VisualFx.overlay(graphics));
	}

	private void onTick(Minecraft mc) {
		VisualFx.tick(mc);

		while (menuKey.consumeClick()) {
			if (mc.screen == null) {
				mc.setScreen(new AuraScreen());
			}
		}

		// R = toggle KillAura (with auto-aim)
		while (toggleKey.consumeClick()) {
			killAura = !killAura;
			if (mc.player != null) {
				mc.player.displayClientMessage(
						Component.literal("Килаура + автонаводка: " + (killAura ? "ВКЛ" : "ВЫКЛ")), true);
			}
		}

		if (mc.player == null || mc.level == null || mc.gameMode == null) {
			target = null;
			setNoBob(mc, false);
			stopShield(mc);
			return;
		}
		if (!killAura || mc.screen != null) {
			target = null;
			shieldHold = 0;
			axeHold = 0;
			restoreSlot(mc.player);
			setNoBob(mc, false);
			stopShield(mc);
			return;
		}

		LocalPlayer p = mc.player;

		// no view bobbing while the aura works -> no screen shake from walking / circling
		setNoBob(mc, true);

		// shield in the left hand: raised BEFORE a hit can land (enemy in reach and looking at us),
		// held a few ticks, then lowered again when there is no threat
		if (threatNear(mc)) {
			shieldHold = 10;
		} else if (shieldHold > 0) {
			shieldHold--;
		}
		updateShield(mc, shieldHold > 0);

		target = findTarget(mc);
		if (target == null) {
			axeHold = 0;
			restoreSlot(p);
			return;
		}
		double dist = p.distanceTo(target);

		// 0) shield break: while the target blocks, hold the AXE (its own cooldown is then used,
		//    so the hit is a full-strength one that disables the shield); back to the sword afterwards
		if (autoAxe && target.isBlocking() && dist <= range + 1.5) {
			axeHold = 4;
		} else if (axeHold > 0) {
			axeHold--;
		}
		if (axeHold > 0) {
			selectAxe(p);
		} else {
			restoreSlot(p);
		}

		// 1) auto-aim (smooth, with a dead zone, so the camera does not jerk)
		aimAt(p, target);

		// 2) auto attack when the cooldown is full (axe if the target blocks with a shield)
		if (dist <= range && p.getAttackStrengthScale(0.5f) >= 1.0f) {
			// a raised shield (item in use) stops our own hits from landing:
			// lower it for this swing, the held key raises it again on the next tick
			if (p.isUsingItem()) {
				mc.gameMode.releaseUsingItem(p);
			}
			mc.gameMode.attack(p, target);
			p.swing(InteractionHand.MAIN_HAND);
		}

		// 3) hold W -> chase: we already look at the target, so plain W (with sprint) runs after it.
		//    Movement is NOT touched, so there is no jitter and full vanilla speed.
		if (chase && mc.options.keyUp.isDown() && !p.isUsingItem() && !p.horizontalCollision
				&& p.getFoodData().getFoodLevel() > 6) {
			p.setSprinting(true);
		}
	}

	private void setNoBob(Minecraft mc, boolean active) {
		if (active) {
			if (savedBob == null) {
				savedBob = mc.options.bobView().get();
				mc.options.bobView().set(false);
			}
		} else if (savedBob != null) {
			mc.options.bobView().set(savedBob);
			savedBob = null;
		}
	}

	/** True if some player is close enough to hit us and is looking in our direction. */
	private boolean threatNear(Minecraft mc) {
		LocalPlayer p = mc.player;
		for (AbstractClientPlayer o : mc.level.players()) {
			if (o == p || !o.isAlive() || o.isSpectator()) continue;
			if (p.distanceTo(o) > 4.5) continue;
			Vec3 toMe = p.getEyePosition().subtract(o.getEyePosition());
			if (toMe.lengthSqr() < 1.0E-6) return true;
			double facing = o.getViewVector(1.0f).dot(toMe.normalize());
			if (facing > 0.4) return true;
		}
		return false;
	}

	private void updateShield(Minecraft mc, boolean enemyClose) {
		boolean want = autoShield && enemyClose && mc.player.getOffhandItem().is(Items.SHIELD);
		if (want) {
			mc.options.keyUse.setDown(true);
			shieldHeld = true;
		} else {
			stopShield(mc);
		}
	}

	private void stopShield(Minecraft mc) {
		if (shieldHeld) {
			mc.options.keyUse.setDown(false);
			shieldHeld = false;
		}
	}

	private void aimAt(LocalPlayer p, AbstractClientPlayer t) {
		Vec3 eye = p.getEyePosition();
		Vec3 to = t.getBoundingBox().getCenter();
		double dx = to.x - eye.x;
		double dy = to.y - eye.y;
		double dz = to.z - eye.z;
		double flat = Math.sqrt(dx * dx + dz * dz);

		float wantYaw = (float) (Mth.atan2(dz, dx) * 180.0 / Math.PI) - 90.0f;
		float wantPitch = (float) -(Mth.atan2(dy, flat) * 180.0 / Math.PI);

		float yawDiff = Mth.wrapDegrees(wantYaw - p.getYRot());
		float pitchDiff = wantPitch - p.getXRot();

		// dead zone: tiny errors are ignored, so the camera does not twitch
		float yawStep = Math.abs(yawDiff) < 0.6f ? 0.0f : Mth.clamp(yawDiff * 0.35f, -20.0f, 20.0f);
		float pitchStep = Math.abs(pitchDiff) < 1.0f ? 0.0f : Mth.clamp(pitchDiff * 0.3f, -10.0f, 10.0f);

		p.setYRot(p.getYRot() + yawStep);
		p.setXRot(Mth.clamp(p.getXRot() + pitchStep, -90.0f, 90.0f));
	}

	/** Select an axe from the hotbar (remembers the slot to return to). */
	private void selectAxe(LocalPlayer p) {
		int cur = p.getInventory().getSelectedSlot();
		if (p.getInventory().getItem(cur).is(ItemTags.AXES)) return;
		for (int i = 0; i < 9; i++) {
			if (p.getInventory().getItem(i).is(ItemTags.AXES)) {
				if (returnSlot == -1) returnSlot = cur;
				p.getInventory().setSelectedSlot(i);
				return;
			}
		}
	}

	/** Go back to the item that was in hand before the axe. */
	private void restoreSlot(LocalPlayer p) {
		if (returnSlot == -1 || p == null) return;
		if (p.getInventory().getItem(p.getInventory().getSelectedSlot()).is(ItemTags.AXES)) {
			p.getInventory().setSelectedSlot(returnSlot);
		}
		returnSlot = -1;
	}

	private AbstractClientPlayer findTarget(Minecraft mc) {
		AbstractClientPlayer best = null;
		double bestDist = Double.MAX_VALUE;
		for (AbstractClientPlayer p : mc.level.players()) {
			if (p == mc.player || !p.isAlive() || p.isSpectator()) continue;
			double d = mc.player.distanceTo(p);
			if (d <= followRange && d < bestDist) {
				bestDist = d;
				best = p;
			}
		}
		return best;
	}
}
