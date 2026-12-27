package de.znerol.survivalhelfer.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import de.znerol.survivalhelfer.client.Freecam;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Freecam: Macht der Hol-Bot sein Inventar oder eine Werkbank auf, siehst du das nicht und fliegst einfach weiter. */
@Mixin(Gui.class)
public abstract class GuiFensterMixin {
	@WrapOperation(method = "setScreen", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/MouseHandler;releaseMouse()V"))
	private void survivalhelfer$mausBehalten(MouseHandler maus, Operation<Void> original) {
		if (!Freecam.verstecken(((Gui) (Object) this).screen())) {
			original.call(maus);
		}
	}

	@WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/screens/Screen;extractRenderStateWithTooltipAndSubtitles(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V"))
	private void survivalhelfer$nichtZeichnen(Screen fenster, GuiGraphicsExtractor g, int x, int y, float teil, Operation<Void> original) {
		if (!Freecam.verborgen(Minecraft.getInstance())) {
			original.call(fenster, g, x, y, teil);
		}
	}
}
