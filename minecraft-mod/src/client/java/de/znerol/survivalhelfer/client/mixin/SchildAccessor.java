package de.znerol.survivalhelfer.client.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Die vier Zeilen vom Schild-Fenster: Server benutzen es als Eingabefeld (Suche, Menge, Preis). */
@Mixin(AbstractSignEditScreen.class)
public interface SchildAccessor {
	@Accessor("messages")
	String[] survivalhelfer$zeilen();
}
