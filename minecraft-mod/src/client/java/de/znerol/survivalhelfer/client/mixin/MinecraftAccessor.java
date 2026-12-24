package de.znerol.survivalhelfer.client.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Fast-Use: die Wartezeit zwischen zwei Rechtsklicks auf 0 setzen. */
@Mixin(Minecraft.class)
public interface MinecraftAccessor {
	@Accessor("rightClickDelay")
	void survivalhelfer$setRightClickDelay(int ticks);

	@Accessor("rightClickDelay")
	int survivalhelfer$getRightClickDelay();

	/** Rechtsklick, wie wenn du die Taste drückst (für den Hol-Bot, während dein Menü offen ist). */
	@org.spongepowered.asm.mixin.gen.Invoker("startUseItem")
	void survivalhelfer$rechtsklick();
}
