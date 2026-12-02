package net.momirealms.craftengine.bukkit.compatibility.fakeplayerplus;

import com.coderxi.plugin.fakeplayer.api.FakePlayerPlusPluginApi;
import com.coderxi.plugin.fakeplayer.api.entity.FakePlayer;
import com.coderxi.plugin.fakeplayer.api.event.FakePlayerConnectedEvent;
import com.coderxi.plugin.fakeplayer.api.event.FakePlayerQuitedEvent;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.plugin.network.BukkitNetworkManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

public final class FakePlayerPlusHook implements Listener {
    private final BukkitNetworkManager networkManager;

    private FakePlayerPlusHook(BukkitNetworkManager networkManager) {
        this.networkManager = networkManager;
    }

    public static void register(BukkitCraftEngine plugin) {
        FakePlayerPlusPluginApi api = FakePlayerPlusPluginApi.Companion.getApi();
        BukkitNetworkManager networkManager = plugin.networkManager();
        Bukkit.getPluginManager().registerEvents(new FakePlayerPlusHook(networkManager), plugin.javaPlugin());
        for (FakePlayer fakePlayer : api.getFakePlayerManager().fakeplayers()) {
            Player player = fakePlayer.getPlayer();
            plugin.scheduler().platform().run(() -> {
                if (player.isOnline() && networkManager.getOnlineUser(player.getUniqueId()) == null) {
                    networkManager.addFakePlayer(player);
                }
            }, null, player);
        }
    }

    @EventHandler
    public void onConnected(FakePlayerConnectedEvent event) {
        this.networkManager.addFakePlayer(event.getFakePlayer().getPlayer());
    }

    @EventHandler
    public void onQuited(FakePlayerQuitedEvent event) {
        this.networkManager.removeFakePlayer(event.getFakePlayer().getPlayer());
    }
}
