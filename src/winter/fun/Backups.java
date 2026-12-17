package winter.fun;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.bukkit.Bukkit;
import org.bukkit.World;

/** Copies the whole world into a zip every day (and with /backup now). Keeps the newest few, deletes older ones. */
final class Backups {

    private final WinterFun plugin;
    private volatile boolean running;
    private volatile String last = "none yet";

    Backups(WinterFun plugin) {
        this.plugin = plugin;
        var cmd = plugin.getCommand("backup");
        if (cmd != null) cmd.setExecutor((s, c, l, a) -> {
            if (!s.hasPermission("winterfun.admin")) { s.sendMessage(WinterFun.msg("Only admins can do that.")); return true; }
            if (a.length > 0 && a[0].equalsIgnoreCase("now")) {
                if (running) { s.sendMessage(WinterFun.msg("A backup is already running.")); return true; }
                s.sendMessage(WinterFun.msg("Backing up the world... (the game keeps running)"));
                run(s);
                return true;
            }
            File[] z = dir().listFiles((d, n) -> n.endsWith(".zip"));
            s.sendMessage(WinterFun.msg("Backups: " + (z == null ? 0 : z.length) + " kept in " + dir().getName() + "/ · every day at "
                    + plugin.sec("backup").getInt("hour", 5) + ":00 · last: " + last + " · /backup now"));
            return true;
        });
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!plugin.sec("backup").getBoolean("enabled", true) || running) return;
            String today = LocalDate.now().toString();
            if (today.equals(plugin.sec("backup").getString("last-day"))) return;
            if (LocalTime.now().getHour() != plugin.sec("backup").getInt("hour", 5)) return;
            plugin.sec("backup").set("last-day", today);
            plugin.saveConfig();
            run(null);
        }, 1200L, 1200L);
    }

    private File dir() {
        File server = Bukkit.getWorldContainer().getAbsoluteFile();
        File d = new File(server, plugin.sec("backup").getString("folder", "backups"));
        d.mkdirs();
        return d;
    }

    private void run(org.bukkit.command.CommandSender who) {
        running = true;
        List<World> worlds = new ArrayList<>(Bukkit.getWorlds());
        List<Boolean> auto = new ArrayList<>();
        for (World w : worlds) { w.save(); auto.add(w.isAutoSave()); w.setAutoSave(false); } // nothing changes the files while we copy
        File root = Bukkit.getWorldContainer().getAbsoluteFile().toPath().normalize().toFile();
        List<File> folders = new ArrayList<>();
        for (World w : worlds) {
            File f = w.getWorldFolder().getAbsoluteFile().toPath().normalize().toFile();
            while (f.getParentFile() != null && !f.getParentFile().equals(root)) f = f.getParentFile(); // whole top folder (level.dat, players, every dimension)
            if (f.getParentFile() == null) f = w.getWorldFolder().getAbsoluteFile().toPath().normalize().toFile();
            if (!folders.contains(f)) folders.add(f);
        }
        folders.removeIf(f -> folders.stream().anyMatch(g -> !g.equals(f) && f.toPath().startsWith(g.toPath()))); // nether/end inside the main world folder: zip once
        String name = "world-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm")) + ".zip";
        File out = new File(dir(), name), part = new File(dir(), name + ".part");
        Bukkit.getScheduler().runTaskLaterAsynchronously(plugin, () -> {
            long t0 = System.currentTimeMillis();
            String result;
            try {
                try (OutputStream os = Files.newOutputStream(part.toPath()); ZipOutputStream zip = new ZipOutputStream(new java.io.BufferedOutputStream(os, 1 << 20))) {
                    zip.setLevel(plugin.sec("backup").getInt("compression", 3));
                    for (File f : folders) addTree(zip, root.toPath(), f.toPath());
                }
                Files.move(part.toPath(), out.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                result = name + " (" + (out.length() >> 20) + " MB, " + (System.currentTimeMillis() - t0) / 1000 + " s)";
                trim();
            } catch (Exception ex) {
                part.delete();
                result = "FAILED: " + ex.getMessage();
                plugin.getLogger().warning("backup failed: " + ex);
            }
            String r = result;
            last = r;
            Bukkit.getScheduler().runTask(plugin, () -> {
                for (int i = 0; i < worlds.size(); i++) worlds.get(i).setAutoSave(auto.get(i));
                running = false;
                plugin.getLogger().info("World backup: " + r);
                if (who != null) who.sendMessage(WinterFun.msg("Backup done: " + r));
            });
        }, 40L);
    }

    private static void addTree(ZipOutputStream zip, Path root, Path start) throws IOException {
        Files.walkFileTree(start, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                String n = file.getFileName().toString();
                if (n.equals("session.lock")) return FileVisitResult.CONTINUE;
                zip.putNextEntry(new ZipEntry(root.relativize(file).toString().replace('\\', '/')));
                try { Files.copy(file, zip); } catch (IOException ex) { /* a file in use: skip it */ }
                zip.closeEntry();
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private void trim() {
        int keep = Math.max(1, plugin.sec("backup").getInt("keep", 7));
        File[] z = dir().listFiles((d, n) -> n.startsWith("world-") && n.endsWith(".zip"));
        if (z == null || z.length <= keep) return;
        Arrays.sort(z, Comparator.comparingLong(File::lastModified));
        for (int i = 0; i < z.length - keep; i++) z[i].delete();
    }
}
