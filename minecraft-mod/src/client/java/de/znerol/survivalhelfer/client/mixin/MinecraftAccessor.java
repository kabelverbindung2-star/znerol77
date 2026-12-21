package de.znerol.survivalhelfer.client.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Fast-Use: die Wartezeit zwischen zwei Rechtsklicks auf 0 setzen. */
@Mixin(Minecraft.class)
public interface MinecraftAccessor {
	@Accessor("rightClickDelay")
	void survivalhelfer$setRightClickDelay(int ticks);
}
