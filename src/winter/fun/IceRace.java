package winter.fun;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Player;

/**
 * Ice boat race. Admin: /icerace setstart, /icerace addcheck (stand on each checkpoint in order), /icerace setfinish.
 * Players: get in a boat at the start, /icerace go, drive through every checkpoint to the finish. Best times are saved.
 */
final class IceRace {

    private static final String FILE = "ice-race.yml";
    private final WinterFun plugin;
    private final Map<UUID, Long> started = new HashMap<>();
    private final Map<UUID, Integer> next = new HashMap<>();

    IceRace(WinterFun plugin) {
        this.plugin = plugin;
        var cmd = plugin.getCommand("icerace");
        if (cmd != null) {
            cmd.setExecutor((s, c, l, a) -> { command(s, a); return true; });
            cmd.setTabCompleter((s, c, l, a) -> a.length == 1 ? List.of("go", "stop", "top", "setstart", "addcheck", "clearchecks", "setfinish").stream().filter(x -> x.startsWith(a[0].toLowerCase())).toList() : List.of());
        }
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 2L, 2L);
    }

    private double gate() { return plugin.sec("ice-race").getDouble("gate-radius", 5); }

    private void command(org.bukkit.command.CommandSender s, String[] a) {
        if (!(s instanceof Player p)) { s.sendMessage("Players only."); return; }
        String sub = a.length == 0 ? "go" : a[0].toLowerCase();
        YamlConfiguration y = plugin.data(FILE);
        boolean admin = p.hasPermission("winterfun.admin");
        switch (sub) {
            case "setstart", "setfinish" -> {
                if (!admin) { p.sendMessage(WinterFun.msg("Only admins can build the race.")); return; }
                y.set(sub.substring(3), WinterFun.loc(p.getLocation()));
                plugin.save(y, FILE);
                p.sendMessage(WinterFun.msg("Race " + sub.substring(3) + " set here."));
            }
            case "addcheck" -> {
                if (!admin) { p.sendMessage(WinterFun.msg("Only admins can build the race.")); return; }
                List<String> cs = new ArrayList<>(y.getStringList("checks"));
                cs.add(WinterFun.loc(p.getLocation()));
                y.set("checks", cs);
                plugin.save(y, FILE);
                p.sendMessage(WinterFun.msg("Checkpoint " + cs.size() + " added here."));
            }
            case "clearchecks" -> {
                if (!admin) return;
                y.set("checks", null);
                plugin.save(y, FILE);
                p.sendMessage(WinterFun.msg("All checkpoints removed."));
            }
            case "stop" -> { started.remove(p.getUniqueId()); next.remove(p.getUniqueId()); p.sendMessage(WinterFun.msg("Race stopped.")); }
            case "top" -> {
                var best = y.getConfigurationSection("best");
                if (best == null) { p.sendMessage(WinterFun.msg("No times yet. Be the first! /icerace go")); return; }
                p.sendMessage(WinterFun.msg("Fastest ice racers:"));
                best.getKeys(false).stream().sorted((x, z) -> Long.compare(best.getLong(x), best.getLong(z))).limit(10)
                        .forEach(k -> p.sendMessage(Component.text("  " + y.getString("names." + k, "?") + " - " + time(best.getLong(k)), NamedTextColor.AQUA)));
            }
            default -> {
                Location st = WinterFun.loc(y.getString("start"));
                if (st == null || WinterFun.loc(y.getString("finish")) == null) { p.sendMessage(WinterFun.msg("The race track is not ready yet (an admin sets start, checkpoints and finish).")); return; }
                if (!(p.getVehicle() instanceof Boat)) {
                    p.teleport(st);
                    p.sendMessage(WinterFun.msg("Get in a boat here at the start, then type /icerace go again."));
                    return;
                }
                if (!p.getWorld().equals(st.getWorld()) || p.getLocation().distance(st) > gate() * 2) { p.sendMessage(WinterFun.msg("Drive your boat to the start line first.")); return; }
                next.put(p.getUniqueId(), 0);
                started.put(p.getUniqueId(), System.currentTimeMillis() + 3000);
                for (int i = 3; i >= 1; i--) {
                    int n = i;
                    Bukkit.getScheduler().runTaskLater(plugin, () -> { p.showTitle(net.kyori.adventure.title.Title.title(Component.text(n, NamedTextColor.GOLD), Component.empty())); p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1f); }, (3 - i) * 20L);
                }
                Bukkit.getScheduler().runTaskLater(plugin, () -> { p.showTitle(net.kyori.adventure.title.Title.title(Component.text("GO!", NamedTextColor.GREEN), Component.empty())); p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 2f); }, 60L);
            }
        }
    }

    private void tick() {
        if (started.isEmpty()) return;
        YamlConfiguration y = null;
        long now = System.currentTimeMillis();
        for (UUID u : new ArrayList<>(started.keySet())) {
            Player p = Bukkit.getPlayer(u);
            if (p == null) { started.remove(u); next.remove(u); continue; }
            if (now < started.get(u)) continue;
            if (y == null) y = plugin.data(FILE);
            List<String> cs = y.getStringList("checks");
            int i = next.getOrDefault(u, 0);
            p.sendActionBar(Component.text("Time " + time(now - started.get(u)) + "  ·  checkpoint " + Math.min(i, cs.size()) + "/" + cs.size(), NamedTextColor.AQUA));
            Location goal = i < cs.size() ? WinterFun.loc(cs.get(i)) : WinterFun.loc(y.getString("finish"));
            if (goal == null || !goal.getWorld().equals(p.getWorld())) continue;
            p.spawnParticle(Particle.HAPPY_VILLAGER, goal.clone().add(0, 1.5, 0), 6, 1, 0.5, 1, 0);
            if (p.getLocation().distanceSquared(goal) > gate() * gate()) continue;
            if (i < cs.size()) {
                next.put(u, i + 1);
                p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.4f);
                continue;
            }
            long t = now - started.remove(u);
            next.remove(u);
            long best = y.getLong("best." + u, Long.MAX_VALUE);
            boolean rec = t < best;
            if (rec) { y.set("best." + u, t); y.set("names." + u, p.getName()); plugin.save(y, FILE); }
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
            WinterFun.broadcast(p.getName() + " finished the ice race in " + time(t) + (rec ? " - a new personal best!" : "."));
        }
    }

    private static String time(long ms) { return String.format("%d:%02d.%02d", ms / 60000, (ms / 1000) % 60, (ms / 10) % 100); }
}
