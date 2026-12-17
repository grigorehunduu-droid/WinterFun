package winter.fun;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

/** Once a day Santa's sleigh flies over spawn and drops presents. /santa now (admin) to send him right away. */
final class Santa {

    private final WinterFun plugin;
    private final List<Entity> sleigh = new ArrayList<>();
    private BukkitTask flight;
    private boolean warned;

    Santa(WinterFun plugin) {
        this.plugin = plugin;
        var cmd = plugin.getCommand("santa");
        if (cmd != null) cmd.setExecutor((s, c, l, a) -> {
            if (a.length > 0 && a[0].equalsIgnoreCase("now")) {
                if (!s.hasPermission("winterfun.admin")) { s.sendMessage(WinterFun.msg("Only admins can call Santa early.")); return true; }
                fly();
                return true;
            }
            if (a.length > 0 && a[0].equalsIgnoreCase("sethere") && s instanceof Player p && p.hasPermission("winterfun.admin")) {
                plugin.sec("santa").set("over", WinterFun.loc(p.getLocation()));
                plugin.saveConfig();
                s.sendMessage(WinterFun.msg("Santa will fly over this spot."));
                return true;
            }
            s.sendMessage(WinterFun.msg("Santa flies over spawn every day at " + plugin.sec("santa").getInt("hour", 18) + ":00 and drops presents. Be there!"));
            return true;
        });
        Bukkit.getScheduler().runTaskTimer(plugin, this::clock, 200L, 200L);
        plugin.onStop.add(this::land);
    }

    private void clock() {
        if (!plugin.sec("santa").getBoolean("enabled", true)) return;
        int hour = plugin.sec("santa").getInt("hour", 18);
        LocalTime now = LocalTime.now();
        String today = LocalDate.now().toString();
        if (today.equals(plugin.sec("santa").getString("last-flight"))) return;
        if (now.getHour() == hour - 1 && now.getMinute() >= 55 && !warned) {
            warned = true;
            WinterFun.broadcast("Santa's sleigh flies over spawn in 5 minutes! Get ready to catch presents.");
        }
        if (now.getHour() >= hour && Bukkit.getOnlinePlayers().size() > 0) {
            plugin.sec("santa").set("last-flight", today);
            plugin.saveConfig();
            warned = false;
            fly();
        }
    }

    private Location over() {
        Location l = WinterFun.loc(plugin.sec("santa").getString("over"));
        return l != null ? l : Bukkit.getWorlds().get(0).getSpawnLocation();
    }

    void fly() {
        if (flight != null) return;
        Location c = over();
        World w = c.getWorld();
        double len = plugin.sec("santa").getDouble("length", 160), height = plugin.sec("santa").getDouble("height", 28);
        int seconds = plugin.sec("santa").getInt("seconds", 30), drops = plugin.sec("santa").getInt("presents", 24);
        double ang = Math.random() * Math.PI * 2;
        Vector dir = new Vector(Math.cos(ang), 0, Math.sin(ang));
        Location start = c.clone().subtract(dir.clone().multiply(len / 2));
        start.setY(w.getHighestBlockYAt(c) + height);
        start.setDirection(dir);
        // the sleigh: a few blocks shown in the sky
        spawnPart(start, Material.RED_CONCRETE, 0, 0, 0, 2.2f, 0.6f, 1.2f);
        spawnPart(start, Material.GOLD_BLOCK, -0.1f, 0, -0.1f, 2.4f, 0.15f, 1.4f);
        spawnPart(start, Material.RED_CONCRETE, 1.6f, 0.6f, 0, 0.6f, 0.8f, 1.2f);
        spawnPart(start, Material.BROWN_WOOL, -2.5f, 0.2f, 0.3f, 1.2f, 0.9f, 0.6f);   // reindeer
        spawnPart(start, Material.BROWN_WOOL, -4.2f, 0.2f, 0.3f, 1.2f, 0.9f, 0.6f);
        spawnPart(start, Material.REDSTONE_BLOCK, -4.9f, 1.0f, 0.5f, 0.25f, 0.25f, 0.25f); // the red nose
        WinterFun.broadcast("HO HO HO! Santa's sleigh is flying over spawn - catch the presents!");
        for (Player p : w.getPlayers()) if (p.getLocation().distanceSquared(c) < 200 * 200)
            p.showTitle(Title.title(Component.text("Ho Ho Ho!", NamedTextColor.RED), Component.text("Santa is here - catch the presents!", NamedTextColor.GREEN)));
        int total = seconds * 20, every = Math.max(4, total / Math.max(1, drops));
        int[] t = {0};
        flight = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            double f = t[0] / (double) total;
            Location at = start.clone().add(dir.clone().multiply(len * f));
            at.setY(start.getY() + Math.sin(f * Math.PI * 4) * 1.5);
            at.setDirection(dir);
            for (Entity e : sleigh) e.teleport(at);
            if (t[0] % 6 == 0) w.playSound(at, Sound.BLOCK_NOTE_BLOCK_BELL, 3f, 1.2f + (float) Math.random() * 0.6f);
            w.spawnParticle(Particle.FIREWORK, at, 4, 0.6, 0.2, 0.6, 0.02);
            w.spawnParticle(Particle.SNOWFLAKE, at, 6, 1.2, 0.4, 1.2, 0.02);
            if (t[0] % every == 0 && w.isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4)) {
                Item it = w.dropItem(at, plugin.present(1));
                it.setGlowing(true);
                it.setVelocity(new Vector((Math.random() - 0.5) * 0.4, -0.1, (Math.random() - 0.5) * 0.4));
            }
            if (++t[0] > total) land();
        }, 1L, 1L);
    }

    private void spawnPart(Location at, Material m, float x, float y, float z, float sx, float sy, float sz) {
        BlockDisplay d = at.getWorld().spawn(at, BlockDisplay.class, b -> {
            b.setBlock(m.createBlockData());
            b.setTransformation(new Transformation(new Vector3f(x, y, z), new AxisAngle4f(), new Vector3f(sx, sy, sz), new AxisAngle4f()));
            b.setTeleportDuration(2);
            b.setPersistent(false);
        });
        sleigh.add(d);
    }

    private void land() {
        if (flight != null) { flight.cancel(); flight = null; }
        for (Entity e : sleigh) e.remove();
        sleigh.clear();
    }
}
