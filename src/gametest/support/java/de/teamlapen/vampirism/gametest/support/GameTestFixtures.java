package de.teamlapen.vampirism.gametest.support;

import com.mojang.authlib.GameProfile;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import java.util.UUID;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.Map;

/** Real synthetic server players and scoped fixture cleanup, never production code. */
public final class GameTestFixtures {
    private GameTestFixtures() {}

    // GameTest callbacks run on the server thread. One listener per test; release in reverse order.
    private static final Map<GameTestInfo, Deque<Runnable>> CLEANUPS = new IdentityHashMap<>();

    public static void onFinish(GameTestHelper helper, Runnable cleanup) {
        GameTestInfo info = (GameTestInfo) FixtureFields.get(helper, GameTestHelper.class, GameTestInfo.class,
                "testInfo", "field_20558");
        Deque<Runnable> actions = CLEANUPS.get(info);
        if (actions == null) {
            actions = new ArrayDeque<>();
            CLEANUPS.put(info, actions);
            info.addListener(new GameTestListener() {
                @Override public void testStructureLoaded(GameTestInfo test) {}
                @Override public void testPassed(GameTestInfo test) { finish(test); }
                @Override public void testFailed(GameTestInfo test) { finish(test); }
            });
        }
        actions.push(cleanup);
    }

    private static void finish(GameTestInfo info) {
        Deque<Runnable> actions = CLEANUPS.remove(info);
        RuntimeException failure = null;
        while (actions != null && !actions.isEmpty()) {
            try {
                actions.pop().run();
            } catch (RuntimeException e) {
                if (failure == null) failure = new IllegalStateException("GameTest fixture cleanup failed", e);
                else failure.addSuppressed(e);
            }
        }
        if (failure != null) throw failure;
    }

    public static ServerPlayer player(GameTestHelper helper, GameType mode) {
        UUID id = UUID.randomUUID();
        ServerPlayer player = new ServerPlayer(helper.getLevel().getServer(), helper.getLevel(),
                new GameProfile(id, "gt-" + id.toString().substring(0, 12)));
        helper.getLevel().getServer().getPlayerList().placeNewPlayer(new Connection(PacketFlow.SERVERBOUND), player);
        onFinish(helper, () -> removePlayer(player));
        setMode(helper, player, mode);
        return player;
    }

    public static void setMode(GameTestHelper helper, ServerPlayer player, GameType mode) {
        player.setGameMode(mode);
        helper.assertTrue(player.gameMode.getGameModeForPlayer() == mode
                        && player.isCreative() == (mode == GameType.CREATIVE)
                        && player.isSpectator() == (mode == GameType.SPECTATOR)
                        && player.getAbilities().instabuild == (mode == GameType.CREATIVE)
                        && player.getAbilities().invulnerable == (mode == GameType.CREATIVE || mode == GameType.SPECTATOR)
                        && player.connection != null && helper.getLevel().players().contains(player)
                        && player.server.getPlayerList().getPlayer(player.getUUID()) == player,
                "fixture has a genuine registered " + mode + " player, coherent mode/abilities and connection");
    }

    public static void removePlayer(ServerPlayer player) {
        if (player.server.getPlayerList().getPlayer(player.getUUID()) == player) {
            player.server.getPlayerList().remove(player);
        }
    }

    public static <E extends Entity> E cleanUp(GameTestHelper helper, E entity) {
        onFinish(helper, () -> { if (!entity.isRemoved()) entity.discard(); });
        return entity;
    }
}
