package de.znerol.survivalhelfer.client.mixin;

import de.znerol.survivalhelfer.client.SurvivalHelferClient;
import java.util.Arrays;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.options.controls.KeyBindsList;
import org.apache.commons.lang3.ArrayUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Optionen → Steuerung: die Tasten des Saskia Clients verstecken (umschaltbar im Menü). */
@Mixin(KeyBindsList.class)
public abstract class KeyBindsListMixin {
	@Redirect(method = "<init>", at = @At(value = "INVOKE",
			target = "Lorg/apache/commons/lang3/ArrayUtils;clone([Ljava/lang/Object;)[Ljava/lang/Object;"))
	private Object[] survivalhelfer$ohneEigene(Object[] tasten) {
		return Arrays.stream(ArrayUtils.clone(tasten))
				.filter(t -> !(t instanceof KeyMapping k && SurvivalHelferClient.inSteuerungVerstecken(k)))
				.toArray(KeyMapping[]::new);
	}
}
