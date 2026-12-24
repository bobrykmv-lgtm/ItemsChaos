package gg.chaossmp.itemschaos;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.util.*;

public final class ItemsChaos extends JavaPlugin implements Listener {

    private NamespacedKey itemKey;
    private NamespacedKey bagKey;
    private NamespacedKey cropDisplayKey;

    private final Random random = new Random();
    private final Map<UUID, Inventory> openBags = new HashMap<>();
    private final Map<UUID, String> openedBagIds = new HashMap<>();
    private final Map<Location, CropData> crops = new HashMap<>();

    private File bagsFile;
    private File cropsFile;

    private org.bukkit.configuration.file.YamlConfiguration bagsData;
    private org.bukkit.configuration.file.YamlConfiguration cropsData;

    private static final String BAG_TITLE = "Сумка";

    private static final class BagHolder implements InventoryHolder {
        private Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final class CropData {
        String type;
        int stage;
        UUID displayId;

        CropData(String type, int stage, UUID displayId) {
            this.type = type;
            this.stage = stage;
            this.displayId = displayId;
        }
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();

        itemKey = new NamespacedKey(this, "custom_item");
        bagKey = new NamespacedKey(this, "bag_id");
        cropDisplayKey = new NamespacedKey(this, "crop_display");

        loadBags();
        loadCrops();

        getServer().getPluginManager().registerEvents(this, this);

        registerRecipes();
        restoreCropDisplays();
        startCropGrowth();

        getLogger().info("ItemsChaos загружен.");
    }

    @Override
    public void onDisable() {
        for (UUID id : new HashSet<>(openBags.keySet())) {
            saveBag(id);
        }

        saveBags();
        saveCrops();
    }

    // =====================================================
    // ПРЕДМЕТЫ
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

    private ItemStack stack(ItemStack item, int amount) {
        ItemStack copy = item.clone();
        copy.setAmount(amount);
        return copy;
    }

    // =====================================================
    // КРАФТЫ
    // =====================================================

    private void registerRecipes() {

        Bukkit.removeRecipe(new NamespacedKey(this, "bag_recipe"));
        Bukkit.removeRecipe(new NamespacedKey(this, "cabbage_recipe"));
        Bukkit.removeRecipe(new NamespacedKey(this, "corn_recipe"));
        Bukkit.removeRecipe(new NamespacedKey(this, "umbrella_recipe"));
        Bukkit.removeRecipe(new NamespacedKey(this, "flashlight_recipe"));
        Bukkit.removeRecipe(new NamespacedKey(this, "cheese_recipe"));
        Bukkit.removeRecipe(new NamespacedKey(this, "tomato_recipe"));

        ShapedRecipe br = new ShapedRecipe(
                new NamespacedKey(this, "bag_recipe"),
                bag()
        );

        br.shape("LLL", "LSC", "LLL");
        br.setIngredient('L', Material.LEATHER);
        br.setIngredient('S', Material.STRING);
        br.setIngredient('C', Material.CHEST);

        Bukkit.addRecipe(br);

        ShapelessRecipe cr = new ShapelessRecipe(
                new NamespacedKey(this, "cabbage_recipe"),
                cabbage()
        );

        cr.addIngredient(Material.APPLE);
        cr.addIngredient(2, Material.OAK_LEAVES);
        cr.addIngredient(Material.WHEAT);
        cr.addIngredient(Material.CARROT);

        Bukkit.addRecipe(cr);

        ShapelessRecipe cor = new ShapelessRecipe(
                new NamespacedKey(this, "corn_recipe"),
                corn()
        );

        cor.addIngredient(2, Material.WHEAT);
        cor.addIngredient(Material.SUGAR_CANE);
        cor.addIngredient(Material.YELLOW_DYE);
        cor.addIngredient(Material.STICK);

        Bukkit.addRecipe(cor);

        ShapedRecipe ur = new ShapedRecipe(
                new NamespacedKey(this, "umbrella_recipe"),
                umbrella()
        );

        ur.shape("WWW", " S ", " S ");
        ur.setIngredient('W', Material.RED_WOOL);
        ur.setIngredient('S', Material.STICK);

        Bukkit.addRecipe(ur);

        ShapedRecipe fr = new ShapedRecipe(
                new NamespacedKey(this, "flashlight_recipe"),
                flashlight()
        );

        fr.shape(" I ", "RSG", " I ");
        fr.setIngredient('I', Material.IRON_INGOT);
        fr.setIngredient('R', Material.REDSTONE);
        fr.setIngredient('S', Material.RESIN_BRICK);
        fr.setIngredient('G', Material.GREEN_DYE);

        Bukkit.addRecipe(fr);

        ShapelessRecipe chr = new ShapelessRecipe(
                new NamespacedKey(this, "cheese_recipe"),
                cheese()
        );

        chr.addIngredient(Material.MILK_BUCKET);
        chr.addIngredient(Material.WHEAT);
        chr.addIngredient(Material.SUGAR);

        Bukkit.addRecipe(chr);

        ShapelessRecipe tr = new ShapelessRecipe(
                new NamespacedKey(this, "tomato_recipe"),
                tomato()
        );

        tr.addIngredient(Material.BEETROOT);
        tr.addIngredient(Material.RED_DYE);
        tr.addIngredient(Material.WHEAT);

        Bukkit.addRecipe(tr);
    }

    // =====================================================
    // КОМАНДЫ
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
            sender.sendMessage(
                    "§cИспользование: /itemschaos give <предмет> [игрок]"
            );
            return true;
        }

        Player target = args.length >= 3
                ? Bukkit.getPlayerExact(args[2])
                : sender instanceof Player p ? p : null;

        if (target == null) {
            sender.sendMessage(
                    "§cИгрок не найден. Укажите игрока, если команда выполняется из консоли."
            );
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
            sender.sendMessage(
                    "§cНеизвестный предмет: bag, umbrella, flashlight, cabbage, corn, cheese, tomato"
            );
            return true;
        }

        Map<Integer, ItemStack> overflow =
                target.getInventory().addItem(item);

        overflow.values().forEach(it ->
                target.getWorld().dropItemNaturally(target.getLocation(), it)
        );

        sender.sendMessage(
                "§aПредмет выдан игроку " + target.getName() + "."
        );

        return true;
    }

    // =====================================================
    // ВЗАИМОДЕЙСТВИЕ С ПРЕДМЕТАМИ
    // =====================================================

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {

        if (e.getHand() != EquipmentSlot.HAND) {
            return;
        }

        Player p = e.getPlayer();
        ItemStack item = e.getItem();

        if (item == null) {
            return;
        }

        String id = getItemId(item);

        if (id == null) {
            return;
        }

        Action a = e.getAction();

        if (id.equals("bag")
                && (a == Action.RIGHT_CLICK_AIR || a == Action.RIGHT_CLICK_BLOCK)) {

            e.setCancelled(true);
            openBag(p, item);
            return;
        }

        if (id.equals("flashlight")
                && (a == Action.LEFT_CLICK_AIR || a == Action.LEFT_CLICK_BLOCK)) {

            e.setCancelled(true);
            useFlashlight(p);
            return;
        }

        if (a == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null) {

            if (id.equals("cabbage")
                    && plantCrop(p, e.getClickedBlock(), e.getBlockFace(), "cabbage")) {

                e.setCancelled(true);
                consumeOne(p);
                return;
            }

            if (id.equals("corn")
                    && plantCrop(p, e.getClickedBlock(), e.getBlockFace(), "corn")) {

                e.setCancelled(true);
                consumeOne(p);
                return;
            }
        }

        if (id.equals("tomato")
                && (a == Action.RIGHT_CLICK_AIR || a == Action.RIGHT_CLICK_BLOCK)
                && p.isSneaking()) {

            e.setCancelled(true);

            Snowball snow = p.launchProjectile(Snowball.class);
            snow.setItem(new ItemStack(Material.RED_DYE));
            snow.setVelocity(
                    p.getLocation().getDirection().multiply(1.5)
            );

            consumeOne(p);
        }
    }

    private void consumeOne(Player p) {
        ItemStack hand = p.getInventory().getItemInMainHand();

        if (hand.getAmount() <= 1) {
            p.getInventory().setItemInMainHand(null);
        } else {
            hand.setAmount(hand.getAmount() - 1);
        }
    }

    // =====================================================
    // СУМКА
    // =====================================================

    private void openBag(Player p, ItemStack bagItem) {

        if (!getConfig().getBoolean("bag.enabled", true)) {
            return;
        }

        String id = bagItem.getItemMeta()
                .getPersistentDataContainer()
                .get(bagKey, PersistentDataType.STRING);

        if (id == null) {
            return;
        }

        BagHolder holder = new BagHolder();

        Inventory inv = Bukkit.createInventory(
                holder,
                9,
                BAG_TITLE
        );

        holder.inventory = inv;

        String path = "bags." + id;

        for (int i = 0; i < 9; i++) {
            ItemStack content = bagsData.getItemStack(path + "." + i);

            if (content != null && !isItem(content, "bag")) {
                inv.setItem(i, content);
            }
        }

        openBags.put(p.getUniqueId(), inv);
        openedBagIds.put(p.getUniqueId(), id);

        p.openInventory(inv);
    }

    private boolean isBagView(InventoryView view) {
        return view.getTopInventory().getHolder() instanceof BagHolder;
    }

    @EventHandler
    public void onBagClick(InventoryClickEvent e) {

        if (!isBagView(e.getView())) {
            return;
        }

        if (isItem(e.getCursor(), "bag")
                || isItem(e.getCurrentItem(), "bag")) {

            e.setCancelled(true);
            return;
        }

        if (e.getClick() == ClickType.NUMBER_KEY) {

            int slot = e.getHotbarButton();

            if (slot >= 0
                    && isItem(e.getWhoClicked().getInventory().getItem(slot), "bag")) {

                e.setCancelled(true);
            }
        }

        if (e.getAction() == InventoryAction.COLLECT_TO_CURSOR
                && isItem(e.getCurrentItem(), "bag")) {

            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onBagDrag(InventoryDragEvent e) {

        if (!isBagView(e.getView())) {
            return;
        }

        if (isItem(e.getOldCursor(), "bag")) {
            e.setCancelled(true);
            return;
        }

        for (int raw : e.getRawSlots()) {

            if (raw < 9
                    && isItem(e.getView().getTopInventory().getItem(raw), "bag")) {

                e.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onBagClose(InventoryCloseEvent e) {

        if (e.getPlayer() instanceof Player p
                && isBagView(e.getView())) {

            saveBag(p.getUniqueId());
        }
    }

    private void saveBag(UUID playerId) {

        Inventory inv = openBags.remove(playerId);
        String id = openedBagIds.remove(playerId);

        if (inv == null || id == null) {
            return;
        }

        String path = "bags." + id;

        for (int i = 0; i < 9; i++) {
            bagsData.set(path + "." + i, inv.getItem(i));
        }

        saveBags();
    }

    private void loadBags() {

        if (!getDataFolder().exists()) {
            getDataFolder().mkdirs();
        }

        bagsFile = new File(getDataFolder(), "bags.yml");

        bagsData = org.bukkit.configuration.file.YamlConfiguration
                .loadConfiguration(bagsFile);
    }

    private void saveBags() {

        try {
            bagsData.save(bagsFile);
        } catch (IOException ex) {
            getLogger().severe(
                    "Не удалось сохранить сумки: " + ex.getMessage()
            );
        }
    }

    // =====================================================
    // ФОНАРИК
    // =====================================================

    private void useFlashlight(Player p) {

        if (!getConfig().getBoolean("flashlight.enabled", true)) {
            return;
        }

        int range = getConfig().getInt("flashlight.range", 12);

        RayTraceResult r = p.getWorld().rayTraceBlocks(
                p.getEyeLocation(),
                p.getEyeLocation().getDirection(),
                range
        );

        if (r == null || r.getHitBlock() == null) {
            return;
        }

        Block target = r.getHitBlock().getRelative(r.getHitBlockFace());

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
    // ПОСАДКА РАСТЕНИЙ
    // =====================================================

    private boolean plantCrop(
            Player p,
            Block clicked,
            BlockFace face,
            String type
    ) {

        if (!getConfig().getBoolean(type + ".enabled", true)
                || clicked.getType() != Material.FARMLAND) {

            return false;
        }

        Block spot = clicked.getRelative(face);

        if (!spot.getType().isAir()
                || crops.containsKey(spot.getLocation())) {

            return false;
        }

        int stage = 0;

        UUID display = spawnCropDisplay(
                spot.getLocation(),
                type,
                stage
        );

        if (display == null) {
            return false;
        }

        crops.put(
                spot.getLocation(),
                new CropData(type, stage, display)
        );

        saveCrops();

        p.sendMessage(
                type.equals("cabbage")
                        ? "§aВы посадили капусту."
                        : "§aВы посадили кукурузу."
        );

        return true;
    }

    private UUID spawnCropDisplay(
            Location blockLoc,
            String type,
            int stage
    ) {

        World w = blockLoc.getWorld();

        if (w == null) {
            return null;
        }

        Location at = blockLoc.clone().add(0.5, 0.08, 0.5);

        ItemDisplay display = w.spawn(
                at,
                ItemDisplay.class,
                d -> {

                    d.setItemStack(
                            createItem(
                                    type + "_stage_" + stage,
                                    Material.PAPER,
                                    type.equals("corn")
                                            ? "Кукуруза"
                                            : "Капуста"
                            )
                    );

                    d.setItemDisplayTransform(
                            ItemDisplay.ItemDisplayTransform.GROUND
                    );

                    d.setBillboard(Display.Billboard.FIXED);
                    d.setGravity(false);
                    d.setInvulnerable(true);

                    d.getPersistentDataContainer().set(
                            cropDisplayKey,
                            PersistentDataType.STRING,
                            type + "|"
                                    + blockLoc.getBlockX() + "|"
                                    + blockLoc.getBlockY() + "|"
                                    + blockLoc.getBlockZ()
                    );

                    d.setPersistent(true);

                    float scale = type.equals("corn") ? 0.75f : 0.85f;

                    d.setTransformation(
                            new org.bukkit.util.Transformation(
                                    new Vector3f(0, 0, 0),
                                    new Quaternionf(),
                                    new Vector3f(scale, scale, scale),
                                    new Quaternionf()
                            )
                    );
                }
        );

        return display.getUniqueId();
    }

    @EventHandler(
            priority = EventPriority.HIGHEST,
            ignoreCancelled = true
    )
    public void onCropHit(EntityDamageByEntityEvent e) {

        if (!(e.getEntity() instanceof ItemDisplay d)) {
            return;
        }

        String data = d.getPersistentDataContainer().get(
                cropDisplayKey,
                PersistentDataType.STRING
        );

        if (data == null) {
            return;
        }

        e.setCancelled(true);

        if (!(e.getDamager() instanceof Player p)) {
            return;
        }

        String[] parts = data.split("\\|");

        if (parts.length != 4) {
            return;
        }

        Location loc = new Location(
                d.getWorld(),
                Integer.parseInt(parts[1]),
                Integer.parseInt(parts[2]),
                Integer.parseInt(parts[3])
        );

        CropData crop = crops.get(loc);

        if (crop == null) {
            return;
        }

        if (crop.type.equals("cabbage")) {

            if (crop.stage < 3) {
                p.sendMessage("§cКапуста ещё не созрела.");
                return;
            }

            int min = getConfig().getInt("cabbage.min-drops", 2);
            int max = getConfig().getInt("cabbage.max-drops", 3);

            drop(
                    loc,
                    cabbage(),
                    Math.max(1, min)
                            + random.nextInt(
                                    Math.max(1, max - Math.max(1, min) + 1)
                            )
            );

        } else {

            int amount = Math.max(1, 3 - crop.stage);

            drop(loc, corn(), amount);
        }

        removeCrop(loc);
    }

    private void drop(Location loc, ItemStack item, int amount) {

        loc.getWorld().dropItemNaturally(
                loc.clone().add(0.5, 0.3, 0.5),
                stack(item, amount)
        );
    }

    private void removeCrop(Location loc) {

        CropData data = crops.remove(loc);

        if (data != null && data.displayId != null) {

            Entity entity = Bukkit.getEntity(data.displayId);

            if (entity != null) {
                entity.remove();
            }
        }

        saveCrops();
    }

    // =====================================================
    // РОСТ РАСТЕНИЙ
    // =====================================================

    private void startCropGrowth() {

        new BukkitRunnable() {

            @Override
            public void run() {
                growCrops();
            }

        }.runTaskTimer(this, 20L, 20L);
    }

    private void growCrops() {

        for (Location loc : new HashSet<>(crops.keySet())) {

            if (loc.getWorld() == null
                    || !loc.getWorld().isChunkLoaded(
                            loc.getBlockX() >> 4,
                            loc.getBlockZ() >> 4
                    )) {

                continue;
            }

            CropData c = crops.get(loc);

            if (c == null) {
                continue;
            }

            int max = c.type.equals("corn") ? 2 : 3;

            int intervalMin = c.type.equals("corn")
                    ? getConfig().getInt("corn.growth-min-seconds", 120)
                    : getConfig().getInt("cabbage.growth-min-seconds", 90);

            int intervalMax = c.type.equals("corn")
                    ? getConfig().getInt("corn.growth-max-seconds", 180)
                    : getConfig().getInt("cabbage.growth-max-seconds", 150);

            String timerPath = "crop-timers."
                    + loc.getWorld().getName() + "."
                    + loc.getBlockX() + "."
                    + loc.getBlockY() + "."
                    + loc.getBlockZ();

            int timer = cropsData.getInt(
                    timerPath,
                    random.nextInt(
                            Math.max(1, intervalMax - intervalMin + 1)
                    ) + intervalMin
            );

            timer--;

            if (timer > 0) {
                cropsData.set(timerPath, timer);
                continue;
            }

            if (c.stage < max) {

                c.stage++;

                Entity old = Bukkit.getEntity(c.displayId);

                if (old != null) {
                    old.remove();
                }

                c.displayId = spawnCropDisplay(
                        loc,
                        c.type,
                        c.stage
                );

                cropsData.set(
                        timerPath,
                        random.nextInt(
                                Math.max(1, intervalMax - intervalMin + 1)
                        ) + intervalMin
                );

                saveCrops();
            }
        }
    }

    private void loadCrops() {

        cropsFile = new File(getDataFolder(), "crops.yml");

        cropsData = org.bukkit.configuration.file.YamlConfiguration
                .loadConfiguration(cropsFile);

        if (!cropsData.isConfigurationSection("crops")) {
            return;
        }

        for (String key : cropsData
                .getConfigurationSection("crops")
                .getKeys(false)) {

            String base = "crops." + key;

            String world = cropsData.getString(base + ".world");
            World w = Bukkit.getWorld(world);

            if (w == null) {
                continue;
            }

            Location loc = new Location(
                    w,
                    cropsData.getInt(base + ".x"),
                    cropsData.getInt(base + ".y"),
                    cropsData.getInt(base + ".z")
            );

            String type = cropsData.getString(
                    base + ".type",
                    "cabbage"
            );

            int stage = cropsData.getInt(base + ".stage", 0);

            crops.put(
                    loc,
                    new CropData(type, stage, null)
            );
        }
    }

    private void restoreCropDisplays() {

        for (Map.Entry<Location, CropData> entry : crops.entrySet()) {

            Location loc = entry.getKey();
            CropData c = entry.getValue();

            if (loc.getWorld() == null
                    || !loc.getWorld().isChunkLoaded(
                            loc.getBlockX() >> 4,
                            loc.getBlockZ() >> 4
                    )) {

                continue;
            }

            UUID id = spawnCropDisplay(
                    loc,
                    c.type,
                    c.stage
            );

            c.displayId = id;
        }
    }

    private void saveCrops() {

        if (cropsData == null || cropsFile == null) {
            return;
        }

        cropsData.set("crops", null);

        int i = 0;

        for (Map.Entry<Location, CropData> en : crops.entrySet()) {

            Location l = en.getKey();
            CropData c = en.getValue();

            String p = "crops." + i++;

            cropsData.set(p + ".world", l.getWorld().getName());
            cropsData.set(p + ".x", l.getBlockX());
            cropsData.set(p + ".y", l.getBlockY());
            cropsData.set(p + ".z", l.getBlockZ());

            cropsData.set(p + ".type", c.type);
            cropsData.set(p + ".stage", c.stage);
        }

        try {
            cropsData.save(cropsFile);
        } catch (IOException ex) {
            getLogger().severe(
                    "Не удалось сохранить растения: " + ex.getMessage()
            );
        }
    }

    // =====================================================
    // ЕДА
    // =====================================================

    @EventHandler
    public void onFoodConsume(PlayerItemConsumeEvent e) {

        String id = getItemId(e.getItem());

        if (id == null) {
            return;
        }

        Player p = e.getPlayer();

        switch (id) {

            case "cabbage" -> {
                p.setFoodLevel(Math.min(20, p.getFoodLevel() + 3));
                p.setSaturation(Math.min(20, p.getSaturation() + 2));
            }

            case "corn" -> {
                p.setFoodLevel(Math.min(20, p.getFoodLevel() + 4));
                p.setSaturation(Math.min(20, p.getSaturation() + 3));
            }

            case "cheese" -> {
                p.setFoodLevel(Math.min(20, p.getFoodLevel() + 6));
                p.setSaturation(Math.min(20, p.getSaturation() + 5));
            }

            case "tomato" -> {
                p.setFoodLevel(Math.min(20, p.getFoodLevel() + 2));
                p.setSaturation(Math.min(20, p.getSaturation() + 1));
            }
        }
    }

    // =====================================================
    // ГОЛОВЫ ИГРОКОВ
    // =====================================================

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerDeath(PlayerDeathEvent e) {

        if (!getConfig().getBoolean("player-heads.enabled", true)) {
            return;
        }

        double chance = getConfig().getDouble(
                "player-heads.drop-chance",
                100
        );

        if (random.nextDouble() * 100 > chance) {
            return;
        }

        Player dead = e.getEntity();

        ItemStack head = new ItemStack(Material.PLAYER_HEAD);

        SkullMeta meta = (SkullMeta) head.getItemMeta();

        meta.setOwningPlayer(dead);
        meta.setDisplayName("Голова " + dead.getName());

        head.setItemMeta(meta);

        e.getDrops().add(head);
    }
}
