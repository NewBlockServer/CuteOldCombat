package me.liuyingowo.oldcombat.module;

import me.liuyingowo.oldcombat.nms.Version;
import me.liuyingowo.oldcombat.nms.bridge.LegacyPlayerBridge;
import me.liuyingowo.oldcombat.util.Schedulers;
import org.bukkit.Bukkit;
import org.bukkit.Tag;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Method;

public class SwordBlockingModule extends Module {

    public SwordBlockingModule(JavaPlugin plugin) {
        super(plugin);
    }

    @Override
    public void onLoad() {
        warnIfBlockingUnavailable();
        initializeBlocking();
    }

    @Override
    public void onUnload() {
        restoreAllBlocking();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        var player = event.getPlayer();
        Schedulers.entityLater(plugin, player, 1L, () -> refreshBlocking(player));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        var player = event.getPlayer();
        Schedulers.entityLater(plugin, player, 1L, () -> refreshBlocking(player));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
        var player = event.getPlayer();
        Schedulers.entityLater(plugin, player, 1L, () -> refreshBlocking(player));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerItemHeld(PlayerItemHeldEvent event) {
        var player = event.getPlayer();
        if (!blockingEnabled(player)) {
            return;
        }
        // 不再在切槽时剥离旧槽位并延迟 1 tick 回写主手：所有背包内的剑在进入 1.8.8
        // 模式时就已带好组件，这里只对新槽位做即时兜底，避免切剑瞬间无法格挡或
        // 延迟 SetSlot 包打断客户端正在进行的格挡动作。
        int newSlot = event.getNewSlot();
        var inventory = player.getInventory();
        var nextItem = inventory.getItem(newSlot);
        if (SwordBlockingComponents.apply(nextItem)) {
            inventory.setItem(newSlot, nextItem);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerSwapHandItems(PlayerSwapHandItemsEvent event) {
        var player = event.getPlayer();
        Schedulers.entityLater(plugin, player, 1L, () -> {
            if (!player.isOnline()) {
                return;
            }
            var inventory = player.getInventory();
            var offHand = inventory.getItemInOffHand();
            if (SwordBlockingComponents.clear(offHand)) {
                inventory.setItemInOffHand(offHand);
            }
            if (blockingEnabled(player)) {
                var mainHand = inventory.getItemInMainHand();
                if (SwordBlockingComponents.apply(mainHand)) {
                    inventory.setItemInMainHand(mainHand);
                }
            }
        });
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerInteract(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        var player = event.getPlayer();
        if (!blockingEnabled(player)) {
            return;
        }
        var inventory = player.getInventory();
        var mainHand = inventory.getItemInMainHand();
        if (SwordBlockingComponents.apply(mainHand)) {
            inventory.setItemInMainHand(mainHand);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityPickupItem(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player player) || !blockingEnabled(player)) {
            return;
        }
        var stack = event.getItem().getItemStack();
        if (SwordBlockingComponents.apply(stack)) {
            event.getItem().setItemStack(stack);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        boolean enabled = blockingEnabled(player);
        Inventory top = event.getView().getTopInventory();
        boolean externalContainer = top != null && top.getHolder() != player
                && event.getView().getType() != org.bukkit.event.inventory.InventoryType.CRAFTING
                && event.getView().getType() != org.bukkit.event.inventory.InventoryType.CREATIVE;
        Schedulers.entityLater(plugin, player, 1L, () -> {
            if (!player.isOnline()) {
                return;
            }
            if (externalContainer && player.getOpenInventory().getTopInventory() == top) {
                for (int i = 0; i < top.getSize(); i++) {
                    ItemStack item = top.getItem(i);
                    if (SwordBlockingComponents.clear(item)) {
                        top.setItem(i, item);
                    }
                }
            }
            if (enabled && blockingEnabled(player)) {
                applyBlocking(player);
            } else {
                sweepBlocking(player);
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDropItem(PlayerDropItemEvent event) {
        var dropped = event.getItemDrop().getItemStack();
        if (SwordBlockingComponents.clear(dropped)) {
            event.getItemDrop().setItemStack(dropped);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeath(PlayerDeathEvent event) {
        for (ItemStack drop : event.getDrops()) {
            SwordBlockingComponents.clear(drop);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        sweepBlocking(event.getPlayer());
    }

    public void initializeBlocking() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            Schedulers.entity(plugin, player, () -> refreshBlocking(player));
        }
    }

    /**
     * Apply the component when this player should block, otherwise strip any leftover
     * component (e.g. a crash between enabling a 1.8.8 fight and leaving it).
     */
    public void refreshBlocking(Player player) {
        if (player == null) {
            return;
        }
        if (blockingEnabled(player)) {
            applyBlocking(player);
        } else {
            sweepBlocking(player);
        }
    }

    public void applyBlocking(Player player) {
        if (player == null || !blockingEnabled(player)) {
            return;
        }
        var inventory = player.getInventory();
        // 给背包内所有剑统一打上 CONSUMABLE，且仅在组件实际缺失时回写槽位：
        // 1. 玩家切到剑的当帧即可右键格挡，无 1 tick 延迟；
        // 2. 避免已带组件的剑被重复 setItemInMainHand 打断正在进行的格挡动画。
        var storage = inventory.getStorageContents();
        for (int slot = 0; slot < storage.length; slot++) {
            ItemStack item = storage[slot];
            if (SwordBlockingComponents.apply(item)) {
                inventory.setItem(slot, item);
            }
        }
        var offHand = inventory.getItemInOffHand();
        if (SwordBlockingComponents.clear(offHand)) {
            inventory.setItemInOffHand(offHand);
        }
    }

    // 清主手 + 副手 + 整个背包
    public void sweepBlocking(Player player) {
        if (player == null) {
            return;
        }
        var inventory = player.getInventory();

        var mainHand = inventory.getItemInMainHand();
        if (SwordBlockingComponents.clear(mainHand)) {
            inventory.setItemInMainHand(mainHand);
        }
        var offHand = inventory.getItemInOffHand();
        if (SwordBlockingComponents.clear(offHand)) {
            inventory.setItemInOffHand(offHand);
        }

        var storage = inventory.getStorageContents();
        for (int slot = 0; slot < storage.length; slot++) {
            if (SwordBlockingComponents.clear(storage[slot])) {
                inventory.setItem(slot, storage[slot]);
            }
        }
    }

    public void restoreHands(Player player) {
        if (player == null) {
            return;
        }
        var inventory = player.getInventory();
        var mainHand = inventory.getItemInMainHand();
        if (SwordBlockingComponents.clear(mainHand)) {
            inventory.setItemInMainHand(mainHand);
        }
        var offHand = inventory.getItemInOffHand();
        if (SwordBlockingComponents.clear(offHand)) {
            inventory.setItemInOffHand(offHand);
        }
    }

    public void restoreAllBlocking() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            Schedulers.runOnEntity(plugin, player, () -> sweepBlocking(player));
        }
    }

    private void restoreSlot(Player player, int slot) {
        var inventory = player.getInventory();
        var item = inventory.getItem(slot);
        if (SwordBlockingComponents.clear(item)) {
            inventory.setItem(slot, item);
        }
    }

    private boolean blockingEnabled(Player player) {
        if (!SwordBlockingComponents.available() || !plugin.getConfig().getBoolean("enable")) {
            return false;
        }
        // Per-player mode: 1.8.8 kit fighters always get sword blocking (full 1.8 suite),
        // everyone else never does. Global mode keeps the config toggle.
        if (LegacyPlayerBridge.per_player) {
            return player != null && LegacyPlayerBridge.isTarget(player.getUniqueId());
        }
        return plugin.getConfig().getBoolean("sword_blocking.enabled", true);
    }

    private void warnIfBlockingUnavailable() {
        if (!plugin.getConfig().getBoolean("enable")
                || (!LegacyPlayerBridge.per_player
                && !plugin.getConfig().getBoolean("sword_blocking.enabled", true))
                || SwordBlockingComponents.available()) {
            return;
        }

        String version = Version.getCurrentMinecraftVersion();
        if (Version.CURRENT == null || Version.CURRENT == Version.v1_20_R4) {
            plugin.getLogger().warning("Sword blocking is unavailable on " + version
                    + "; the feature stays disabled.");
            return;
        }

        plugin.getLogger().warning("Sword blocking is DISABLED on " + version
                + ": Paper data-component API could not be initialised ("
                + SwordBlockingComponents.failureReason() + "). "
        );
    }


    public static class SwordBlockingComponents {
        private static final float CONSUME_SECONDS = 3600.0F;

        private static final boolean AVAILABLE;
        private static final Method SET_DATA;
        private static final Method HAS_DATA;
        private static final Method UNSET_DATA;
        private static final Object CONSUMABLE_TYPE;
        private static final Object CONSUMABLE_VALUE;
        private static final String FAILURE_REASON;

        static {
            boolean available = false;
            Method setData = null;
            Method hasData = null;
            Method unsetData = null;
            Object type = null;
            Object value = null;
            String failure = null;

            try {
                Class<?> componentTypes = Class.forName("io.papermc.paper.datacomponent.DataComponentTypes");
                Class<?> componentType = Class.forName("io.papermc.paper.datacomponent.DataComponentType");
                Class<?> valuedType = Class.forName("io.papermc.paper.datacomponent.DataComponentType$Valued");
                Class<?> consumable = Class.forName("io.papermc.paper.datacomponent.item.Consumable");
                Class<?> consumableBuilder = Class.forName("io.papermc.paper.datacomponent.item.Consumable$Builder");
                Class<?> animation = Class.forName("io.papermc.paper.datacomponent.item.consumable.ItemUseAnimation");

                type = componentTypes.getField("CONSUMABLE").get(null);

                Object builder = consumable.getMethod("consumable").invoke(null);
                builder = consumableBuilder.getMethod("consumeSeconds", float.class).invoke(builder, CONSUME_SECONDS);
                builder = consumableBuilder.getMethod("animation", animation).invoke(builder, animation.getField("BLOCK").get(null));
                builder = consumableBuilder.getMethod("hasConsumeParticles", boolean.class).invoke(builder, false);
                try {
                    // 静默格挡（清空默认吃食物音效）；旧 API 若无该重载则安全跳过。
                    Method soundMethod = consumableBuilder.getMethod("sound", org.bukkit.Sound.class);
                    builder = soundMethod.invoke(builder, new Object[]{null});
                } catch (Throwable ignored) {
                }
                value = consumableBuilder.getMethod("build").invoke(builder);

                setData = ItemStack.class.getMethod("setData", valuedType, Object.class);
                hasData = ItemStack.class.getMethod("hasData", componentType);
                unsetData = ItemStack.class.getMethod("unsetData", componentType);
                available = true;
            } catch (Throwable t) {
                // 1.20.6 / 1.21.x 早期版本的 paper-api：没有 data component API，功能自动停用
                available = false;
                failure = t.getClass().getSimpleName() + (t.getMessage() == null ? "" : ": " + t.getMessage());
            }

            AVAILABLE = available;
            SET_DATA = setData;
            HAS_DATA = hasData;
            UNSET_DATA = unsetData;
            CONSUMABLE_TYPE = type;
            CONSUMABLE_VALUE = value;
            FAILURE_REASON = failure;
        }

        private SwordBlockingComponents() {
        }

        public static boolean available() {
            return AVAILABLE;
        }

        public static String failureReason() {
            return FAILURE_REASON;
        }

        public static boolean isSword(ItemStack stack) {
            if (stack == null || stack.getType().isAir()) {
                return false;
            }
            try {
                // Tag constants are deprecated on newer Paper versions; never let a
                // tag lookup failure break the whole fight start.
                return Tag.ITEMS_SWORDS.isTagged(stack.getType());
            } catch (Throwable ignored) {
                return false;
            }
        }

        public static boolean apply(ItemStack stack) {
            if (!AVAILABLE || !isSword(stack)) {
                return false;
            }
            try {
                if ((Boolean) HAS_DATA.invoke(stack, CONSUMABLE_TYPE)) {
                    return false;
                }
                SET_DATA.invoke(stack, CONSUMABLE_TYPE, CONSUMABLE_VALUE);
                return true;
            } catch (Throwable ignored) {
                return false;
            }
        }

        public static boolean clear(ItemStack stack) {
            if (!AVAILABLE || !isSword(stack)) {
                return false;
            }
            try {
                if (!(Boolean) HAS_DATA.invoke(stack, CONSUMABLE_TYPE)) {
                    return false;
                }
                UNSET_DATA.invoke(stack, CONSUMABLE_TYPE);
                return true;
            } catch (Throwable ignored) {
                return false;
            }
        }
    }
}
