package winter.fun;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

/**
 * New Year: a 10-second countdown on everyone's screen before midnight on December 31, then "Happy New Year!"
 * and a fireworks show over spawn and around every player. The fireworks never hurt anyone.
 * Admin: /newyear test runs a short show now.
 */
final class NewYear implements Listener {

    private final WinterFun plugin;
    private final NamespacedKey key;
    private BukkitTask show;

    NewYear(WinterFun plugin) {
        this.plugin = plugin;
        key = new NamespacedKey(plugin, "show-firework");
        Bukkit.getPluginManager().registerEvents(this, plugin);
        var cmd = plugin.getCommand("newyear");
        if (cmd != null) cmd.setExecutor((s, c, l, a) -> {
            if (a.length > 0 && a[0].equalsIgnoreCase("test") && s.hasPermission("winterfun.admin")) { fireworks(15); s.sendMessage(WinterFun.msg("Test fireworks!")); return true; }
            LocalDateTime now = LocalDateTime.now(), ny = LocalDateTime.of(now.getYear() + (now.getMonthValue() == 1 && now.getDayOfMonth() == 1 && now.getHour() == 0 ? 0 : 1), 1, 1, 0, 0);
            long mins = java.time.Duration.between(now, ny).toMinutes();
            s.sendMessage(WinterFun.msg(mins <= 0 ? "Happy New Year!" : "New Year in " + mins / 1440 + " days, " + (mins / 60) % 24 + " hours, " + mins % 60 + " minutes. Be online at midnight for the fireworks!"));
            return true;
        });
        Bukkit.getScheduler().runTaskTimer(plugin, this::clock, 20L, 20L);
        plugin.onStop.add(() -> { if (show != null) show.cancel(); });
    }

    private void clock() {
        if (!plugin.sec("new-year").getBoolean("enabled", true)) return;
        LocalDateTime now = LocalDateTime.now();
        if (now.getMonthValue() != 12 || now.getDayOfMonth() != 31 || now.getHour() != 23 || now.getMinute() != 59) return;
        int left = 60 - now.getSecond();
        String year = String.valueOf(now.getYear() + 1);
        if (year.equals(plugin.sec("new-year").getString("done"))) return;
        if (now.getSecond() == 0) WinterFun.broadcast("One minute to the New Year!");
        if (left <= 10) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.showTitle(Title.title(Component.text(left, NamedTextColor.GOLD, TextDecoration.BOLD), Component.empty(),
                        Title.Times.times(java.time.Duration.ZERO, java.time.Duration.ofMillis(900), java.time.Duration.ofMillis(100))));
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 1f, left <= 3 ? 1.6f : 1.0f);
            }
            if (left == 1) Bukkit.getScheduler().runTaskLater(plugin, () -> happy(year), 20L);
        }
    }

    private void happy(String year) {
        if (year.equals(plugin.sec("new-year").getString("done"))) return;
        plugin.sec("new-year").set("done", year);
        plugin.saveConfig();
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.showTitle(Title.title(Component.text("HAPPY NEW YEAR!", NamedTextColor.GOLD, TextDecoration.BOLD), Component.text(year, NamedTextColor.AQUA)));
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
            plugin.give(p, plugin.present(1));
        }
        WinterFun.broadcast("Happy New Year " + year + "! Everyone online gets a present.");
        fireworks(plugin.sec("new-year").getInt("show-seconds", 60));
    }

    /** Rockets over spawn and around every player for this many seconds. */
    void fireworks(int seconds) {
        if (show != null) show.cancel();
        int[] t = {0};
        show = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (t[0]++ > seconds * 4) { show.cancel(); show = null; return; }
            List<Location> spots = new ArrayList<>();
            World main = Bukkit.getWorlds().get(0);
            spots.add(main.getSpawnLocation());
            if (plugin.sec("new-year").getBoolean("at-players", true)) for (Player p : Bukkit.getOnlinePlayers()) spots.add(p.getLocation());
            ThreadLocalRandom r = ThreadLocalRandom.current();
            for (Location c : spots) {
                if (r.nextInt(3) != 0) continue;
                double ang = r.nextDouble(Math.PI * 2), dist = 8 + r.nextDouble(14);
                Location l = c.clone().add(Math.cos(ang) * dist, 0, Math.sin(ang) * dist);
                l.setY(Math.max(c.getY(), l.getWorld().getHighestBlockYAt(l) + 1));
                launch(l, r);
            }
        }, 0L, 5L);
    }

    private static final Color[] COLORS = {Color.RED, Color.LIME, Color.AQUA, Color.YELLOW, Color.FUCHSIA, Color.ORANGE, Color.WHITE, Color.fromRGB(0xFFD700)};

    private void launch(Location l, ThreadLocalRandom r) {
        FireworkEffect.Type[] types = FireworkEffect.Type.values();
        l.getWorld().spawn(l, Firework.class, fw -> {
            FireworkMeta m = fw.getFireworkMeta();
            m.addEffect(FireworkEffect.builder().with(types[r.nextInt(types.length)])
                    .withColor(COLORS[r.nextInt(COLORS.length)], COLORS[r.nextInt(COLORS.length)])
                    .withFade(COLORS[r.nextInt(COLORS.length)]).flicker(r.nextBoolean()).trail(r.nextBoolean()).build());
            m.setPower(1 + r.nextInt(2));
            fw.setFireworkMeta(m);
            fw.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        });
    }

    @EventHandler(ignoreCancelled = true)
    public void onBoom(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Firework fw && fw.getPersistentDataContainer().has(key, PersistentDataType.BYTE)) e.setCancelled(true);
    }
}
