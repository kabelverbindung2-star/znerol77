package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;

/** Alle Mob-Arten, die man auswählen kann: jede, für die es ein Spawn-Ei gibt. */
public final class MobArten {
	/** Eine Mob-Art. {@code ei} ist das Spawn-Ei, das als Bild gezeigt wird. */
	public record Art(EntityType<?> typ, String id, Item ei, boolean monster) {
		public String name() {
			return typ.getDescription().getString();
		}
	}

	private static List<Art> alle;
	private static final Map<EntityType<?>, String> IDS = new IdentityHashMap<>();

	private MobArten() {
	}

	public static List<Art> alle() {
		if (alle == null) {
			List<Art> liste = new ArrayList<>();
			BuiltInRegistries.ENTITY_TYPE.stream().forEach(typ -> {
				Identifier key = BuiltInRegistries.ENTITY_TYPE.getKey(typ);
				Optional<Item> ei = BuiltInRegistries.ITEM.getOptional(
						Identifier.fromNamespaceAndPath(key.getNamespace(), key.getPath() + "_spawn_egg"));
				ei.ifPresent(item -> liste.add(new Art(typ, id(typ), item, typ.getCategory() == MobCategory.MONSTER)));
			});
			alle = liste;
		}
		return alle;
	}

	/** Name einer Art ohne "minecraft:", z. B. "creeper". */
	public static String id(EntityType<?> typ) {
		return IDS.computeIfAbsent(typ, t -> {
			Identifier key = BuiltInRegistries.ENTITY_TYPE.getKey(t);
			return key.getNamespace().equals("minecraft") ? key.getPath() : key.toString();
		});
	}

	public static List<String> monsterIds() {
		List<String> ids = new ArrayList<>();
		for (Art art : alle()) {
			if (art.monster()) {
				ids.add(art.id());
			}
		}
		return ids;
	}

	public static boolean gewaehlt(EntityType<?> typ) {
		return Einstellungen.mobAuswahl().contains(id(typ));
	}
}
