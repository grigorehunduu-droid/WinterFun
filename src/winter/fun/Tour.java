package winter.fun;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

/**
 * Welcome tour for new players: they float (spectator) to each tour stop with a title, then come back.
 * Admin: /tour add <text...> (stand at a stop), /tour clear. Anyone: /tour to watch it again.
 */
final class Tour implements Listener {

    private static final String FILE = "tour.yml";
    private final WinterFun plugin;
    private final Set<UUID> touring = new HashSet<>();

    Tour(WinterFun plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
        var cmd = plugin.getCommand("tour");
        if (cmd != null) cmd.setExecutor((s, c, l, a) -> {
            if (!(s instanceof Player p)) return true;
            YamlConfiguration y = plugin.data(FILE);
            if (a.length > 0 && p.hasPermission("winterfun.admin")) {
                if (a[0].equalsIgnoreCase("add") && a.length > 1) {
                    List<String> st = new ArrayList<>(y.getStringList("stops"));
                    st.add(WinterFun.loc(p.getLocation()) + "|" + String.join(" ", java.util.Arrays.copyOfRange(a, 1, a.length)));
                    y.set("stops", st);
                    plugin.save(y, FILE);
                    p.sendMessage(WinterFun.msg("Tour stop " + st.size() + " added here."));
                    return true;
                }
                if (a[0].equalsIgnoreCase("clear")) { y.set("stops", null); plugin.save(y, FILE); p.sendMessage(WinterFun.msg("Tour cleared.")); return true; }
            }
            start(p);
            return true;
        });
        plugin.onStop.add(() -> { for (UUID u : touring) { Player p = Bukkit.getPlayer(u); if (p != null) back(p); } });
    }

    private void start(Player p) {
        List<String> stops = plugin.data(FILE).getStringList("stops");
        if (stops.isEmpty()) { p.sendMessage(WinterFun.msg("There is no tour yet.")); return; }
        if (!touring.add(p.getUniqueId())) return;
        Location home = p.getLocation();
        GameMode gm = p.getGameMode();
        int secs = plugin.sec("tour").getInt("seconds-per-stop", 6);
        YamlConfiguration y0 = plugin.data(FILE);
        y0.set("away." + p.getUniqueId() + ".home", WinterFun.loc(home));
        y0.set("away." + p.getUniqueId() + ".mode", gm == GameMode.SPECTATOR ? "SURVIVAL" : gm.name());
        plugin.save(y0, FILE);
        p.setGameMode(GameMode.SPECTATOR);
        for (int i = 0; i < stops.size(); i++) {
            String[] parts = stops.get(i).split("\\|", 2);
            int n = i;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!p.isOnline()) return;
                Location l = WinterFun.loc(parts[0]);
                if (l != null) p.teleport(l);
                p.showTitle(Title.title(Component.text(parts.length > 1 ? parts[1] : "", NamedTextColor.AQUA),
                        Component.text("Stop " + (n + 1) + " of " + stops.size(), NamedTextColor.GRAY)));
            }, (long) i * secs * 20);
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            touring.remove(p.getUniqueId());
            if (!p.isOnline()) return;
            back(p);
            p.showTitle(Title.title(Component.text("Welcome to Winter Wonderland!", NamedTextColor.GREEN), Component.text("/tour to watch again", NamedTextColor.GRAY)));
        }, (long) stops.size() * secs * 20);
    }

    /** End of the tour: back to where they started, in their old game mode. */
    private void back(Player p) {
        YamlConfiguration y = plugin.data(FILE);
        String base = "away." + p.getUniqueId();
        if (!y.contains(base)) return;
        Location home = WinterFun.loc(y.getString(base + ".home"));
        if (home != null) p.teleport(home);
        try { p.setGameMode(GameMode.valueOf(y.getString(base + ".mode", "SURVIVAL"))); } catch (IllegalArgumentException ex) { p.setGameMode(GameMode.SURVIVAL); }
        y.set(base, null);
        plugin.save(y, FILE);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (p.hasPlayedBefore() || !plugin.sec("tour").getBoolean("for-new-players", true)) {
            touring.remove(p.getUniqueId());
            back(p); // left in the middle of a tour: put them back where they were
            return;
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline()) start(p); }, 60L);
    }
}
