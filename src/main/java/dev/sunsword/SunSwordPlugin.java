package dev.sunsword;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class SunSwordPlugin extends JavaPlugin implements Listener {

    private static final Color SUN_GOLD = Color.fromRGB(255, 178, 31);
    private static final Color SUN_ORANGE = Color.fromRGB(240, 100, 20);
    private static final Color SUN_WHITE = Color.fromRGB(255, 244, 200);

    private NamespacedKey swordKey;
    private final Map<String, Map<UUID, Long>> cooldowns = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        swordKey = new NamespacedKey(this, "sun_sword");
        getServer().getPluginManager().registerEvents(this, this);

        // Passive: fire resistance while the sword is in the main hand.
        // (The +5 hearts is an attribute on the item itself, so vanilla handles it.)
        new BukkitRunnable() {
            @Override public void run() {
                if (!getConfig().getBoolean("passive.fire-resistance", true)) return;
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (isSword(p.getInventory().getItemInMainHand())) {
                        p.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 60, 0, true, false, true));
                    }
                }
            }
        }.runTaskTimer(this, 20L, 10L);
    }

    // ------------------------------------------------------------------ item

    public ItemStack createSword() {
        ItemStack item = new ItemStack(Material.NETHERITE_SWORD);
        ItemMeta meta = item.getItemMeta();
        meta.setItemModel(new NamespacedKey("sunblade", "sun_sword"));
        meta.displayName(Component.text("Sun Sword", TextColor.color(0xFFB21F))
                .decoration(TextDecoration.ITALIC, false).decorate(TextDecoration.BOLD));
        meta.lore(List.of(
                line("Passive: Fire Resistance, +5 Hearts", NamedTextColor.GOLD),
                line("Right-click: Solar Slash (15 blocks)", NamedTextColor.YELLOW),
                line("Sneak + Right-click: Flare Shockwave (8 blocks)", NamedTextColor.YELLOW),
                line("Swap Hands [F]: Sun Beam", NamedTextColor.RED)));
        meta.getPersistentDataContainer().set(swordKey, PersistentDataType.BYTE, (byte) 1);
        meta.setUnbreakable(true);

        // Adding any attribute modifier drops the defaults, so re-add netherite sword stats.
        meta.addAttributeModifier(Attribute.ATTACK_DAMAGE, new AttributeModifier(
                NamespacedKey.minecraft("base_attack_damage"), 7.0,
                AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        meta.addAttributeModifier(Attribute.ATTACK_SPEED, new AttributeModifier(
                NamespacedKey.minecraft("base_attack_speed"), -2.4,
                AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        meta.addAttributeModifier(Attribute.MAX_HEALTH, new AttributeModifier(
                new NamespacedKey(this, "sun_health"), getConfig().getDouble("passive.bonus-health", 10.0),
                AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        item.setItemMeta(meta);
        return item;
    }

    private static Component line(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    private boolean isSword(ItemStack item) {
        if (item == null || item.getType() != Material.NETHERITE_SWORD || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(swordKey, PersistentDataType.BYTE);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        Player target;
        if (args.length > 0) {
            target = Bukkit.getPlayerExact(args[0]);
            if (target == null) { sender.sendMessage(Component.text("Player not found.", NamedTextColor.RED)); return true; }
        } else if (sender instanceof Player p) {
            target = p;
        } else {
            sender.sendMessage("Usage: /sunsword <player>");
            return true;
        }
        target.getInventory().addItem(createSword());
        sender.sendMessage(Component.text("Gave the Sun Sword to " + target.getName() + ".", NamedTextColor.GOLD));
        return true;
    }

    // ------------------------------------------------------------------ input

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        if (!isSword(p.getInventory().getItemInMainHand())) return;

        if (p.isSneaking()) {
            if (tryCooldown(p, "shockwave", "Flare Shockwave")) shockwave(p);
        } else {
            if (tryCooldown(p, "slash", "Solar Slash")) slash(p);
        }
    }

    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        if (!isSword(p.getInventory().getItemInMainHand())) return;
        e.setCancelled(true);
        if (tryCooldown(p, "ultimate", "Sun Beam")) sunBeam(p);
    }

    private boolean tryCooldown(Player p, String ability, String name) {
        Map<UUID, Long> map = cooldowns.computeIfAbsent(ability, k -> new HashMap<>());
        long now = System.currentTimeMillis();
        long readyAt = map.getOrDefault(p.getUniqueId(), 0L);
        if (now < readyAt) {
            double left = (readyAt - now) / 1000.0;
            p.sendActionBar(Component.text(name + " ready in " + String.format("%.1f", left) + "s", NamedTextColor.GRAY));
            return false;
        }
        long cd = (long) (getConfig().getDouble(ability + ".cooldown-seconds") * 1000);
        map.put(p.getUniqueId(), now + cd);
        return true;
    }

    private void hit(LivingEntity target, Player attacker, double damage, int fireTicks) {
        target.setNoDamageTicks(0);
        target.damage(damage, attacker);
        if (fireTicks > 0) target.setFireTicks(Math.max(target.getFireTicks(), fireTicks));
    }

    // ------------------------------------------------------------------ primary: solar slash

    private void slash(Player p) {
        FileConfiguration c = getConfig();
        double range = c.getDouble("slash.range", 15);
        double damage = c.getDouble("slash.damage", 8);
        int fire = c.getInt("slash.fire-ticks", 60);

        Location start = p.getEyeLocation().subtract(0, 0.3, 0);
        Vector dir = start.getDirection().normalize();
        Vector right = dir.clone().crossProduct(new Vector(0, 1, 0));
        if (right.lengthSquared() < 1e-6) right = new Vector(1, 0, 0);
        right.normalize();
        // tilt the crescent a little so it looks like a diagonal swing
        Vector up = right.clone().crossProduct(dir).normalize();
        Vector arcAxis = right.clone().multiply(0.9).add(up.clone().multiply(0.45)).normalize();
        final Vector fRight = arcAxis;

        World w = p.getWorld();
        w.playSound(start, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1f, 0.7f);
        w.playSound(start, Sound.ITEM_FIRECHARGE_USE, 0.8f, 1.4f);

        final double step = 1.5;
        Set<UUID> already = new HashSet<>();
        new BukkitRunnable() {
            double travelled = 0;
            @Override public void run() {
                travelled += step;
                Location center = start.clone().add(dir.clone().multiply(travelled));
                if (travelled > range || center.getBlock().isSolid()) {
                    w.spawnParticle(Particle.LAVA, center, 4, 0.3, 0.3, 0.3, 0);
                    cancel();
                    return;
                }
                // crescent of particles
                for (double t = -1.6; t <= 1.6; t += 0.2) {
                    double bend = 0.45 * (1 - (t * t) / 2.6);
                    Location pt = center.clone().add(fRight.clone().multiply(t)).add(dir.clone().multiply(bend));
                    w.spawnParticle(Particle.DUST, pt, 1, 0, 0, 0, 0,
                            new Particle.DustOptions(Math.abs(t) < 0.8 ? SUN_WHITE : SUN_GOLD, 1.3f));
                    if (Math.abs(t) > 0.9) w.spawnParticle(Particle.FLAME, pt, 1, 0, 0, 0, 0.005);
                }
                for (Entity ent : w.getNearbyEntities(center, 1.8, 1.4, 1.8)) {
                    if (ent instanceof LivingEntity le && !ent.equals(p) && already.add(ent.getUniqueId())) {
                        hit(le, p, damage, fire);
                        w.spawnParticle(Particle.FLAME, le.getLocation().add(0, 1, 0), 12, 0.3, 0.5, 0.3, 0.03);
                    }
                }
            }
        }.runTaskTimer(this, 0L, 1L);
    }

    // ------------------------------------------------------------------ shockwave of fire

    private void shockwave(Player p) {
        FileConfiguration c = getConfig();
        double radius = c.getDouble("shockwave.radius", 8);
        double damage = c.getDouble("shockwave.damage", 6);
        int fire = c.getInt("shockwave.fire-ticks", 100);
        double kb = c.getDouble("shockwave.knockback", 1.1);

        Location origin = p.getLocation().add(0, 0.2, 0);
        World w = origin.getWorld();
        w.playSound(origin, Sound.ENTITY_BLAZE_SHOOT, 1.2f, 0.6f);
        w.playSound(origin, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.3f);
        w.spawnParticle(Particle.EXPLOSION, origin, 1);

        Set<UUID> already = new HashSet<>();
        new BukkitRunnable() {
            double r = 0;
            @Override public void run() {
                r += 1.0;
                if (r > radius) { cancel(); return; }
                int points = (int) (r * 14);
                for (int i = 0; i < points; i++) {
                    double a = 2 * Math.PI * i / points;
                    Location pt = origin.clone().add(Math.cos(a) * r, 0, Math.sin(a) * r);
                    w.spawnParticle(Particle.FLAME, pt, 1, 0.05, 0.15, 0.05, 0.02);
                    if (i % 3 == 0) w.spawnParticle(Particle.DUST, pt.add(0, 0.4, 0), 1, 0, 0, 0, 0,
                            new Particle.DustOptions(SUN_ORANGE, 1.5f));
                }
                if (r % 2 == 0) w.spawnParticle(Particle.LAVA, origin, 6, r / 2, 0.1, r / 2, 0);

                for (Entity ent : w.getNearbyEntities(origin, r, 3, r)) {
                    if (!(ent instanceof LivingEntity le) || ent.equals(p)) continue;
                    Vector off = ent.getLocation().toVector().subtract(origin.toVector()).setY(0);
                    double dist = off.length();
                    if (dist > r || dist < r - 1.5 || !already.add(ent.getUniqueId())) continue;
                    hit(le, p, damage, fire);
                    Vector push = (dist < 0.01 ? p.getLocation().getDirection().setY(0) : off).normalize().multiply(kb).setY(0.45);
                    le.setVelocity(push);
                }
            }
        }.runTaskTimer(this, 0L, 1L);
    }

    // ------------------------------------------------------------------ ultimate: sun beam

    /** Raw magic damage so that a player in 4x Protection IV (64% reduction) takes {@code wanted}. */
    private static double rawFor(double wanted) {
        return wanted / (1.0 - 0.64);
    }

    private void sunBeam(Player p) {
        FileConfiguration c = getConfig();
        double range = c.getDouble("ultimate.range", 60);
        double radius = c.getDouble("ultimate.radius", 3.5);
        int warning = c.getInt("ultimate.warning-ticks", 30);
        double damage = rawFor(c.getDouble("ultimate.damage-vs-maxed-armor", 16.0));
        int fire = c.getInt("ultimate.fire-ticks", 200);

        World w = p.getWorld();
        Location eye = p.getEyeLocation();
        RayTraceResult ray = w.rayTraceBlocks(eye, eye.getDirection(), range);
        Location target = ray != null ? ray.getHitPosition().toLocation(w)
                : eye.clone().add(eye.getDirection().multiply(range));
        // drop to the ground under the aim point
        Location ground = target.clone();
        for (int i = 0; i < 40 && !ground.clone().subtract(0, 0.1, 0).getBlock().isSolid() && ground.getY() > w.getMinHeight(); i++) {
            ground.subtract(0, 1, 0);
        }
        final Location impact = ground;

        p.sendActionBar(Component.text("☀ Sun Beam incoming...", TextColor.color(0xFFB21F)));
        w.playSound(impact, Sound.BLOCK_BEACON_ACTIVATE, 2f, 0.6f);
        w.playSound(p.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 1f, 1.5f);

        new BukkitRunnable() {
            int tick = 0;
            @Override public void run() {
                if (tick < warning) {
                    // telegraph: shrinking golden ring + thin guide beam
                    double r = radius * (1 - (double) tick / warning) + 0.5;
                    ring(w, impact, radius, new Particle.DustOptions(SUN_GOLD, 1.2f), 40);
                    ring(w, impact, r, new Particle.DustOptions(SUN_WHITE, 1.0f), 24);
                    for (double y = 0; y < 30; y += 1.5) {
                        w.spawnParticle(Particle.END_ROD, impact.clone().add(0, y, 0), 1, 0.05, 0, 0.05, 0);
                    }
                } else if (tick == warning) {
                    strike(p, w, impact, radius, damage, fire);
                } else if (tick < warning + 20) {
                    column(w, impact, radius * 0.7, 2);   // lingering beam, visuals only
                } else {
                    cancel();
                    return;
                }
                tick++;
            }
        }.runTaskTimer(this, 0L, 1L);
    }

    private void strike(Player p, World w, Location impact, double radius, double damage, int fire) {
        w.playSound(impact, Sound.ENTITY_GENERIC_EXPLODE, 3f, 0.6f);
        w.playSound(impact, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 2f, 1.6f);
        w.spawnParticle(Particle.EXPLOSION_EMITTER, impact, 1);
        w.spawnParticle(Particle.LAVA, impact, 40, radius / 2, 0.2, radius / 2, 0);
        column(w, impact, radius, 6);

        DamageSource source = DamageSource.builder(DamageType.INDIRECT_MAGIC)
                .withCausingEntity(p).withDirectEntity(p).build();
        for (Entity ent : w.getNearbyEntities(impact.clone().add(0, 15, 0), radius, 17, radius)) {
            if (!(ent instanceof LivingEntity le) || ent.equals(p)) continue;
            Vector off = ent.getLocation().toVector().subtract(impact.toVector()).setY(0);
            if (off.length() > radius) continue;
            le.setNoDamageTicks(0);
            le.damage(damage, source);
            le.setFireTicks(Math.max(le.getFireTicks(), fire));
        }
    }

    private void column(World w, Location base, double radius, int density) {
        for (double y = 0; y < 30; y += 0.8) {
            for (int i = 0; i < density; i++) {
                double a = Math.random() * Math.PI * 2;
                double r = Math.random() * radius;
                Location pt = base.clone().add(Math.cos(a) * r, y, Math.sin(a) * r);
                w.spawnParticle(Particle.DUST, pt, 1, 0, 0, 0, 0,
                        new Particle.DustOptions(r < radius * 0.4 ? SUN_WHITE : SUN_GOLD, 2.0f));
            }
            if (y < 4) w.spawnParticle(Particle.FLAME, base.clone().add(0, y, 0), 3, radius / 2, 0.2, radius / 2, 0.05);
        }
    }

    private void ring(World w, Location center, double r, Particle.DustOptions dust, int points) {
        for (int i = 0; i < points; i++) {
            double a = 2 * Math.PI * i / points;
            w.spawnParticle(Particle.DUST, center.clone().add(Math.cos(a) * r, 0.15, Math.sin(a) * r), 1, 0, 0, 0, 0, dust);
        }
    }
}
