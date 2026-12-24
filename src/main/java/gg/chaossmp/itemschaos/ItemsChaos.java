package gg.chaossmp.itemschaos;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.entity.Snowball;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;

import java.io.File;
import java.io.IOException;
import java.util.*;

public final class ItemsChaos extends JavaPlugin implements Listener {

    private NamespacedKey itemKey;
    private NamespacedKey bagKey;

    private final Random random = new Random();

    private final Map<UUID, Inventory> openBags = new HashMap<>();
    private final Map<UUID, String> openedBagIds = new HashMap<>();

    private final Map<Location, Integer> cornCrops = new HashMap<>();
    private final Set<Location> cabbageCrops = new HashSet<>();

    private final Map<Location, Integer> cornGrowthTimers = new HashMap<>();

    private File bagsFile;
    private org.bukkit.configuration.file.YamlConfiguration bagsData;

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

        getLogger().info("ItemsChaos загружен.");
    }

    @Override
    public void onDisable() {
        for (UUID playerId : new HashSet<>(openBags.keySet())) {
            saveBag(playerId);
        }

        saveBags();
    }

    // =====================================================
    // CUSTOM ITEMS
    // =====================================================

    private ItemStack createItem(String id, Material material, String name) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();

        meta.setDisplayName(name);

        meta.getPersistentDataContainer().set(
                itemKey,
                PersistentDataType.STRING,
                id
        );

        // Модель из ресурс-пака
        meta.setItemModel(new NamespacedKey("chaossmp", id));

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

    // =====================================================
    // ALL CRAFTING RECIPES
    // =====================================================

    private void registerRecipes() {

        // СУМКА
        ShapedRecipe bagRecipe = new ShapedRecipe(
                new NamespacedKey(this, "bag_recipe"),
                bag()
        );

        bagRecipe.shape(
                "LLL",
                "LSC",
                "LLL"
        );

        bagRecipe.setIngredient('L', Material.LEATHER);
        bagRecipe.setIngredient('S', Material.STRING);
        bagRecipe.setIngredient('C', Material.CHEST);

        Bukkit.addRecipe(bagRecipe);

        // КАПУСТА
        ShapelessRecipe cabbageRecipe = new ShapelessRecipe(
                new NamespacedKey(this, "cabbage_recipe"),
                cabbage()
        );

        cabbageRecipe.addIngredient(Material.APPLE);
        cabbageRecipe.addIngredient(Material.OAK_LEAVES);
        cabbageRecipe.addIngredient(Material.OAK_LEAVES);
        cabbageRecipe.addIngredient(Material.WHEAT);
        cabbageRecipe.addIngredient(Material.CARROT);

        Bukkit.addRecipe(cabbageRecipe);

        // КУКУРУЗА
        ShapelessRecipe cornRecipe = new ShapelessRecipe(
                new NamespacedKey(this, "corn_recipe"),
                corn()
        );

        cornRecipe.addIngredient(Material.WHEAT);
        cornRecipe.addIngredient(Material.WHEAT);
        cornRecipe.addIngredient(Material.SUGAR_CANE);
        cornRecipe.addIngredient(Material.YELLOW_DYE);
        cornRecipe.addIngredient(Material.STICK);

        Bukkit.addRecipe(cornRecipe);

        // ЗОНТ
        ShapedRecipe umbrellaRecipe = new ShapedRecipe(
                new NamespacedKey(this, "umbrella_recipe"),
                umbrella()
        );

        umbrellaRecipe.shape(
                "WWW",
                " S ",
                " S "
        );

        umbrellaRecipe.setIngredient('W', Material.RED_WOOL);
        umbrellaRecipe.setIngredient('S', Material.STICK);

        Bukkit.addRecipe(umbrellaRecipe);

        // ФОНАРИК
        ShapedRecipe flashlightRecipe = new ShapedRecipe(
                new NamespacedKey(this, "flashlight_recipe"),
                flashlight()
        );

        flashlightRecipe.shape(
                " I ",
                "RTG",
                " I "
        );

        flashlightRecipe.setIngredient('I', Material.IRON_INGOT);
        flashlightRecipe.setIngredient('R', Material.REDSTONE);
        flashlightRecipe.setIngredient('T', Material.TORCH);
        flashlightRecipe.setIngredient('G', Material.GLASS);

        Bukkit.addRecipe(flashlightRecipe);

        // СЫР
        ShapelessRecipe cheeseRecipe = new ShapelessRecipe(
                new NamespacedKey(this, "cheese_recipe"),
                cheese()
        );

        cheeseRecipe.addIngredient(Material.MILK_BUCKET);
        cheeseRecipe.addIngredient(Material.WHEAT);
        cheeseRecipe.addIngredient(Material.SUGAR);

        Bukkit.addRecipe(cheeseRecipe);

        // ПОМИДОР
        ShapelessRecipe tomatoRecipe = new ShapelessRecipe(
                new NamespacedKey(this, "tomato_recipe"),
                tomato()
        );

        tomatoRecipe.addIngredient(Material.BEETROOT);
        tomatoRecipe.addIngredient(Material.RED_DYE);
        tomatoRecipe.addIngredient(Material.WHEAT);

        Bukkit.addRecipe(tomatoRecipe);

        getLogger().info("Все рецепты ItemsChaos зарегистрированы.");
    }

    // =====================================================
    // COMMAND
    // =====================================================

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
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
            sender.sendMessage("§7bag, umbrella, flashlight, cabbage, corn, cheese, tomato");
            return true;
        }

        target.getInventory().addItem(item);

        sender.sendMessage("§aПредмет выдан игроку " + target.getName() + ".");
        return true;
    }

    // =====================================================
    // INTERACTIONS
    // =====================================================

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }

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

        if (id.equals("bag") &&
                (action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK)) {

            event.setCancelled(true);
            openBag(player, item);
            return;
        }

        if (id.equals("flashlight") &&
                (action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK)) {

            event.setCancelled(true);
            useFlashlight(player);
            return;
        }

        if (action == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null) {

            if (id.equals("cabbage")) {
                if (plantCabbage(player, event.getClickedBlock(), event.getBlockFace())) {
                    event.setCancelled(true);
                    consumeOne(player);
                }
                return;
            }

            if (id.equals("corn")) {
                if (plantCorn(player, event.getClickedBlock(), event.getBlockFace())) {
                    event.setCancelled(true);
                    consumeOne(player);
                }
                return;
            }
        }

        if (id.equals("tomato") &&
                (action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK)
                && player.isSneaking()) {

            event.setCancelled(true);

            Snowball projectile = player.launchProjectile(Snowball.class);
            projectile.setItem(new ItemStack(Material.RED_DYE));
            projectile.setVelocity(player.getLocation().getDirection().multiply(1.5));

            consumeOne(player);
        }
    }

    private void consumeOne(Player player) {
        ItemStack item = player.getInventory().getItemInMainHand();

        if (item.getAmount() <= 1) {
            player.getInventory().setItemInMainHand(null);
        } else {
            item.setAmount(item.getAmount() - 1);
        }
    }

    // =====================================================
    // BAG
    // =====================================================

    private void openBag(Player player, ItemStack bagItem) {
        if (!getConfig().getBoolean("bag.enabled", true)) {
            return;
        }

        String bagId = bagItem.getItemMeta()
                .getPersistentDataContainer()
                .get(bagKey, PersistentDataType.STRING);

        if (bagId == null) {
            return;
        }

        Inventory inventory = Bukkit.createInventory(
                null,
                9,
                BAG_TITLE
        );

        String path = "bags." + bagId;

        for (int slot = 0; slot < 9; slot++) {
            ItemStack content = bagsData.getItemStack(path + "." + slot);

            if (content != null && !isItem(content, "bag")) {
                inventory.setItem(slot, content);
            }
        }

        openBags.put(player.getUniqueId(), inventory);
        openedBagIds.put(player.getUniqueId(), bagId);

        player.openInventory(inventory);
    }

    @EventHandler
    public void onBagClick(InventoryClickEvent event) {
        if (!BAG_TITLE.equals(event.getView().getTitle())) {
            return;
        }

        if (isItem(event.getCursor(), "bag")) {
            event.setCancelled(true);
        }

        if (event.getClick() == ClickType.NUMBER_KEY) {
            ItemStack hotbar = event.getWhoClicked()
                    .getInventory()
                    .getItem(event.getHotbarButton());

            if (isItem(hotbar, "bag")) {
                event.setCancelled(true);
            }
        }

        if (event.getAction() == InventoryAction.COLLECT_TO_CURSOR
                && isItem(event.getCurrentItem(), "bag")) {
            event.setCancelled(true);
        }

        if (event.getClickedInventory() != null
                && event.getClickedInventory().equals(event.getView().getTopInventory())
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
        if (event.getPlayer() instanceof Player player) {
            saveBag(player.getUniqueId());
        }
    }

    private void saveBag(UUID playerId) {
        Inventory inventory = openBags.remove(playerId);
        String bagId = openedBagIds.remove(playerId);

        if (inventory == null || bagId == null) {
            return;
        }

        String path = "bags." + bagId;

        for (int slot = 0; slot < 9; slot++) {
            bagsData.set(path + "." + slot, inventory.getItem(slot));
        }

        saveBags();
    }

    private void loadBags() {
        bagsFile = new File(getDataFolder(), "bags.yml");

        if (!getDataFolder().exists()) {
            getDataFolder().mkdirs();
        }

        bagsData = org.bukkit.configuration.file.YamlConfiguration
                .loadConfiguration(bagsFile);
    }

    private void saveBags() {
        try {
            bagsData.save(bagsFile);
        } catch (IOException exception) {
            getLogger().severe("Ошибка сохранения сумок: " + exception.getMessage());
        }
    }

    // =====================================================
    // FLASHLIGHT
    // =====================================================

    private void useFlashlight(Player player) {
        if (!getConfig().getBoolean("flashlight.enabled", true)) {
            return;
        }

        int range = getConfig().getInt("flashlight.range", 12);

        RayTraceResult result = player.getWorld().rayTraceBlocks(
                player.getEyeLocation(),
                player.getEyeLocation().getDirection(),
                range
        );

        if (result == null || result.getHitBlock() == null) {
            return;
        }

        Block target = result.getHitBlock().getRelative(result.getHitBlockFace());

        if (!target.getType().isAir()) {
            return;
        }

        target.setType(Material.LIGHT, false);

        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (target.getType() == Material.LIGHT) {
                target.setType(Material.AIR, false);
            }
        }, getConfig().getInt("flashlight.duration-ticks", 40));
    }

    // =====================================================
    // CABBAGE
    // =====================================================

    private boolean plantCabbage(Player player, Block clicked, BlockFace face) {
        if (!getConfig().getBoolean("cabbage.enabled", true)) {
            return false;
        }

        if (clicked.getType() != Material.FARMLAND) {
            return false;
        }

        Block soil = clicked.getRelative(face);

        if (!soil.getType().isAir()) {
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

    // =====================================================
    // CORN
    // =====================================================

    private boolean plantCorn(Player player, Block clicked, BlockFace face) {
        if (!getConfig().getBoolean("corn.enabled", true)) {
            return false;
        }

        if (clicked.getType() != Material.FARMLAND) {
            return false;
        }

        Block soil = clicked.getRelative(face);

        if (!soil.getType().isAir()) {
            return false;
        }

        soil.setType(Material.SUGAR_CANE, false);

        Location base = soil.getLocation();
        cornCrops.put(base, 1);

        int min = getConfig().getInt("corn.growth-min-seconds", 120);
        int max = getConfig().getInt("corn.growth-max-seconds", 180);

        cornGrowthTimers.put(
                base,
                random.nextInt(Math.max(1, max - min + 1)) + min
        );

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
        int amount = height - (block.getY() - base.getBlockY());

        event.setDropItems(false);

        for (int y = base.getBlockY(); y < base.getBlockY() + height; y++) {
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
        cornGrowthTimers.remove(base);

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
            Location possible = block.getLocation().clone().subtract(0, y, 0);

            if (cornCrops.containsKey(possible)) {
                return possible;
            }
        }

        return null;
    }

    // =====================================================
    // CROP GROWTH
    // =====================================================

    private void startCropGrowth() {
        new BukkitRunnable() {
            @Override
            public void run() {
                growCorn();
                growCabbage();
            }
        }.runTaskTimer(this, 20L, 20L);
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
            int timer = cornGrowthTimers.getOrDefault(base, 120);

            if (height >= maxHeight) {
                continue;
            }

            timer--;

            if (timer > 0) {
                cornGrowthTimers.put(base, timer);
                continue;
            }

            Block top = base.getWorld().getBlockAt(
                    base.getBlockX(),
                    base.getBlockY() + height,
                    base.getBlockZ()
            );

            if (top.getType().isAir()) {
                top.setType(Material.SUGAR_CANE, false);
                cornCrops.put(base, height + 1);
            }

            int min = getConfig().getInt("corn.growth-min-seconds", 120);
            int max = getConfig().getInt("corn.growth-max-seconds", 180);

            cornGrowthTimers.put(
                    base,
                    random.nextInt(Math.max(1, max - min + 1)) + min
            );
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

    // =====================================================
    // FOOD
    // =====================================================

    @EventHandler
    public void onFoodConsume(PlayerItemConsumeEvent event) {
        String id = getItemId(event.getItem());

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

    // =====================================================
    // PLAYER HEADS
    // =====================================================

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

    // =====================================================
    // UTILS
    // =====================================================

    private ItemStack createStack(ItemStack item, int amount) {
        ItemStack stack = item.clone();
        stack.setAmount(amount);
        return stack;
    }
}
