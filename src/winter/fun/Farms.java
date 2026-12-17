package winter.fun;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

/**
 * /farm on|off|list|set <name> [radius]|remove <name>: keep a farm's chunks loaded (working) even when nobody is there.
 * Off = the chunks unload again, so the server is lighter.
 */
final class Farms {

    private final WinterFun plugin;

    Farms(WinterFun plugin) {
        this.plugin = plugin;
        var cmd = plugin.getCommand("farm");
        if (cmd == null) return;
        cmd.setExecutor((s, c, l, a) -> {
            if (!s.hasPermission("winterfun.admin")) { s.sendMessage(WinterFun.msg("Only admins can switch farms.")); return true; }
            ConfigurationSection fs = plugin.sec("farms");
            String sub = a.length == 0 ? "list" : a[0].toLowerCase();
            String name = a.length > 1 ? a[1].toLowerCase() : null;
            switch (sub) {
                case "on", "off" -> {
                    List<String> names = name != null ? List.of(name) : new ArrayList<>(fs.getKeys(false));
                    if (names.isEmpty()) { s.sendMessage(WinterFun.msg("No farms saved. Stand in one: /farm set <name> [radius in chunks]")); return true; }
                    for (String n : names) {
                        if (!fs.contains(n)) { s.sendMessage(WinterFun.msg("No farm called " + n + ".")); continue; }
                        int k = set(fs.getConfigurationSection(n), sub.equals("on"));
                        fs.set(n + ".on", sub.equals("on"));
                        s.sendMessage(WinterFun.msg("Farm " + n + (sub.equals("on") ? " is ON (" + k + " chunks kept loaded)." : " is OFF (" + k + " chunks let go).")));
                    }
                    plugin.saveConfig();
                }
                case "set" -> {
                    if (!(s instanceof Player p) || name == null) { s.sendMessage(WinterFun.msg("Stand in the farm: /farm set <name> [radius in chunks]")); return true; }
                    int r = a.length > 2 ? Math.max(0, Math.min(8, Integer.parseInt(a[2].replaceAll("\\D", "0")))) : 2;
                    Chunk ch = p.getLocation().getChunk();
                    fs.set(name + ".world", p.getWorld().getName());
                    fs.set(name + ".from", (ch.getX() - r) + "," + (ch.getZ() - r));
                    fs.set(name + ".to", (ch.getX() + r) + "," + (ch.getZ() + r));
                    fs.set(name + ".on", false);
                    plugin.saveConfig();
                    s.sendMessage(WinterFun.msg("Farm " + name + " saved (" + (2 * r + 1) * (2 * r + 1) + " chunks). /farm on " + name + " to keep it working."));
                }
                case "remove" -> {
                    if (name == null || !fs.contains(name)) { s.sendMessage(WinterFun.msg("No farm called that.")); return true; }
                    set(fs.getConfigurationSection(name), false);
                    fs.set(name, null);
                    plugin.saveConfig();
                    s.sendMessage(WinterFun.msg("Farm " + name + " removed."));
                }
                default -> {
                    if (fs.getKeys(false).isEmpty()) { s.sendMessage(WinterFun.msg("No farms saved. Stand in one: /farm set <name> [radius in chunks]")); return true; }
                    for (String n : fs.getKeys(false)) s.sendMessage(WinterFun.msg(n + ": " + (fs.getBoolean(n + ".on") ? "ON" : "off") + " (" + fs.getString(n + ".world") + " chunks " + fs.getString(n + ".from") + " to " + fs.getString(n + ".to") + ")"));
                }
            }
            return true;
        });
        cmd.setTabCompleter((s, c, l, a) -> {
            if (a.length == 1) return List.of("on", "off", "list", "set", "remove").stream().filter(x -> x.startsWith(a[0].toLowerCase())).toList();
            if (a.length == 2 && !a[0].equalsIgnoreCase("set")) return new ArrayList<>(plugin.sec("farms").getKeys(false));
            return List.of();
        });
        // farms that were ON stay on after a restart
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            ConfigurationSection fs = plugin.sec("farms");
            for (String n : fs.getKeys(false)) if (fs.getBoolean(n + ".on")) set(fs.getConfigurationSection(n), true);
        }, 40L);
    }

    private int set(ConfigurationSection f, boolean on) {
        if (f == null) return 0;
        World w = Bukkit.getWorld(f.getString("world", "world"));
        if (w == null) return 0;
        String[] a = f.getString("from", "0,0").split(","), b = f.getString("to", "0,0").split(",");
        int x1 = Integer.parseInt(a[0].trim()), z1 = Integer.parseInt(a[1].trim()), x2 = Integer.parseInt(b[0].trim()), z2 = Integer.parseInt(b[1].trim());
        int n = 0;
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
            for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) { w.setChunkForceLoaded(x, z, on); n++; }
        return n;
    }
}
