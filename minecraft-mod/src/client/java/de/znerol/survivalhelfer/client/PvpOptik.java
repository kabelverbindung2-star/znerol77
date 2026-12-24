package de.znerol.survivalhelfer.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.HumanoidArm;

/** Freie Sicht im Kampf: kleine Offhand, niedriges Feuer, keine Explosionen, kein großes Totem, kein Wackeln. Nur Optik. */
public final class PvpOptik {
	public static final Einstellungen.Zahl KLEINE_OFFHAND = new Einstellungen.Zahl("kleine_offhand", 0, 1, 0);
	/** Größe in Prozent. */
	public static final Einstellungen.Zahl OFFHAND_GROESSE = new Einstellungen.Zahl("offhand_groesse", 20, 100, 55);
	public static final Einstellungen.Zahl LOW_FIRE = new Einstellungen.Zahl("low_fire", 0, 1, 0);
	/** Wie viel vom Feuer noch zu sehen ist, in Prozent. */
	public static final Einstellungen.Zahl FEUER_HOEHE = new Einstellungen.Zahl("feuer_hoehe", 0, 100, 40);
	public static final Einstellungen.Zahl KEINE_EXPLOSION = new Einstellungen.Zahl("keine_explosion", 0, 1, 0);
	public static final Einstellungen.Zahl KEIN_TOTEM = new Einstellungen.Zahl("kein_totem_bild", 0, 1, 0);
	public static final Einstellungen.Zahl KEIN_WACKELN = new Einstellungen.Zahl("kein_wackeln", 0, 1, 0);

	public static final Einstellungen.Zahl KEIN_NEBEL = new Einstellungen.Zahl("kein_nebel", 0, 1, 0);

	private PvpOptik() {
	}

	public static boolean an(Einstellungen.Zahl was) {
		return was.an() && !Sauber.an() && Erlaubt.hier(Minecraft.getInstance());
	}

	/** Um die Stelle, an der die Hand das Item hält, verkleinern und etwas nach unten rücken. */
	public static void offhand(PoseStack pose, HumanoidArm arm) {
		if (!an(KLEINE_OFFHAND)) {
			return;
		}
		float s = OFFHAND_GROESSE.wert() / 100F, x = arm == HumanoidArm.RIGHT ? 0.56F : -0.56F;
		pose.translate(x, -0.52F - (1 - s) * 0.12F, -0.72F);
		pose.scale(s, s, s);
		pose.translate(-x, 0.52F, 0.72F);
	}

	/** So viel rückt das Feuer nach unten. */
	public static float feuerTiefer() {
		return an(LOW_FIRE) ? (100 - FEUER_HOEHE.wert()) / 100F * 0.35F : 0; // die Flammen gehen etwa bis zur Bildmitte, das sind 0,35
	}

	/** Windkugeln (kleiner Radius) bleiben zu sehen. */
	public static boolean ohneExplosion(float radius) {
		return radius >= 2.5F && an(KEINE_EXPLOSION);
	}
}
