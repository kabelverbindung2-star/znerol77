package de.znerol.survivalhelfer.client;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;

/** NUR TEST, vor dem Veröffentlichen löschen. */
final class TestHaken {
	private static volatile int lag;

	static final Path BF = Path.of("/tmp/claude-0/s/570779587778/scratchpad/befehle");
	static int t;

	static void an() {
		System.setProperty("holbot.debug", "true");
		ClientTickEvents.END_CLIENT_TICK.register(TestHaken::tick);
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(srv -> {
			for (var pl : srv.getPlayerList().getPlayers()) {
				for (var e : pl.level().getEntities(pl, pl.getBoundingBox().inflate(12), e -> e instanceof net.minecraft.world.entity.projectile.hurtingprojectile.windcharge.WindCharge)) {
					de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("WINDS t={} kugel={} spieler={} fall={}", srv.getTickCount(), String.format("%.2f", e.getY()), String.format("%.2f", pl.getY()), String.format("%.1f", pl.fallDistance));
				}
			}
		});
		net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.BEFORE.register((w, pl, pos, st, be) -> !geschuetzt(pos));
		net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((pl, w, h, hit) -> !w.isClientSide() && geschuetzt(hit.getBlockPos())
				? net.minecraft.world.InteractionResult.FAIL : net.minecraft.world.InteractionResult.PASS);
	}

	static volatile int[] schutz;

	static boolean geschuetzt(net.minecraft.core.BlockPos b) {
		int[] s = schutz;
		return s != null && Math.max(Math.abs(b.getX() - s[0]), Math.abs(b.getZ() - s[1])) <= s[2];
	}

	static void tick(Minecraft mc) {
		if (mc.player == null || mc.getSingleplayerServer() == null) {
			return;
		}
		t++;
		if (t % 40 == 0) {
			var p = mc.player;
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("TH {} {} hp={} f={} bot={} [{}] {} hand={} scr={} fps={} tps={}", String.format("%.1f/%.1f/%.1f", p.getX(), p.getY(), p.getZ()),
					p.level().dimension().identifier().getPath(), (int) p.getHealth(), p.getFoodData().getFoodLevel(), HolBot.aktiv(), HolBot.wasMachtEr(), Reise.was(),
					p.getMainHandItem().getItem(), mc.gui.screen() == null ? "-" : mc.gui.screen().getClass().getSimpleName(), mc.getFps(), p.level().tickRateManager().tickrate());
		}
		if (mc.player != null && mc.player.hurtTime == 9) {
			var pp = mc.player;
			var n = pp.level().getEntities(pp, pp.getBoundingBox().inflate(6), e -> e instanceof net.minecraft.world.entity.monster.Enemy);
			StringBuilder sb = new StringBuilder();
			for (var e : n) { sb.append(e.getName().getString()).append(String.format(" %.1f/%.1f/%.1f", e.getX(), e.getY(), e.getZ())).append("; "); }
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("TEST GETROFFEN {} hp={} von {}", String.format("%.1f/%.1f/%.1f", pp.getX(), pp.getY(), pp.getZ()), pp.getHealth(), sb);
		}
		if (mc.player.getMainHandItem().is(net.minecraft.world.item.Items.MACE) && !mc.player.onGround() && mc.player.getDeltaMovement().y < -0.2) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("MACE yaw={} pitch={} y={}", mc.player.getYRot(), mc.player.getXRot(), mc.player.getY());
		}
		if (Files.exists(BF)) {
			try {
				List<String> zeilen = Files.readAllLines(BF);
				Files.delete(BF);
				var server = mc.getSingleplayerServer();
				for (String z : zeilen) {
					if (z.equals("RESPAWN")) {
						mc.player.respawn();
						mc.setScreenAndShow(null);
					} else if (z.startsWith("PROP ")) {
						String[] kv = z.substring(5).split("=", 2);
						System.setProperty(kv[0], kv[1]);
					} else if (z.startsWith("EIGEN ")) {
						SurvivalHelferClient.eigenerBefehl(z.substring(6));
					} else if (z.startsWith("HOL ")) {
						HolBot.chat("!hol " + z.substring(4));
					} else if (z.startsWith("SCHUTZ ")) {
						String[] t = z.split(" ");
						schutz = t.length < 4 ? null : new int[] {Integer.parseInt(t[1]), Integer.parseInt(t[2]), Integer.parseInt(t[3])};
					} else if (z.startsWith("TPS ")) {
						server.execute(() -> server.tickRateManager().setTickRate(Float.parseFloat(z.substring(4))));
					} else if (z.startsWith("LAG ")) {
						lag = Integer.parseInt(z.substring(4));
						try {
							io.netty.channel.Channel ch = null;
							for (java.lang.reflect.Field f : net.minecraft.network.Connection.class.getDeclaredFields()) {
								if (f.getType() == io.netty.channel.Channel.class) {
									f.setAccessible(true);
									ch = (io.netty.channel.Channel) f.get(mc.getConnection().getConnection());
								}
							}
							if (ch.pipeline().get("testlag") == null) {
								ch.pipeline().addFirst("testlag", new io.netty.channel.ChannelDuplexHandler() {
									@Override
									public void channelRead(io.netty.channel.ChannelHandlerContext c, Object m) {
										c.executor().schedule(() -> { c.fireChannelRead(m); c.fireChannelReadComplete(); }, lag / 2, java.util.concurrent.TimeUnit.MILLISECONDS);
									}
									@Override
									public void write(io.netty.channel.ChannelHandlerContext c, Object m, io.netty.channel.ChannelPromise pr) {
										c.executor().schedule(() -> { c.writeAndFlush(m, pr); }, lag / 2, java.util.concurrent.TimeUnit.MILLISECONDS);
									}
								});
							}
							de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("LAG an {}", lag);
						} catch (Exception e) {
							de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("LAG geht nicht", e);
						}
					} else if (z.startsWith("KI ")) {
						Ki.chat("!ki " + z.substring(3));
					} else if (z.startsWith("HACK ")) {
						Hacks.ALLE.stream().filter(h -> h.id().equals(z.substring(5))).forEach(h -> SurvivalHelferClient.setzen(mc, h, !h.istAn(), false));
					} else if (z.startsWith("KLICK ")) {
						mc.options.keyAttack.setDown(z.endsWith("1"));
					} else if (z.startsWith("BILD ")) {
						System.setProperty("testbild", z.substring(5));
					} else if (z.startsWith("MENUE ")) {
						try {
							var f = HelferMenu.class.getDeclaredField("offen");
							f.setAccessible(true);
							f.set(null, z.substring(6));
							mc.setScreenAndShow(z.endsWith("ZU") ? null : HelferMenu.neu());
						} catch (ReflectiveOperationException e) {
							de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("MENUE geht nicht", e);
						}
					} else if (z.startsWith("ZAHL ")) {
						new Einstellungen.Zahl(z.split(" ")[1], 0, 100000, 0).setzen(Integer.parseInt(z.split(" ")[2]));
					} else if (z.equals("KURZ")) {
						de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("KURZ hp={} y={}", mc.player.getHealth(), mc.player.getY());
					} else if (z.equals("INV")) {
						StringBuilder sb = new StringBuilder("INV ");
						for (int i = 0; i < 41; i++) {
							var s = mc.player.getInventory().getItem(i);
							if (!s.isEmpty()) {
								sb.append(i).append('=').append(s.getCount()).append('x').append(s.getItem()).append(' ');
							}
						}
						de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info(sb.toString());
					} else {
						server.execute(() -> server.getCommands().performPrefixedCommand(server.getPlayerList().getPlayers().get(0)
								.createCommandSourceStack().withPermission(net.minecraft.server.permissions.LevelBasedPermissionSet.OWNER), z));
					}
				}
			} catch (java.io.IOException e) {
				throw new RuntimeException(e);
			}
		}
	}
}
