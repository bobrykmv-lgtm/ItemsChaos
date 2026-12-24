package gg.chaossmp.itemschaos;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Player;
import org.bukkit.entity.Snowball;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.io.File;
import java.io.IOException;
import java.util.*;

public final class ItemsChaos extends JavaPlugin implements Listener {

    private NamespacedKey itemKey;
    private NamespacedKey bagKey;

    private final Map<UUID, Inventory> openBags = new HashMap<>();
    private final Map<UUID, UUID> bagOwners = new HashMap<>();

    private final Map<Location, Material> temporaryLights = new HashMap<>();
    private final Map<Location, BukkitTask> lightTasks = new HashMap<>();

    private final Map<Location, Integer> cornCrops = new HashMap<>();
    private final Set<Location> cabbageCrops = new HashSet<>();

    private File bagsFile;
    private org.bukkit.configuration.file.YamlConfiguration bagsData;

    private final Random random = new Random();

    private static final String BAG_TITLE = "Сумка";

    @Override
    public void onEnable() {
        saveDefaultConfig();

        itemKey = new NamespacedKey(this, "custom_item");
        bagKey = new NamespacedKey(this, "bag_id");

        loadBags();

        getServer().getPluginManager().registerEvents(this, this);

        registerRecipes();
        startCropGrowth();

        getLogger().info("ItemsChaos успешно загружен.");
    }

    @Override
    public void onDisable() {
        for (UUID playerId : new HashSet<>(openBags.keySet())) {
            saveBag(playerId);
        }

        for (Map.Entry<Location, BukkitTask> entry : lightTasks.entrySet()) {
            entry.getValue().cancel();
        }

        for (Map.Entry<Location, Material> entry : temporaryLights.entrySet()) {
            Block block = entry.getKey().getBlock();

            if (block.getType() == Material.LIGHT) {
                block.setType(entry.getValue(), false);
            }
        }

        saveBags();
    }

    // =========================================================
    // ITEMS
    // =========================================================

    private ItemStack createItem(String id, Material material, String name) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();

        meta.setDisplayName(name);
        meta.getPersistentDataContainer().set(
                itemKey,
                PersistentDataType.STRING,
                id
        );

        item.setItemMeta(meta);
        return item;
    }

    private String getItemId(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return null;
        }

        return item.getItemMeta()
                .getPersistentDataContainer()
                .get(itemKey, PersistentDataType.STRING);
    }

    private boolean isItem(ItemStack item, String id) {
        return id.equals(getItemId(item));
    }

    private ItemStack cabbage() {
        return createItem("cabbage", Material.APPLE, "Капуста");
    }

    private ItemStack corn() {
        return createItem("corn", Material.SWEET_BERRIES, "Кукуруза");
    }

    private ItemStack cheese() {
        return createItem("cheese", Material.COOKED_BEEF, "Сыр");
    }

    private ItemStack tomato() {
        return createItem("tomato", Material.CARROT, "Помидор");
    }

    private ItemStack umbrella() {
        return createItem("umbrella", Material.STICK, "Зонт");
    }

    private ItemStack flashlight() {
        return createItem("flashlight", Material.BLAZE_ROD, "Фонарик");
    }

    private ItemStack bag() {
        ItemStack item = createItem("bag", Material.BUNDLE, "Сумка");

        ItemMeta meta = item.getItemMeta();

        meta.getPersistentDataContainer().set(
                bagKey,
                PersistentDataType.STRING,
                UUID.randomUUID().toString()
        );

        meta.setLore(List.of("§7Вместимость: 9 слотов"));

        item.setItemMeta(meta);
        return item;
    }

    // =========================================================
    // RECIPES
    // =========================================================

    private void registerRecipes() {

        if (getConfig().getBoolean("cabbage.enabled", true)) {
            ShapelessRecipe recipe = new ShapelessRecipe(
                    new NamespacedKey(this, "cabbage_recipe"),
                    cabbage()
            );

            recipe.addIngredient(Material.APPLE);
            recipe.addIngredient(Material.OAK_LEAVES);
            recipe.addIngredient(Material.OAK_LEAVES);
            recipe.addIngredient(Material.WHEAT);
            recipe.addIngredient(Material.CARROT);

            getServer().addRecipe(recipe);
        }

        if (getConfig().getBoolean("corn.enabled", true)) {
            ShapelessRecipe recipe = new ShapelessRecipe(
                    new NamespacedKey(this, "corn_recipe"),
                    corn()
            );

            recipe.addIngredient(Material.WHEAT);
            recipe.addIngredient(Material.WHEAT);
            recipe.addIngredient(Material.SUGAR_CANE);
            recipe.addIngredient(Material.YELLOW_DYE);
            recipe.addIngredient(Material.STICK);

            getServer().addRecipe(recipe);
        }
    }

    // =========================================================
    // COMMAND
    // =========================================================

    @Override
    public boolean onCommand(
            org.bukkit.command.CommandSender sender,
            org.bukkit.command.Command command,
            String label,
            String[] args
    ) {
        if (!command.getName().equalsIgnoreCase("itemschaos")) {
            return false;
        }

        if (!sender.hasPermission("itemschaos.admin")) {
            sender.sendMessage("§cУ вас нет прав.");
            return true;
        }

        if (args.length < 2 || !args[0].equalsIgnoreCase("give")) {
            sender.sendMessage("§cИспользование: /itemschaos give <предмет> [игрок]");
            return true;
        }

        Player target;

        if (args.length >= 3) {
            target = Bukkit.getPlayerExact(args[2]);

            if (target == null) {
                sender.sendMessage("§cИгрок не найден.");
                return true;
            }
        } else if (sender instanceof Player player) {
            target = player;
        } else {
            sender.sendMessage("§cУкажите игрока.");
            return true;
        }

        ItemStack item = switch (args[1].toLowerCase(Locale.ROOT)) {
            case "bag" -> bag();
            case "umbrella" -> umbrella();
            case "flashlight" -> flashlight();
            case "cabbage" -> cabbage();
            case "corn" -> corn();
            case "cheese" -> cheese();
            case "tomato" -> tomato();
            default -> null;
        };

        if (item == null) {
            sender.sendMessage("§cНеизвестный предмет.");
            sender.sendMessage("§7Предметы: bag, umbrella, flashlight, cabbage, corn, cheese, tomato");
            return true;
        }

        target.getInventory().addItem(item);
        sender.sendMessage("§aПредмет выдан игроку " + target.getName() + ".");
        target.sendMessage("§aВы получили предмет ItemsChaos.");

        return true;
    }

    // =========================================================
    // INTERACTIONS
    // =========================================================

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        ItemStack item = event.getItem();

        if (item == null) {
            return;
        }

        String id = getItemId(item);

        if (id == null) {
            return;
        }

        Action action = event.getAction();

        if (id.equals("bag") && action == Action.RIGHT_CLICK_AIR
                || id.equals("bag") && action == Action.RIGHT_CLICK_BLOCK) {

            event.setCancelled(true);
            openBag(player, item);
            return;
        }

        if (id.equals("flashlight") && action == Action.LEFT_CLICK_AIR
                || id.equals("flashlight") && action == Action.LEFT_CLICK_BLOCK) {

            event.setCancelled(true);
            useFlashlight(player);
            return;
        }

        if (action == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null) {

            if (id.equals("cabbage")) {
                if (plantCabbage(player, event.getClickedBlock(), event.getBlockFace())) {
                    event.setCancelled(true);
                    consumeOne(player, event.getHand());
                }
                return;
            }

            if (id.equals("corn")) {
                if (plantCorn(player, event.getClickedBlock(), event.getBlockFace())) {
                    event.setCancelled(true);
                    consumeOne(player, event.getHand());
                }
            }
        }

        if (id.equals("tomato")
                && action == Action.RIGHT_CLICK_AIR
                || id.equals("tomato") && action == Action.RIGHT_CLICK_BLOCK) {

            if (player.isSneaking()) {
                event.setCancelled(true);

                Snowball projectile = player.launchProjectile(Snowball.class);
                projectile.setItem(new ItemStack(Material.RED_DYE));
                projectile.setVelocity(player.getLocation().getDirection().multiply(1.5));

                consumeOne(player, event.getHand());
            }
        }
    }

    private void consumeOne(Player player, EquipmentSlot hand) {
        if (hand == null) {
            return;
        }

        ItemStack item = hand == EquipmentSlot.OFF_HAND
                ? player.getInventory().getItemInOffHand()
                : player.getInventory().getItemInMainHand();

        if (item.getAmount() <= 1) {
            if (hand == EquipmentSlot.OFF_HAND) {
                player.getInventory().setItemInOffHand(null);
            } else {
                player.getInventory().setItemInMainHand(null);
            }
        } else {
            item.setAmount(item.getAmount() - 1);
        }
    }

    // =========================================================
    // BAG
    // =========================================================

    private void openBag(Player player, ItemStack bagItem) {
        if (!getConfig().getBoolean("bag.enabled", true)) {
            return;
        }

        if (!bagItem.hasItemMeta()) {
            return;
        }

        String bagId = bagItem.getItemMeta()
                .getPersistentDataContainer()
                .get(bagKey, PersistentDataType.STRING);

        if (bagId == null) {
            return;
        }

        UUID id;

        try {
            id = UUID.fromString(bagId);
        } catch (IllegalArgumentException exception) {
            return;
        }

        Inventory inventory = Bukkit.createInventory(
                null,
                9,
                BAG_TITLE
        );

        String path = "bags." + id;

        if (bagsData.contains(path)) {
            for (int slot = 0; slot < 9; slot++) {
                ItemStack content = bagsData.getItemStack(path + "." + slot);

                if (content != null && !isItem(content, "bag")) {
                    inventory.setItem(slot, content);
                }
            }
        }

        openBags.put(player.getUniqueId(), inventory);
        bagOwners.put(player.getUniqueId(), id);

        player.openInventory(inventory);
    }

    @EventHandler
    public void onBagClick(InventoryClickEvent event) {
        if (!BAG_TITLE.equals(event.getView().getTitle())) {
            return;
        }

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        ItemStack cursor = event.getCursor();

        if (isItem(cursor, "bag")) {
            event.setCancelled(true);
            return;
        }

        if (event.getClick() == ClickType.NUMBER_KEY) {
            ItemStack hotbar = player.getInventory().getItem(event.getHotbarButton());

            if (isItem(hotbar, "bag")) {
                event.setCancelled(true);
            }
        }

        if (event.getAction() == InventoryAction.COLLECT_TO_CURSOR
                && isItem(event.getCurrentItem(), "bag")) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onBagDrag(InventoryDragEvent event) {
        if (!BAG_TITLE.equals(event.getView().getTitle())) {
            return;
        }

        if (isItem(event.getOldCursor(), "bag")) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onBagClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) {
            return;
        }

        if (!BAG_TITLE.equals(event.getView().getTitle())) {
            return;
        }

        saveBag(player.getUniqueId());
    }

    @EventHandler
    public void onBagQuit(PlayerQuitEvent event) {
        saveBag(event.getPlayer().getUniqueId());
    }

    private void saveBag(UUID playerId) {
        Inventory inventory = openBags.remove(playerId);
        UUID bagId = bagOwners.remove(playerId);

        if (inventory == null || bagId == null) {
            return;
        }

        String path = "bags." + bagId;

        for (int slot = 0; slot < 9; slot++) {
            bagsData.set(
                    path + "." + slot,
                    inventory.getItem(slot)
            );
        }

        saveBags();
    }

    private void loadBags() {
        bagsFile = new File(getDataFolder(), "bags.yml");

        if (!getDataFolder().exists()) {
            getDataFolder().mkdirs();
        }

        bagsData = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(bagsFile);
    }

    private void saveBags() {
        try {
            bagsData.save(bagsFile);
        } catch (IOException exception) {
            getLogger().severe("Не удалось сохранить сумки: " + exception.getMessage());
        }
    }

    // =========================================================
    // FLASHLIGHT
    // =========================================================

    private void useFlashlight(Player player) {
        if (!getConfig().getBoolean("flashlight.enabled", true)) {
            return;
        }

        int range = getConfig().getInt("flashlight.range", 12);

        RayTraceResult result = player.getWorld().rayTraceBlocks(
                player.getEyeLocation(),
                player.getEyeLocation().getDirection(),
                range,
                FluidCollisionMode.NEVER,
                true
        );

        if (result == null || result.getHitBlock() == null) {
            return;
        }

        Block target = result.getHitBlock().getRelative(result.getHitBlockFace());

        if (!target.getType().isAir()) {
            return;
        }

        Location location = target.getLocation();

        if (temporaryLights.containsKey(location)) {
            return;
        }

        temporaryLights.put(location, Material.AIR);
        target.setType(Material.LIGHT, false);

        int duration = getConfig().getInt("flashlight.duration-ticks", 40);

        BukkitTask task = Bukkit.getScheduler().runTaskLater(this, () -> {
            Block block = location.getBlock();

            if (block.getType() == Material.LIGHT) {
                block.setType(Material.AIR, false);
            }

            temporaryLights.remove(location);
            lightTasks.remove(location);
        }, duration);

        lightTasks.put(location, task);
    }

    // =========================================================
    // CABBAGE
    // =========================================================

    private boolean plantCabbage(Player player, Block clicked, BlockFace face) {
        if (!getConfig().getBoolean("cabbage.growth-enabled", true)) {
            return false;
        }

        Block soil = clicked.getRelative(face);

        if (clicked.getType() != Material.FARMLAND
                || !soil.getType().isAir()) {
            return false;
        }

        soil.setType(Material.WHEAT, false);

        Ageable age = (Ageable) soil.getBlockData();
        age.setAge(0);
        soil.setBlockData(age, false);

        cabbageCrops.add(soil.getLocation());

        player.sendMessage("§aВы посадили капусту.");
        return true;
    }

    @EventHandler
    public void onCabbageBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        Location location = block.getLocation();

        if (!cabbageCrops.contains(location)) {
            return;
        }

        event.setDropItems(false);
        cabbageCrops.remove(location);

        Ageable age = (Ageable) block.getBlockData();

        if (age.getAge() < age.getMaximumAge()) {
            return;
        }

        int min = getConfig().getInt("cabbage.min-drops", 2);
        int max = getConfig().getInt("cabbage.max-drops", 3);

        int amount = random.nextInt(Math.max(1, max - min + 1)) + min;

        block.getWorld().dropItemNaturally(
                block.getLocation(),
                createStack(cabbage(), amount)
        );
    }

    // =========================================================
    // CORN
    // =========================================================

    private boolean plantCorn(Player player, Block clicked, BlockFace face) {
        if (!getConfig().getBoolean("corn.enabled", true)) {
            return false;
        }

        Block soil = clicked.getRelative(face);

        if (clicked.getType() != Material.FARMLAND
                || !soil.getType().isAir()) {
            return false;
        }

        soil.setType(Material.SUGAR_CANE, false);
        cornCrops.put(soil.getLocation(), 1);

        player.sendMessage("§aВы посадили кукурузу.");
        return true;
    }

    @EventHandler
    public void onCornBreak(BlockBreakEvent event) {
        Block block = event.getBlock();

        if (block.getType() != Material.SUGAR_CANE) {
            return;
        }

        Location base = findCornBase(block);

        if (base == null) {
            return;
        }

        int height = cornCrops.getOrDefault(base, 1);

        int brokenY = block.getY();
        int baseY = base.getBlockY();

        int amount = height - (brokenY - baseY);

        event.setDropItems(false);

        for (int y = baseY; y < baseY + height; y++) {
            Block part = base.getWorld().getBlockAt(
                    base.getBlockX(),
                    y,
                    base.getBlockZ()
            );

            if (part.getType() == Material.SUGAR_CANE) {
                part.setType(Material.AIR, false);
            }
        }

        cornCrops.remove(base);

        if (amount > 0) {
            block.getWorld().dropItemNaturally(
                    block.getLocation(),
                    createStack(corn(), amount)
            );
        }
    }

    private Location findCornBase(Block block) {
        int maxHeight = getConfig().getInt("corn.max-height", 3);

        for (int y = 0; y < maxHeight; y++) {
            Location possibleBase = block.getLocation().clone().subtract(0, y, 0);

            if (cornCrops.containsKey(possibleBase)) {
                return possibleBase;
            }
        }

        return null;
    }

    private void startCropGrowth() {
        new BukkitRunnable() {
            @Override
            public void run() {
                growCorn();
                growCabbage();
            }
        }.runTaskTimer(this, 100L, 100L);
    }

    private void growCorn() {
        if (!getConfig().getBoolean("corn.enabled", true)) {
            return;
        }

        int maxHeight = getConfig().getInt("corn.max-height", 3);

        for (Location base : new HashSet<>(cornCrops.keySet())) {
            if (!base.getWorld().isChunkLoaded(
                    base.getBlockX() >> 4,
                    base.getBlockZ() >> 4
            )) {
                continue;
            }

            int height = cornCrops.getOrDefault(base, 1);

            if (height >= maxHeight) {
                continue;
            }

            int min = getConfig().getInt("corn.growth-min-seconds", 120);
            int max = getConfig().getInt("corn.growth-max-seconds", 180);

            if (random.nextInt(Math.max(1, max - min + 1)) == 0) {
                Block top = base.getWorld().getBlockAt(
                        base.getBlockX(),
                        base.getBlockY() + height,
                        base.getBlockZ()
                );

                if (top.getType().isAir()) {
                    top.setType(Material.SUGAR_CANE, false);
                    cornCrops.put(base, height + 1);
                }
            }
        }
    }

    private void growCabbage() {
        for (Location location : new HashSet<>(cabbageCrops)) {
            if (!location.getWorld().isChunkLoaded(
                    location.getBlockX() >> 4,
                    location.getBlockZ() >> 4
            )) {
                continue;
            }

            Block block = location.getBlock();

            if (block.getType() != Material.WHEAT) {
                cabbageCrops.remove(location);
                continue;
            }

            Ageable age = (Ageable) block.getBlockData();

            if (age.getAge() < age.getMaximumAge() && random.nextInt(8) == 0) {
                age.setAge(age.getAge() + 1);
                block.setBlockData(age, false);
            }
        }
    }

    @EventHandler
    public void onVanillaCropGrowth(BlockGrowEvent event) {
        if (cabbageCrops.contains(event.getBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    // =========================================================
    // FOOD
    // =========================================================

    @EventHandler
    public void onFoodConsume(org.bukkit.event.player.PlayerItemConsumeEvent event) {
        ItemStack item = event.getItem();
        String id = getItemId(item);

        if (id == null) {
            return;
        }

        Player player = event.getPlayer();

        switch (id) {
            case "cabbage" -> {
                player.setFoodLevel(Math.min(20, player.getFoodLevel() + 3));
                player.setSaturation(Math.min(20, player.getSaturation() + 2));
            }

            case "corn" -> {
                player.setFoodLevel(Math.min(20, player.getFoodLevel() + 4));
                player.setSaturation(Math.min(20, player.getSaturation() + 3));
            }

            case "cheese" -> {
                player.setFoodLevel(Math.min(20, player.getFoodLevel() + 6));
                player.setSaturation(Math.min(20, player.getSaturation() + 5));
            }

            case "tomato" -> {
                player.setFoodLevel(Math.min(20, player.getFoodLevel() + 2));
                player.setSaturation(Math.min(20, player.getSaturation() + 1));
            }
        }
    }

    // =========================================================
    // PLAYER HEADS
    // =========================================================

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerDeath(PlayerDeathEvent event) {
        if (!getConfig().getBoolean("player-heads.enabled", true)) {
            return;
        }

        double chance = getConfig().getDouble("player-heads.drop-chance", 100);

        if (random.nextDouble() * 100 > chance) {
            return;
        }

        Player dead = event.getEntity();

        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) head.getItemMeta();

        meta.setOwningPlayer(dead);
        meta.setDisplayName("Голова " + dead.getName());

        head.setItemMeta(meta);

        event.getDrops().add(head);
    }

    // =========================================================
    // UTILS
    // =========================================================

    private ItemStack createStack(ItemStack item, int amount) {
        ItemStack stack = item.clone();
        stack.setAmount(amount);
        return stack;
    }
}
