package com.example.aura;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;

/**
 * Client-side visuals made of particles: wings behind the back, fog around the player and
 * sparkling stars in the sky. Nothing here touches the camera, so there is no screen shake.
 */
public final class VisualFx {

	private static final int FEATHERS = 5;

	private VisualFx() {
	}

	public static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		ClientLevel level = mc.level;
		if (p == null || level == null || mc.isPaused() || p.isSpectator()) return;
		RandomSource r = p.getRandom();

		if (AuraClient.wings) wings(level, p, r);
		if (AuraClient.fog) fog(level, p, r);
		if (AuraClient.stars) stars(level, p, r);
	}

	/** Dark violet night tint over the whole view (drawn with the HUD, so it never moves the camera). */
	public static void overlay(GuiGraphics g) {
		if (!AuraClient.nightSky) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) return;
		int w = mc.getWindow().getGuiScaledWidth();
		int h = mc.getWindow().getGuiScaledHeight();
		g.fillGradient(0, 0, w, h, 0x7020006A, 0x40601E9C);
	}

	private static void wings(ClientLevel level, LocalPlayer p, RandomSource r) {
		double yaw = Math.toRadians(p.yBodyRot);
		double fx = -Math.sin(yaw);
		double fz = Math.cos(yaw);
		double rx = -Math.cos(yaw);
		double rz = -Math.sin(yaw);

		double flap = Math.sin(p.tickCount * 0.12) * Math.toRadians(14.0);
		double baseY = p.getY() + (p.isCrouching() ? 1.1 : 1.35);

		for (int side = -1; side <= 1; side += 2) {
			for (int n = 0; n < 3; n++) {
				int k = r.nextInt(FEATHERS);
				double theta = Math.toRadians(25.0 + k * 20.0) + flap;
				double len = (1.5 - k * 0.12) * (0.3 + 0.7 * r.nextDouble());
				double out = Math.sin(theta) * len;
				double up = Math.cos(theta) * len * 0.9;
				double back = 0.18 + len * 0.3;

				double x = p.getX() + rx * side * (0.12 + out) - fx * back;
				double z = p.getZ() + rz * side * (0.12 + out) - fz * back;
				double y = baseY + up;
				level.addParticle(ParticleTypes.ELECTRIC_SPARK, x, y, z, 0.0, 0.0, 0.0);
			}
		}
	}

	private static void fog(ClientLevel level, LocalPlayer p, RandomSource r) {
		for (int i = 0; i < 3; i++) {
			double ang = r.nextDouble() * Math.PI * 2.0;
			double d = 3.0 + r.nextDouble() * 9.0;
			double x = p.getX() + Math.cos(ang) * d;
			double z = p.getZ() + Math.sin(ang) * d;
			double y = p.getY() - 0.2 + r.nextDouble() * 1.4;
			level.addParticle(ParticleTypes.CLOUD, x, y, z,
					(r.nextDouble() - 0.5) * 0.01, 0.0, (r.nextDouble() - 0.5) * 0.01);
		}
	}

	private static void stars(ClientLevel level, LocalPlayer p, RandomSource r) {
		for (int i = 0; i < 2; i++) {
			double ang = r.nextDouble() * Math.PI * 2.0;
			double d = 6.0 + r.nextDouble() * 18.0;
			double x = p.getX() + Math.cos(ang) * d;
			double z = p.getZ() + Math.sin(ang) * d;
			double y = p.getY() + 3.0 + r.nextDouble() * 14.0;
			level.addParticle(ParticleTypes.END_ROD, x, y, z, 0.0, -0.002, 0.0);
		}
	}
}
