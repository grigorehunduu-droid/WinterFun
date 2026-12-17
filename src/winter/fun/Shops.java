package winter.fun;

import java.util.HashMap;
import java.util.Locale;
import java.util.UUID;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
import org.bukkit.block.Sign;
import org.bukkit.block.data.type.WallSign;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

/**
 * Chest shops. Put a sign on a chest (or barrel) and write:
 *   line 1: [shop]
 *   line 2: how many you sell each time (e.g. 16)
 *   line 3: the price, e.g. "2 diamond"
 * The chest's first item is what you sell. Buyers right-click the sign; the payment goes into the chest.
 * Only the owner can open the chest or break the shop.
 */
final class Shops implements Listener {

    private final WinterFun plugin;
    private final NamespacedKey owner, sell, price, priceItem;
    private final HashMap<UUID, Long> clickCd = new HashMap<>();

    Shops(WinterFun plugin) {
        this.plugin = plugin;
        owner = new NamespacedKey(plugin, "shop-owner");
        sell = new NamespacedKey(plugin, "shop-amount");
        price = new NamespacedKey(plugin, "shop-price");
        priceItem = new NamespacedKey(plugin, "shop-price-item");
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    private static String plain(Component c) { return c == null ? "" : PlainTextComponentSerializer.plainText().serialize(c).trim(); }

    private static Block attached(Block sign) {
        if (sign.getBlockData() instanceof WallSign ws) return sign.getRelative(ws.getFacing().getOppositeFace());
        return sign.getRelative(BlockFace.DOWN);
    }

    @EventHandler(ignoreCancelled = true)
    public void onWrite(SignChangeEvent e) {
        if (!plain(e.line(0)).equalsIgnoreCase("[shop]")) return;
        Player p = e.getPlayer();
        Block box = attached(e.getBlock());
        if (!(box.getState() instanceof Container)) { p.sendMessage(WinterFun.msg("Put the shop sign ON a chest or barrel.")); return; }
        int amount;
        try { amount = Integer.parseInt(plain(e.line(1))); } catch (NumberFormatException ex) { p.sendMessage(WinterFun.msg("Line 2 must be how many you sell, like 16.")); return; }
        String[] pr = plain(e.line(2)).toLowerCase(Locale.ROOT).split("\\s+", 2);
        int cost;
        Material m;
        try { cost = Integer.parseInt(pr[0]); m = Material.matchMaterial(pr.length > 1 ? pr[1].replace(' ', '_') : "diamond"); }
        catch (NumberFormatException ex) { cost = 0; m = null; }
        if (m == null || cost < 1 || amount < 1 || amount > 64 * 27) { p.sendMessage(WinterFun.msg("Line 3 must be the price, like: 2 diamond")); return; }
        Sign s = (Sign) e.getBlock().getState();
        s.getPersistentDataContainer().set(owner, PersistentDataType.STRING, p.getUniqueId().toString());
        s.getPersistentDataContainer().set(sell, PersistentDataType.INTEGER, amount);
        s.getPersistentDataContainer().set(price, PersistentDataType.INTEGER, cost);
        s.getPersistentDataContainer().set(priceItem, PersistentDataType.STRING, m.name());
        s.setWaxed(true);
        s.update();
        e.line(0, Component.text("[Shop]", NamedTextColor.DARK_GREEN));
        e.line(1, Component.text("Sell " + amount));
        e.line(2, Component.text(cost + " " + nice(m)));
        e.line(3, Component.text(p.getName(), NamedTextColor.DARK_GRAY));
        Bukkit.getScheduler().runTask(plugin, () -> { if (e.getBlock().getState() instanceof Sign ss) { ss.setWaxed(true); ss.update(); } });
        p.sendMessage(WinterFun.msg("Shop made! Fill the chest with what you sell. Buyers right-click the sign."));
    }

    private static String nice(Material m) { return m.name().toLowerCase(Locale.ROOT).replace('_', ' '); }

    private Sign shopSign(Block b) {
        if (!org.bukkit.Tag.ALL_SIGNS.isTagged(b.getType())) return null;
        return b.getState() instanceof Sign s && s.getPersistentDataContainer().has(owner, PersistentDataType.STRING) ? s : null;
    }

    /** A shop sign stuck to this chest/barrel (or the other half of a double chest), or null. */
    private Sign shopOn(Block box) {
        Sign s = shopOn1(box);
        if (s == null && box.getState() instanceof org.bukkit.block.Chest ch && ch.getInventory().getHolder() instanceof org.bukkit.block.DoubleChest dc) {
            for (Object side : new Object[]{dc.getLeftSide(), dc.getRightSide()})
                if (side instanceof org.bukkit.block.Chest c2 && !c2.getBlock().equals(box) && (s = shopOn1(c2.getBlock())) != null) break;
        }
        return s;
    }

    private Sign shopOn1(Block box) {
        for (BlockFace f : new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST, BlockFace.UP}) {
            Sign s = shopSign(box.getRelative(f));
            if (s != null && attached(s.getBlock()).equals(box)) return s;
        }
        return null;
    }

    private boolean ownerOf(Sign s, Player p) {
        return p.getUniqueId().toString().equals(s.getPersistentDataContainer().get(owner, PersistentDataType.STRING)) || p.hasPermission("winterfun.admin");
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null || e.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        Block b = e.getClickedBlock();
        Sign s = shopSign(b);
        if (s == null) {
            Sign guard = b.getState() instanceof Container ? shopOn(b) : null;
            if (guard != null && !ownerOf(guard, p)) { e.setCancelled(true); p.sendMessage(WinterFun.msg("This is a shop chest. Right-click the sign to buy.")); }
            return;
        }
        e.setCancelled(true);
        long now = System.currentTimeMillis();
        if (now - clickCd.getOrDefault(p.getUniqueId(), 0L) < 300) return;
        clickCd.put(p.getUniqueId(), now);
        if (p.getUniqueId().toString().equals(s.getPersistentDataContainer().get(owner, PersistentDataType.STRING))) { p.sendMessage(WinterFun.msg("This is your shop. Fill the chest; buyers click this sign.")); return; }
        if (!(attached(b).getState() instanceof Container c)) return;
        Inventory inv = c.getInventory();
        int amount = s.getPersistentDataContainer().getOrDefault(sell, PersistentDataType.INTEGER, 1);
        int cost = s.getPersistentDataContainer().getOrDefault(price, PersistentDataType.INTEGER, 1);
        Material pay = Material.matchMaterial(s.getPersistentDataContainer().getOrDefault(priceItem, PersistentDataType.STRING, "DIAMOND"));
        ItemStack goods = null;
        for (ItemStack it : inv.getContents()) if (it != null && !it.getType().isAir()) { goods = it.clone(); break; }
        if (goods == null || !inv.containsAtLeast(goods, amount)) { p.sendMessage(WinterFun.msg("This shop is sold out.")); return; }
        if (pay == null || !p.getInventory().contains(pay, cost)) { p.sendMessage(WinterFun.msg("You need " + cost + " " + (pay == null ? "?" : nice(pay)) + " to buy this.")); return; }
        ItemStack payment = new ItemStack(pay, cost);
        // room in the chest for the payment?
        Inventory test = Bukkit.createInventory(null, ((inv.getSize() + 8) / 9) * 9);
        for (int i = 0; i < inv.getSize(); i++) { ItemStack it = inv.getItem(i); if (it != null) test.setItem(i, it.clone()); }
        ItemStack one = goods.clone(); one.setAmount(amount);
        test.removeItem(one);
        if (!test.addItem(payment.clone()).isEmpty()) { p.sendMessage(WinterFun.msg("The shop chest is full - tell the owner.")); return; }
        p.getInventory().removeItem(payment.clone());
        inv.removeItem(one.clone());
        inv.addItem(payment);
        plugin.give(p, one);
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_YES, 1f, 1f);
        p.sendMessage(WinterFun.msg("You bought " + amount + " " + nice(goods.getType()) + " for " + cost + " " + nice(pay) + "."));
        String ow = s.getPersistentDataContainer().get(owner, PersistentDataType.STRING);
        Player o = ow == null ? null : Bukkit.getPlayer(UUID.fromString(ow));
        if (o != null) o.sendMessage(WinterFun.msg(p.getName() + " bought " + amount + " " + nice(goods.getType()) + " from your shop."));
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Sign s = shopSign(e.getBlock());
        if (s == null && e.getBlock().getState() instanceof Container) s = shopOn(e.getBlock());
        if (s != null && !ownerOf(s, e.getPlayer())) { e.setCancelled(true); e.getPlayer().sendMessage(WinterFun.msg("Only the owner can break this shop.")); }
    }

    @EventHandler(ignoreCancelled = true)
    public void onHopper(org.bukkit.event.inventory.InventoryMoveItemEvent e) {
        if (e.getSource().getLocation() == null || !(e.getSource().getHolder() instanceof Container || e.getSource().getHolder() instanceof org.bukkit.block.DoubleChest)) return;
        if (shopOn(e.getSource().getLocation().getBlock()) != null) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBoom(EntityExplodeEvent e) {
        e.blockList().removeIf(b -> shopSign(b) != null || (b.getState() instanceof Container && shopOn(b) != null));
    }
}
