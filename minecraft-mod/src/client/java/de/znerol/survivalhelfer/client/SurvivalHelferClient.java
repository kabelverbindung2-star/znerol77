package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.mojang.blaze3d.platform.InputConstants;
import de.znerol.survivalhelfer.HelferState;
import de.znerol.survivalhelfer.SurvivalHelfer;
import de.znerol.survivalhelfer.client.mixin.LivingEntityAccessor;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.event.client.player.ClientPlayerBlockBreakEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.lwjgl.glfw.GLFW;

/**
 * Tasten, Menü und alles, was jeden Tick auf deinem Rechner passiert.
 * Alles funktioniert nur in deiner eigenen Welt (Einzelspieler, auch wenn du sie
 * für LAN öffnest). Auf fremden Servern schaltet sich alles von selbst aus.
 */
public class SurvivalHelferClient implements ClientModInitializer {
	private static final KeyMapping.Category KATEGORIE =
			KeyMapping.Category.register(Identifier.fromNamespaceAndPath(SurvivalHelfer.MOD_ID, "main"));

	/** Essen, das Auto-Essen nie anrührt (macht krank oder ist zu wertvoll). */
	private static final Set<String> KEIN_AUTO_ESSEN = Set.of(
			"rotten_flesh", "spider_eye", "poisonous_potato", "pufferfish", "suspicious_stew", "chorus_fruit");
	/** Wertvolles Essen: nur, wenn es im Auto-Essen-Fenster erlaubt ist. */
	private static final Set<String> GOLD_ESSEN = Set.of("golden_apple", "enchanted_golden_apple", "golden_carrot");

	private static final List<KeyMapping> HACK_TASTEN = new ArrayList<>();
	private static KeyMapping tasteMenu;
	private static KeyMapping tasteZoom;
	private static KeyMapping tasteFreelook;
	private static KeyMapping tasteSpeer;
	private static KeyMapping tasteDrohne;

	private static boolean sprintGesetzt;

	// Auto-Essen
	private static boolean isst;
	private static int essenTicks;
	private static int slotVorher = -1;
	private static int hungerVorher;

	private static int warnTon;

	@Override
	public void onInitializeClient() {
		Einstellungen.laden();
		Skripte.start();

		for (Hacks.Hack hack : Hacks.ALLE) {
			HACK_TASTEN.add(taste(hack.id(), hack.standardTaste()));
		}
		tasteMenu = taste("menu", GLFW.GLFW_KEY_RIGHT_SHIFT);
		tasteZoom = taste("zoom", GLFW.GLFW_KEY_C);
		tasteFreelook = taste("freelook", GLFW.GLFW_KEY_LEFT_ALT);
		tasteDrohne = taste("drohne", GLFW.GLFW_KEY_B);
		tasteSpeer = taste("speer", GLFW.GLFW_KEY_X);

		ClientTickEvents.START_CLIENT_TICK.register(Fangnetz.anfang("Auto-MLG", AutoMlg::tick));
		ClientTickEvents.START_CLIENT_TICK.register(Fangnetz.anfang("Mehrspieler-Hilfen", MehrspielerHilfen::tick));
		ClientTickEvents.START_CLIENT_TICK.register(Fangnetz.anfang("Kampf-Hilfen", Kampf::tick));
		ClientTickEvents.START_CLIENT_TICK.register(Fangnetz.anfang("Bewegung", Bewegung::tick));
		ClientTickEvents.START_CLIENT_TICK.register(Fangnetz.anfang("Sonstiges", Sonstiges::tick));
		ClientTickEvents.START_CLIENT_TICK.register(Fangnetz.anfang("Scaffold", Geruest::tick));
		Sonstiges.registrieren();
		Alltag.registrieren();
		ClientTickEvents.END_CLIENT_TICK.register(Fangnetz.ende("HUD", HudMehr::tick));
		MehrspielerHilfen.registrieren();
		ClientTickEvents.END_CLIENT_TICK.register(Fangnetz.ende("Grundfunktionen", SurvivalHelferClient::tick));
		// Mehrspieler-Menü: Knopf "Mod-Server" (auf welchen Servern die Mod laufen darf)
		net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
			if (screen instanceof net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen && !Sauber.an()) {
				net.fabricmc.fabric.api.client.screen.v1.Screens.getWidgets(screen).add(net.minecraft.client.gui.components.Button
						.builder(Component.literal("Mod-Server"), b -> client.setScreenAndShow(new ServerFreigabe(screen)))
						.bounds(6, 6, 80, 20).build());
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(Fangnetz.ende("Speer", mc -> Speer.tick(mc, tasteSpeer)));
		ClientTickEvents.END_CLIENT_TICK.register(Fangnetz.ende("Bibliothekar", Bibliothekar::tick));
		ClientTickEvents.END_CLIENT_TICK.register(Fangnetz.ende("Bilder", Bild::tick));
		ClientTickEvents.END_CLIENT_TICK.register(Fangnetz.ende("Musik", Musik::tick));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> Fangnetz.sicher("Augen des Bots", () -> Gesehen.tick(mc)));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> Fangnetz.sicher("Ohren des Bots", () -> Gehoer.tick(mc)));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> Fangnetz.sicher("Kreativ-Bau", () -> KreativBau.tick(mc)));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> Fangnetz.sicher("Portal-Merker", () -> PortalMerker.tick(mc)));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> Fangnetz.sicher("Hol-Bot", () -> HolBot.tick(mc), () -> HolBot.nachFehler(mc)));
		ClientTickEvents.END_CLIENT_TICK.register(Fangnetz.ende("Aufträge", Auftraege::tick));
		ClientTickEvents.END_CLIENT_TICK.register(Fangnetz.ende("Extras", Extras::tick));
		// Selbst hingesetzte oder gepflanzte Blöcke zählen nicht als „zurückgekommen“ (sonst hält der Bot das Feld für geschützt)
		net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((p, welt, hand, treffer) -> {
			if (welt.isClientSide()) {
				Gemerkt.gesetzt(treffer.getBlockPos(), treffer.getBlockPos().relative(treffer.getDirection()));
			}
			return InteractionResult.PASS;
		});
		Bild.anmelden();
		BildKi.anmelden();
		HolBot.anmelden();
		BasenSuche.anmelden();
		// Zuerst die KI ("!ki …"), dann Craften ("!craft …"), dann die Skript-Befehle ("!name")
		ClientSendMessageEvents.ALLOW_CHAT.register(nachricht -> !eigenerBefehl(nachricht));
		ClientPlayerBlockBreakEvents.AFTER.register((level, player, pos, state) -> {
			Fangnetz.sicher("Skripte", () -> Skripte.blockAbgebaut(pos, state));
			Fangnetz.sicher("Hol-Bot", () -> HolBot.blockAbgebaut(state));
		});

		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(SurvivalHelfer.MOD_ID, "hud"),
				(g, delta) -> Fangnetz.sicher("Anzeige", () -> HelferHud.zeichnen(g, delta)));
		HudElementRegistry.replaceElement(VanillaHudElements.CROSSHAIR, original -> (g, delta) -> {
			if (!HelferHud.fadenkreuz(g)) {
				original.extractRenderState(g, delta);
			}
		});

		AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> {
			if (level.isClientSide() && HelferState.autoTool && player == Minecraft.getInstance().player
					&& Erlaubt.hier(Minecraft.getInstance())) {
				bestesWerkzeug(player.getInventory(), level.getBlockState(pos));
			}
			return InteractionResult.PASS;
		});
	}

	/**
	 * Führt einen Befehl des Helfers aus ("!ki …", "!craft …", "!bib …", Skript-Befehle).
	 * Gibt true zurück, wenn er erkannt wurde (dann geht er nicht in den Chat).
	 */
	public static boolean eigenerBefehl(String nachricht) {
		return !(Befehle.chat(nachricht) && Ki.chat(nachricht) && Craften.chat(nachricht) && Bibliothekar.chat(nachricht) && HolBot.chat(nachricht) && Musik.chat(nachricht) && Skripte.chat(nachricht));
	}

	private static KeyMapping taste(String name, int key) {
		return KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key." + SurvivalHelfer.MOD_ID + "." + name, InputConstants.Type.KEYSYM, key, KATEGORIE));
	}

	/** Die Taste eines Hacks (für die Anzeige im Menü). */
	public static KeyMapping tasteVon(Hacks.Hack hack) {
		int i = Hacks.ALLE.indexOf(hack);
		return i >= 0 && i < HACK_TASTEN.size() ? HACK_TASTEN.get(i) : null;
	}

	/** Server, für den du beim Öffnen des Menüs "Nein" gesagt hast (dann nicht nochmal fragen, bis zum Spielende). */
	private static String neinFuer;

	/**
	 * Rechts-Shift: Menü öffnen. Auf einem noch nicht freigegebenen Server erst fragen, ob Mods dort erlaubt sind;
	 * "Ja" gibt den Server frei (wie unter "Mod-Server"), "Nein" öffnet das Menü, die Hilfen bleiben dort aber aus.
	 */
	private static void menuOeffnen(Minecraft mc) {
		net.minecraft.client.multiplayer.ServerData d = mc.getCurrentServer();
		if (d != null && mc.getSingleplayerServer() == null && !Einstellungen.serverErlaubt(d.ip) && !d.ip.equals(neinFuer)) {
			String ip = d.ip;
			mc.setScreenAndShow(new net.minecraft.client.gui.screens.ConfirmScreen(ja -> {
				if (ja) {
					Einstellungen.serverErlauben(ip);
				} else {
					neinFuer = ip;
				}
				mc.setScreenAndShow(HelferMenu.neu());
			}, Component.literal("Darfst du hier Mods benutzen?"),
					Component.literal(Einstellungen.serverAdresse(ip) + " ist noch nicht freigegeben. Gib ihn nur frei, wenn Mods "
							+ "und Hacks hier erlaubt sind (z. B. dein eigener Server). Sonst ist es gegen die Regeln und du kannst "
							+ "gebannt werden. Ohne Freigabe bleiben alle Hilfen hier aus."),
					Component.literal("Ja, hier erlaubt – freigeben"), Component.literal("Nein")));
			return;
		}
		mc.setScreenAndShow(HelferMenu.neu());
	}

	/** Tasten des Saskia Clients unter Optionen → Steuerung verstecken? (Umschalten im Menü, Bereich Aussehen.) */
	public static boolean inSteuerungVerstecken(KeyMapping k) {
		return (!Einstellungen.TASTEN_ZEIGEN.an() || Sauber.an()) && k.getCategory() == KATEGORIE;
	}

	public static KeyMapping menuTaste() {
		return tasteMenu;
	}

	public static KeyMapping speerTaste() {
		return tasteSpeer;
	}

	public static KeyMapping freelookTaste() {
		return tasteFreelook;
	}

	public static KeyMapping zoomTaste() {
		return tasteZoom;
	}

	/** Wird Zoom gerade gehalten? */
	public static boolean zoomt() {
		Minecraft mc = Minecraft.getInstance();
		return tasteZoom != null && tasteZoom.isDown() && mc.gui.screen() == null && Erlaubt.hier(mc);
	}

	// ---------------------------------------------------------------- An/aus

	/** Schaltet einen Hack und kümmert sich um alles, was dabei passieren muss. */
	public static void setzen(Minecraft mc, Hacks.Hack hack, boolean an, boolean imChat) {
		hack.setzen().accept(an);
		switch (hack.id()) {
			case "xray" -> xrayGeaendert(mc);
			case "auto_sprint" -> {
				if (!an) stoppeSprint(mc);
			}
			case "freecam" -> {
				if (an) Freecam.starten(mc);
				else Freecam.beenden(mc);
			}
			case "truhen_esp" -> HelferHud.truhenSuchen(mc);
			default -> {
			}
		}
		if (imChat && mc.player != null && !(an && !hack.istAn())) { // Einmal-Tasten (Schnell-Perle …) melden sich selbst
			mc.player.sendSystemMessage(Component.literal("[Helfer] " + hack.name() + ": ")
					.append(an ? Component.literal("AN").withStyle(ChatFormatting.GREEN)
							: Component.literal("AUS").withStyle(ChatFormatting.RED)));
		}
	}

	// ---------------------------------------------------------------- Jeden Tick

	private static void tick(Minecraft mc) {
		LocalPlayer player = mc.player;
		Stufen.tick(mc);
		Bericht.tick(mc);
		boolean eigeneWelt = Erlaubt.hier(mc);

		Skripte.tick(mc, eigeneWelt);
		Ki.tick(mc);
		AndereMods.pruefen(mc);

		if (!eigeneWelt) {
			allesAusschalten(mc, player);
			warErlaubt = false;
			return;
		}
		hacksMerken(mc, player);
		Sauber.tick(mc);

		HelferState.host = Erlaubt.eigeneWelt(mc) ? player.getUUID() : null;
		// Werte aus den Einstellungen (eingebauter Server oder MehrspielerHilfen)
		HelferState.flugTempo = Einstellungen.FLUG_TEMPO.wert();
		HelferState.abbauRadius = Einstellungen.ABBAU_GROESSE.wert();
		Waypoints.fuerAktuelleWelt(mc);

		for (int i = 0; i < Hacks.ALLE.size(); i++) {
			Hacks.Hack hack = Hacks.ALLE.get(i);
			while (HACK_TASTEN.get(i).consumeClick()) {
				setzen(mc, hack, !hack.istAn(), true);
			}
		}
		while (tasteMenu.consumeClick()) {
			menuOeffnen(mc);
		}

		// Freecam: Kamera bewegen. Ist die Kamera verloren gegangen (z. B. nach dem Sterben), Freecam beenden.
		hacksPause(mc);
		Freelook.tick(mc, tasteFreelook.isDown());
		while (!HelferState.freecam && tasteDrohne.consumeClick()) {
			// ohne Freecam gedrückt: nicht für später merken
		}
		if (HelferState.freecam) {
			if (!Freecam.aktiv() || mc.player == null) {
				Freecam.beenden(mc);
				HelferState.freecam = false;
			} else {
				while (tasteDrohne.consumeClick()) {
					Freecam.umschalten(mc);
				}
				Freecam.tick(mc);
			}
		}

		if (HelferState.autoSprint && !HelferState.freecam) {
			mc.options.keySprint.setDown(true);
			sprintGesetzt = true;
		}

		flugHoeheBegrenzen(player);

		if (HelferState.sprungOhnePause) {
			((LivingEntityAccessor) player).survivalhelfer$setNoJumpDelay(0);
		}

		if (player.tickCount % 10 == 0) {
			HelferHud.truhenSuchen(mc);
		}
		BaseEsp.tick(mc);
		GrabSpuren.tick(mc);
		BlockEsp.tick(mc);
		Kuchen.tick(mc);
		Hell.tick(mc);
		if (player.tickCount % 2 == 0) {
			BaseEsp.verpasstTick(mc);
		}
		Besucht.tick(mc);
		BaseWeg.tick(mc);
		MobRadar.tick(mc, player);

		autoEssen(mc, player);
		lebenWarnung(mc, player);
	}

	/** Beim Fliegen nicht höher als die eingestellte Höhe über dem Boden. */
	private static void flugHoeheBegrenzen(LocalPlayer player) {
		int grenze = Einstellungen.flugHoehe();
		if (grenze <= 0 || !HelferState.fly || !player.getAbilities().flying || player.isCreative() || player.isSpectator()) {
			return;
		}
		// Boden unter dem Spieler suchen (höchstens etwas tiefer als die Grenze)
		BlockPos.MutableBlockPos pos = player.blockPosition().mutable();
		double boden = Double.NaN;
		for (int i = 0; i <= grenze + 2 && pos.getY() >= player.level().getMinY(); i++) {
			BlockState state = player.level().getBlockState(pos);
			VoxelShape form = state.getCollisionShape(player.level(), pos);
			if (!form.isEmpty() && pos.getY() + form.max(Direction.Axis.Y) <= player.getY() + 0.001) {
				boden = pos.getY() + form.max(Direction.Axis.Y);
				break;
			}
			pos.move(Direction.DOWN);
		}
		Vec3 tempo = player.getDeltaMovement();
		if (Double.isNaN(boden)) {
			// Kein Boden in Reichweite: langsam nach unten
			player.setDeltaMovement(tempo.x, Math.min(tempo.y, -0.3), tempo.z);
		} else if (player.getY() > boden + grenze) {
			player.setPos(player.getX(), boden + grenze, player.getZ());
			player.setDeltaMovement(tempo.x, Math.min(tempo.y, 0), tempo.z);
		}
	}

	private static boolean warErlaubt;

	/** Diese Hilfen greifen in Tasten, Maus oder Bewegung ein. Solange der Hol-Bot steuert, stören sie ihn (z. B. liefe er mit „Jesus“ auf dem Wasser). */
	private static final java.util.Set<String> STOERT_DEN_BOT = java.util.Set.of("fliegen", "auto_sprint", "sprung_ohne_pause", "auto_laufen", "speed", "jesus",
			"spider", "elytra_fly", "boot_fly", "auto_schleichen", "auto_tool", "abbau_3x3", "auto_essen", "fast_use", "schild_brecher", "kill_aura",
			"trigger_bot", "kristall_aura", "mace_helfer", "mace_swap", "w_tap", "jump_reset", "auto_clicker", "aim_assist", "scaffold", "safe_walk",
			"parkour", "schnell_klettern", "no_slow", "auto_ruestung", "truhen_leerer", "nachfuellen", "auto_angeln", "auto_ernte", "ader_abbau", "reichweite",
			"anker_helfer");
	private static final java.util.List<Hacks.Hack> HACKS_PAUSE = new java.util.ArrayList<>();

	/** Beim Hol-Bot pausieren die störenden Hilfen, danach gehen sie wieder an. */
	private static void hacksPause(Minecraft mc) {
		if (HolBot.aktiv()) {
			for (Hacks.Hack h : Hacks.ALLE) {
				if (STOERT_DEN_BOT.contains(h.id()) && h.istAn()) {
					if (h.id().equals("auto_essen") && isst) {
						mc.options.keyUse.setDown(false);
						isst = false;
						slotVorher = -1;
					}
					h.setzen().accept(false);
					if (!HACKS_PAUSE.contains(h)) {
						HACKS_PAUSE.add(h);
					}
				}
			}
			stoppeSprint(mc);
		} else if (!HACKS_PAUSE.isEmpty()) {
			HACKS_PAUSE.forEach(h -> h.setzen().accept(true));
			HACKS_PAUSE.clear();
		}
	}

	/** Hacks bleiben wie sie waren: beim Betreten wieder anschalten, solange man drin ist jede Sekunde merken. */
	private static void hacksMerken(Minecraft mc, LocalPlayer player) {
		if (!warErlaubt) {
			warErlaubt = true;
			java.util.List<String> an = Einstellungen.aktiveHacks();
			boolean xray = false;
			for (Hacks.Hack h : Hacks.ALLE) {
				if (an.contains(h.id()) && !h.istAn() && !h.id().equals("freecam")) {
					h.setzen().accept(true);
					xray |= h.id().equals("xray");
				}
			}
			if (xray) {
				xrayGeaendert(mc);
			}
			return;
		}
		if (player.tickCount % 20 == 0) {
			java.util.List<String> an = new java.util.ArrayList<>();
			for (Hacks.Hack h : Hacks.ALLE) {
				if ((h.istAn() || HACKS_PAUSE.contains(h) || Sauber.pausiert(h)) && !h.id().equals("freecam")) {
					an.add(h.id());
				}
			}
			Einstellungen.aktiveHacksSetzen(an);
		}
	}

	private static void allesAusschalten(Minecraft mc, LocalPlayer player) {
		if (HelferState.irgendwasAn()) {
			boolean warXray = HelferState.xray;
			HelferState.allesAus();
			if (warXray) {
				xrayGeaendert(mc);
			}
			Freecam.beenden(mc);
			stoppeSprint(mc);
		}
		isst = false;
		HelferState.host = null;
		HACKS_PAUSE.clear();
		Sauber.vergessen();
		boolean gedrueckt = false;
		for (KeyMapping k : HACK_TASTEN) {
			while (k.consumeClick()) {
				gedrueckt = true;
			}
		}
		while (tasteMenu.consumeClick()) {
			gedrueckt = true;
		}
		if (gedrueckt && player != null) {
			player.sendSystemMessage(Component.literal("[Helfer] " + Erlaubt.warumNicht(mc))
					.withStyle(ChatFormatting.RED));
		}
	}

	private static void xrayGeaendert(Minecraft mc) {
		// Ohne "smartCull" zeichnet Minecraft auch Höhlen hinter Wänden.
		mc.smartCull = !HelferState.xray;
		Xray.neuZeichnen(mc);
	}

	private static void stoppeSprint(Minecraft mc) {
		if (sprintGesetzt) {
			mc.options.keySprint.setDown(false);
			sprintGesetzt = false;
		}
	}

	// ---------------------------------------------------------------- Auto-Werkzeug

	/** Nimmt aus der Schnellleiste das Werkzeug, mit dem der Block am schnellsten abgebaut ist. */
	private static void bestesWerkzeug(Inventory inv, BlockState state) {
		int bester = inv.getSelectedSlot();
		float besteGeschwindigkeit = inv.getItem(bester).getDestroySpeed(state);
		for (int i = 0; i < Inventory.SELECTION_SIZE; i++) {
			ItemStack stack = inv.getItem(i);
			if (stack.isEmpty()) {
				continue;
			}
			// Fast kaputte Werkzeuge schonen
			if (stack.isDamageableItem() && stack.getMaxDamage() - stack.getDamageValue() <= 3) {
				continue;
			}
			float tempo = stack.getDestroySpeed(state);
			if (tempo > besteGeschwindigkeit) {
				besteGeschwindigkeit = tempo;
				bester = i;
			}
		}
		if (bester != inv.getSelectedSlot()) {
			inv.setSelectedSlot(bester);
		}
	}

	// ---------------------------------------------------------------- Auto-Essen

	private static void autoEssen(Minecraft mc, LocalPlayer player) {
		Inventory inv = player.getInventory();
		if (isst) {
			essenTicks++;
			boolean fertig = player.getFoodData().getFoodLevel() > hungerVorher;
			if (fertig || essenTicks > 60 || mc.gui.screen() != null || !HelferState.autoEssen) {
				mc.options.keyUse.setDown(false);
				if (slotVorher >= 0) {
					inv.setSelectedSlot(slotVorher);
				}
				isst = false;
				slotVorher = -1;
			} else {
				mc.options.keyUse.setDown(true);
			}
			return;
		}
		if (!HelferState.autoEssen || mc.gui.screen() != null || player.isUsingItem() || HelferState.freecam
				|| player.getAbilities().instabuild || Sicht.klickbar(mc, player) || player.getFoodData().getFoodLevel() > Einstellungen.ESSEN_AB.wert() * 2) {
			return;
		}
		int besterSlot = -1;
		int besteNahrung = 0;
		for (int i = 0; i < Inventory.SELECTION_SIZE; i++) {
			ItemStack stack = inv.getItem(i);
			FoodProperties essen = stack.get(DataComponents.FOOD);
			if (essen == null) {
				continue;
			}
			String name = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
			if (KEIN_AUTO_ESSEN.contains(name) || (GOLD_ESSEN.contains(name) && !Einstellungen.ESSEN_GOLD.an())) {
				continue;
			}
			if (essen.nutrition() > besteNahrung) {
				besteNahrung = essen.nutrition();
				besterSlot = i;
			}
		}
		if (besterSlot < 0) {
			return;
		}
		slotVorher = inv.getSelectedSlot();
		inv.setSelectedSlot(besterSlot);
		hungerVorher = player.getFoodData().getFoodLevel();
		essenTicks = 0;
		isst = true;
		mc.options.keyUse.setDown(true);
	}

	// ---------------------------------------------------------------- Leben-Warnung

	private static void lebenWarnung(Minecraft mc, LocalPlayer player) {
		if (!HelferState.lebenWarnung || !player.isAlive() || player.getHealth() > Einstellungen.LEBEN_AB.wert() * 2) {
			warnTon = 0;
			return;
		}
		if (warnTon-- <= 0 && Einstellungen.LEBEN_TON.an()) {
			mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BASS, 1.0F));
			warnTon = 30;
		}
	}
}
