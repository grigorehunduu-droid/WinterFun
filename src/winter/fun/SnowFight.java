package winter.fun;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.entity.Snowball;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.util.Vector;

/** /snowfight: an arena where snowballs knock players back; first to N hits wins a present. */
final class SnowFight implements Listener {

    private final WinterFun plugin;
    private final Map<UUID, Integer> score = new HashMap<>();
    private final Map<UUID, Location> back = new HashMap<>();
    private Scoreboard board;
    private Objective obj;

    SnowFight(WinterFun plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
        var cmd = plugin.getCommand("snowfight");
        if (cmd != null) {
            cmd.setExecutor((s, c, l, a) -> { command(s, a); return true; });
            cmd.setTabCompleter((s, c, l, a) -> a.length == 1 ? List.of("join", "leave", "top", "setarena").stream().filter(x -> x.startsWith(a[0].toLowerCase())).toList() : List.of());
        }
        Bukkit.getScheduler().runTaskTimer(plugin, this::refill, 100L, 100L);
        plugin.onStop.add(() -> { for (UUID u : new ArrayList<>(score.keySet())) { Player p = Bukkit.getPlayer(u); if (p != null) leave(p, false); } });
    }

    private Location arena() { return WinterFun.loc(plugin.sec("snowfight").getString("arena")); }
    private double radius() { return plugin.sec("snowfight").getDouble("radius", 20); }

    private void command(org.bukkit.command.CommandSender s, String[] a) {
        if (!(s instanceof Player p)) { s.sendMessage("Players only."); return; }
        String sub = a.length == 0 ? "join" : a[0].toLowerCase();
        switch (sub) {
            case "setarena" -> {
                if (!p.hasPermission("winterfun.admin")) { p.sendMessage(WinterFun.msg("Only admins can do that.")); return; }
                plugin.sec("snowfight").set("arena", WinterFun.loc(p.getLocation()));
                plugin.saveConfig();
                p.sendMessage(WinterFun.msg("Snowball arena set here (radius " + (int) radius() + "). Players: /snowfight join"));
            }
            case "leave" -> leave(p, true);
            case "top" -> {
                if (score.isEmpty()) { p.sendMessage(WinterFun.msg("Nobody is playing right now. /snowfight join")); return; }
                score.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(10)
                        .forEach(en -> p.sendMessage(WinterFun.msg(Bukkit.getOfflinePlayer(en.getKey()).getName() + ": " + en.getValue())));
            }
            default -> join(p);
        }
    }

    private void join(Player p) {
        Location a = arena();
        if (a == null) { p.sendMessage(WinterFun.msg("There is no snowball arena yet. An admin can stand in one and type /snowfight setarena")); return; }
        if (score.containsKey(p.getUniqueId())) { p.sendMessage(WinterFun.msg("You are already in. /snowfight leave to stop.")); return; }
        back.put(p.getUniqueId(), p.getLocation());
        score.put(p.getUniqueId(), 0);
        double r = radius() * 0.6, ang = Math.random() * Math.PI * 2;
        Location to = a.clone().add(Math.cos(ang) * r * Math.random(), 0, Math.sin(ang) * r * Math.random());
        to.setY(a.getWorld().getHighestBlockYAt(to) + 1);
        p.teleport(to);
        p.getInventory().addItem(new ItemStack(Material.SNOWBALL, 16));
        if (board == null) {
            board = Bukkit.getScoreboardManager().getNewScoreboard();
            obj = board.registerNewObjective("snowfight", Criteria.DUMMY, Component.text("Snowball Fight", NamedTextColor.AQUA));
            obj.setDisplaySlot(DisplaySlot.SIDEBAR);
        }
        p.setScoreboard(board);
        obj.getScore(p.getName()).setScore(0);
        WinterFun.broadcast(p.getName() + " joined the snowball fight! (/snowfight join) First to " + win() + " hits wins a present.");
    }

    private int win() { return plugin.sec("snowfight").getInt("points-to-win", 10); }

    private void leave(Player p, boolean say) {
        if (score.remove(p.getUniqueId()) == null) { if (say) p.sendMessage(WinterFun.msg("You are not in the snowball fight.")); return; }
        if (board != null) board.resetScores(p.getName());
        p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
        Location b = back.remove(p.getUniqueId());
        if (b != null) p.teleport(b);
        if (say) p.sendMessage(WinterFun.msg("You left the snowball fight."));
        if (score.isEmpty() && board != null) { obj.unregister(); board = null; obj = null; }
    }

    private void refill() {
        Location a = arena();
        for (UUID u : new ArrayList<>(score.keySet())) {
            Player p = Bukkit.getPlayer(u);
            if (p == null) { score.remove(u); continue; }
            if (a != null && (!p.getWorld().equals(a.getWorld()) || p.getLocation().distanceSquared(a) > Math.pow(radius() + 15, 2))) { leave(p, false); p.sendMessage(WinterFun.msg("You walked out of the arena - you left the snowball fight.")); continue; }
            if (!p.getInventory().containsAtLeast(new ItemStack(Material.SNOWBALL), 8)) p.getInventory().addItem(new ItemStack(Material.SNOWBALL, 8));
        }
    }

    @EventHandler
    public void onHit(ProjectileHitEvent e) {
        if (!(e.getEntity() instanceof Snowball sb) || !(sb.getShooter() instanceof Player shooter) || !(e.getHitEntity() instanceof Player hit)) return;
        if (!score.containsKey(shooter.getUniqueId()) || !score.containsKey(hit.getUniqueId()) || shooter.equals(hit)) return;
        if (hit.getGameMode() == GameMode.SPECTATOR) return;
        Vector kb = sb.getVelocity().setY(0);
        if (kb.lengthSquared() > 0.001) hit.setVelocity(hit.getVelocity().add(kb.normalize().multiply(plugin.sec("snowfight").getDouble("knockback", 0.9)).setY(0.35)));
        hit.getWorld().playSound(hit.getLocation(), Sound.BLOCK_SNOW_BREAK, 1f, 1f);
        int s = score.merge(shooter.getUniqueId(), 1, Integer::sum);
        if (obj != null) obj.getScore(shooter.getName()).setScore(s);
        shooter.sendActionBar(Component.text("Hit! " + s + "/" + win(), NamedTextColor.AQUA));
        if (s >= win()) {
            WinterFun.broadcast(shooter.getName() + " won the snowball fight with " + s + " hits! They get a present.");
            plugin.give(shooter, plugin.present(1));
            shooter.playSound(shooter.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
            for (UUID u : score.keySet()) { score.put(u, 0); Player p = Bukkit.getPlayer(u); if (p != null && obj != null) obj.getScore(p.getName()).setScore(0); }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        // players in the arena can't die from the fight (no fall damage from knockback)
        if (e.getEntity() instanceof Player p && score.containsKey(p.getUniqueId()) && e.getCause() == EntityDamageEvent.DamageCause.FALL) e.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) { leave(e.getPlayer(), false); }
}
