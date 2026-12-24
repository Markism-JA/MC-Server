package com.crossplaysmp.nav;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Slime;
import org.bukkit.entity.Mob;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Adds fair, telegraphed combat abilities to high-level LevelledMobs (Lv. 7-10):
 * - Lv. 7-8: 1 combat trait
 * - Lv. 9-10: 1 combat trait + 1 signature elite/apex ability
 * Works cleanly on both Java and Bedrock using standard particles and sounds.
 */
public final class MobAbilitiesListener implements Listener {
    private static final String[] COMBAT_MELEE = {
            "VAMPIRIC", "FROSTBITE", "VENOMOUS", "SCORCHING", "POUNCE", "SHADOWSTEP"
    };
    private static final String[] COMBAT_RANGED = {
            "VOLLEY", "FROSTBITE", "VENOMOUS", "SHADOWSTEP"
    };
    private static final String[] SIGNATURE_LV9 = {
            "SHOCKWAVE", "STORM_STRIKE", "ENRAGE", "GRAVITY_PULL"
    };
    private static final String[] SIGNATURE_LV10 = {
            "SHOCKWAVE", "STORM_STRIKE", "ENRAGE", "GRAVITY_PULL", "REINFORCEMENTS"
    };
    private static final Set<EntityType> EXCLUDED_BOSSES = EnumSet.of(
            EntityType.ENDER_DRAGON, EntityType.WITHER, EntityType.WARDEN, EntityType.ELDER_GUARDIAN
    );

    private final CrossplayNavPlugin plugin;
    private final NamespacedKey traitsKey;
    private final NamespacedKey enragedKey;
    private final NamespacedKey summonedKey;
    private final NamespacedKey shotCountKey;
    private final NamespacedKey lmLevelKey = new NamespacedKey("levelledmobs", "level");

    private final Map<UUID, Map<String, Long>> cooldowns = new ConcurrentHashMap<>();
    private final Set<UUID> activeApexHalo = ConcurrentHashMap.newKeySet();

    public MobAbilitiesListener(CrossplayNavPlugin plugin) {
        this.plugin = plugin;
        this.traitsKey = new NamespacedKey(plugin, "mob_traits");
        this.enragedKey = new NamespacedKey(plugin, "mob_enraged");
        this.summonedKey = new NamespacedKey(plugin, "mob_summoned");
        this.shotCountKey = new NamespacedKey(plugin, "mob_shot_count");
        startAmbientTask();
    }

    private void startAmbientTask() {
        // Periodic lightweight task for Lv. 9-10 particles and active gap-closing/signature abilities.
        new BukkitRunnable() {
            @Override
            public void run() {
                if (cooldowns.size() > 500) {
                    cooldowns.entrySet().removeIf(e -> Bukkit.getEntity(e.getKey()) == null);
                }
                activeApexHalo.removeIf(uuid -> {
                    Entity ent = Bukkit.getEntity(uuid);
                    if (!(ent instanceof LivingEntity living) || living.isDead() || !living.isValid()) {
                        return true;
                    }
                    Location loc = living.getLocation().add(0, living.getHeight() + 0.35, 0);
                    living.getWorld().spawnParticle(Particle.END_ROD, loc, 2, 0.25, 0.1, 0.25, 0.01);
                    living.getWorld().spawnParticle(Particle.WAX_ON, loc, 2, 0.3, 0.15, 0.3, 0.0);
                    return false;
                });

                long now = System.currentTimeMillis();
                for (Player player : Bukkit.getOnlinePlayers()) {
                    if (player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR) {
                        continue;
                    }
                    for (Entity nearby : player.getNearbyEntities(14, 8, 14)) {
                        if (!(nearby instanceof Mob mob) || !isEligibleHostile(mob)) {
                            continue;
                        }
                        int level = getMobLevel(mob);
                        if (level < 7) {
                            continue;
                        }
                        if (mob.getTarget() == null || !mob.getTarget().getUniqueId().equals(player.getUniqueId())) {
                            continue;
                        }
                        if (level >= 10) {
                            activeApexHalo.add(mob.getUniqueId());
                        }
                        List<String> traits = ensureTraits(mob, level);
                        double dist = mob.getLocation().distance(player.getLocation());

                        if (traits.contains("POUNCE") && dist >= 5.0 && dist <= 12.0 && ready(mob, "POUNCE", 8000, now)) {
                            triggerPounce(mob, player);
                        } else if (traits.contains("SHADOWSTEP") && dist >= 6.0 && dist <= 13.0 && ready(mob, "SHADOWSTEP", 10000, now)) {
                            triggerShadowstep(mob, player);
                        } else if (level >= 9 && traits.contains("SHOCKWAVE") && dist <= 5.5 && ready(mob, "SHOCKWAVE", 12000, now)) {
                            triggerShockwave(mob);
                        } else if (level >= 9 && traits.contains("STORM_STRIKE") && dist >= 3.0 && dist <= 13.0 && ready(mob, "STORM_STRIKE", 14000, now)) {
                            triggerStormStrike(mob, player);
                        } else if (level >= 9 && traits.contains("GRAVITY_PULL") && dist >= 6.0 && dist <= 13.0 && ready(mob, "GRAVITY_PULL", 12000, now)) {
                            triggerGravityPull(mob, player);
                        }
                    }
                }
            }
        }.runTaskTimer(plugin, 40L, 25L);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMobHitPlayer(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) {
            return;
        }
        if (victim.getGameMode() == GameMode.CREATIVE || victim.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        LivingEntity attacker = resolveAttacker(event.getDamager());
        if (attacker == null || !isEligibleHostile(attacker)) {
            return;
        }

        int level = getMobLevel(attacker);
        if (level < 7) {
            return;
        }
        if (level >= 10) {
            activeApexHalo.add(attacker.getUniqueId());
        }

        List<String> traits = ensureTraits(attacker, level);
        World w = victim.getWorld();

        if (traits.contains("VAMPIRIC") && !attacker.isDead()) {
            double heal = Math.min(3.5, Math.max(1.0, event.getFinalDamage() * 0.25));
            double maxHp = attacker.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH) != null
                    ? attacker.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue()
                    : attacker.getHealth();
            attacker.setHealth(Math.min(maxHp, attacker.getHealth() + heal));
            w.spawnParticle(Particle.DAMAGE_INDICATOR, attacker.getLocation().add(0, 1.2, 0), 4, 0.3, 0.3, 0.3, 0.02);
        }
        if (traits.contains("FROSTBITE")) {
            victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 1, false, true, true));
            w.spawnParticle(Particle.SNOWFLAKE, victim.getLocation().add(0, 1.0, 0), 10, 0.35, 0.45, 0.35, 0.02);
        }
        if (traits.contains("VENOMOUS")) {
            victim.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 80, 0, false, true, true));
            w.spawnParticle(Particle.ITEM_SLIME, victim.getLocation().add(0, 1.0, 0), 8, 0.35, 0.4, 0.35, 0.02);
        }
        if (traits.contains("SCORCHING")) {
            victim.setFireTicks(Math.max(victim.getFireTicks(), 60));
            w.spawnParticle(Particle.FLAME, victim.getLocation().add(0, 1.0, 0), 10, 0.3, 0.45, 0.3, 0.04);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMobDamaged(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof LivingEntity mob) || !isEligibleHostile(mob)) {
            return;
        }
        int level = getMobLevel(mob);
        if (level < 9) {
            return;
        }
        if (level >= 10) {
            activeApexHalo.add(mob.getUniqueId());
        }

        double maxHp = mob.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH) != null
                ? mob.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue()
                : 20.0;
        double remaining = mob.getHealth() - event.getFinalDamage();
        if (remaining <= 0) {
            return;
        }
        double ratio = remaining / maxHp;

        List<String> traits = ensureTraits(mob, level);
        PersistentDataContainer pdc = mob.getPersistentDataContainer();

        if (ratio <= 0.35 && traits.contains("ENRAGE") && !pdc.has(enragedKey, PersistentDataType.BYTE)) {
            pdc.set(enragedKey, PersistentDataType.BYTE, (byte) 1);
            mob.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 160, 0, false, true, true));
            mob.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 160, 0, false, true, true));
            mob.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 160, 0, false, false, false));
            World w = mob.getWorld();
            w.playSound(mob.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.7f, 1.35f);
            w.spawnParticle(Particle.FLAME, mob.getLocation().add(0, 1.0, 0), 22, 0.6, 0.6, 0.6, 0.06);
            notifyNearbyPlayers(mob.getLocation(), 14,
                    Component.text("!", NamedTextColor.GOLD, TextDecoration.BOLD)
                            .append(Component.text(" An elite mob is enraged!", NamedTextColor.YELLOW)));
        }

        if (level >= 10 && ratio <= 0.50 && traits.contains("REINFORCEMENTS") && !pdc.has(summonedKey, PersistentDataType.BYTE)) {
            pdc.set(summonedKey, PersistentDataType.BYTE, (byte) 1);
            World w = mob.getWorld();
            w.playSound(mob.getLocation(), Sound.ENTITY_EVOKER_PREPARE_SUMMON, 0.9f, 1.1f);
            w.spawnParticle(Particle.LARGE_SMOKE, mob.getLocation().add(0, 0.6, 0), 20, 1.0, 0.4, 1.0, 0.03);
            for (int i = 0; i < 2; i++) {
                double angle = i * Math.PI + ThreadLocalRandom.current().nextDouble(0.8);
                Location spawnLoc = mob.getLocation().clone().add(Math.cos(angle) * 2.0, 0.1, Math.sin(angle) * 2.0);
                EntityType helperType = switch (mob.getType()) {
                    case SKELETON, STRAY, BOGGED, WITHER_SKELETON -> EntityType.SKELETON;
                    case SPIDER, CAVE_SPIDER -> EntityType.CAVE_SPIDER;
                    default -> EntityType.ZOMBIE;
                };
                Entity spawned = w.spawnEntity(spawnLoc, helperType);
                if (spawned instanceof LivingEntity helper) {
                    // Tag helpers so they stay weak minions and don't recursively summon.
                    helper.getPersistentDataContainer().set(summonedKey, PersistentDataType.BYTE, (byte) 1);
                    helper.getPersistentDataContainer().set(traitsKey, PersistentDataType.STRING, "MINION");
                }
            }
            notifyNearbyPlayers(mob.getLocation(), 14,
                    Component.text("!", NamedTextColor.GOLD, TextDecoration.BOLD)
                            .append(Component.text(" An apex mob summoned reinforcements!", NamedTextColor.GOLD)));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMobShootBow(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof LivingEntity shooter) || !isEligibleHostile(shooter)) {
            return;
        }
        int level = getMobLevel(shooter);
        if (level < 7) {
            return;
        }
        List<String> traits = ensureTraits(shooter, level);
        if (!traits.contains("VOLLEY") || !(event.getProjectile() instanceof Arrow baseArrow)) {
            return;
        }
        PersistentDataContainer pdc = shooter.getPersistentDataContainer();
        int count = pdc.getOrDefault(shotCountKey, PersistentDataType.INTEGER, 0) + 1;
        pdc.set(shotCountKey, PersistentDataType.INTEGER, count);
        if (count % 3 != 0) {
            return;
        }

        Vector vel = baseArrow.getVelocity();
        double speed = vel.length();
        if (speed <= 0.1) {
            return;
        }
        shooter.getWorld().playSound(shooter.getLocation(), Sound.ENTITY_ARROW_SHOOT, 0.9f, 1.25f);
        double[] angles = {-0.14, 0.14};
        for (double rad : angles) {
            Arrow extra = shooter.getWorld().spawnArrow(
                    baseArrow.getLocation(),
                    vel.clone().rotateAroundY(rad),
                    (float) speed,
                    1.5f
            );
            extra.setShooter(shooter);
            extra.setDamage(baseArrow.getDamage() * 0.7);
            extra.setPickupStatus(Arrow.PickupStatus.DISALLOWED);
        }
    }

    @EventHandler
    public void onEntityDeath(EntityDeathEvent event) {
        UUID id = event.getEntity().getUniqueId();
        cooldowns.remove(id);
        activeApexHalo.remove(id);
    }

    private void triggerPounce(Mob mob, Player target) {
        Vector dir = target.getLocation().toVector().subtract(mob.getLocation().toVector());
        dir.setY(0);
        if (dir.lengthSquared() < 0.01) {
            return;
        }
        dir.normalize().multiply(0.95).setY(0.42);
        mob.setVelocity(dir);
        mob.getWorld().playSound(mob.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.7f, 1.3f);
        mob.getWorld().spawnParticle(Particle.CLOUD, mob.getLocation().add(0, 0.3, 0), 8, 0.3, 0.15, 0.3, 0.04);
    }

    private void triggerShadowstep(Mob mob, Player target) {
        Location back = target.getLocation().clone().add(target.getLocation().getDirection().normalize().multiply(-2.2));
        back.setY(target.getLocation().getY());
        if (!back.getBlock().getType().isAir() || !back.clone().add(0, 1, 0).getBlock().getType().isAir()) {
            return;
        }
        World w = mob.getWorld();
        w.spawnParticle(Particle.PORTAL, mob.getLocation().add(0, 1, 0), 14, 0.3, 0.5, 0.3, 0.2);
        w.playSound(mob.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.7f, 1.1f);
        mob.teleport(back);
        w.spawnParticle(Particle.PORTAL, back.clone().add(0, 1, 0), 14, 0.3, 0.5, 0.3, 0.2);
    }

    private void triggerShockwave(Mob mob) {
        Location origin = mob.getLocation().clone();
        World w = mob.getWorld();
        w.playSound(origin, Sound.BLOCK_BEACON_DEACTIVATE, 0.8f, 0.7f);
        spawnRing(w, origin.clone().add(0, 0.25, 0), 4.5, Particle.CRIT, 24);

        // 1.2s telegraph before burst so players can jump back or raise a shield.
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (mob.isDead() || !mob.isValid()) {
                return;
            }
            Location burst = mob.getLocation();
            w.playSound(burst, Sound.ENTITY_GENERIC_EXPLODE, 0.7f, 1.4f);
            spawnRing(w, burst.clone().add(0, 0.3, 0), 4.8, Particle.EXPLOSION, 10);
            for (Entity ent : w.getNearbyEntities(burst, 4.8, 3.0, 4.8)) {
                if (ent instanceof Player p && p.getGameMode() != GameMode.CREATIVE && p.getGameMode() != GameMode.SPECTATOR) {
                    Vector push = p.getLocation().toVector().subtract(burst.toVector());
                    push.setY(0);
                    if (push.lengthSquared() < 0.01) {
                        push = new Vector(1, 0, 0);
                    }
                    p.setVelocity(push.normalize().multiply(0.95).setY(0.42));
                    p.damage(Math.min(5.0, p.isBlocking() ? 1.5 : 4.0), mob);
                }
            }
        }, 24L);
    }

    private void triggerStormStrike(Mob mob, Player target) {
        Location strikeLoc = target.getLocation().clone();
        World w = mob.getWorld();
        w.playSound(strikeLoc, Sound.BLOCK_NOTE_BLOCK_CHIME, 0.9f, 0.5f);
        spawnRing(w, strikeLoc.clone().add(0, 0.15, 0), 2.2, Particle.WAX_ON, 16);

        // 1.5s telegraph on the marked tile so players can step aside.
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (mob.isDead() || !mob.isValid()) {
                return;
            }
            w.strikeLightningEffect(strikeLoc);
            for (Entity ent : w.getNearbyEntities(strikeLoc, 2.4, 3.0, 2.4)) {
                if (ent instanceof Player p && p.getGameMode() != GameMode.CREATIVE && p.getGameMode() != GameMode.SPECTATOR) {
                    p.damage(5.0, mob);
                    p.setFireTicks(Math.max(p.getFireTicks(), 40));
                }
            }
        }, 30L);
    }

    private void triggerGravityPull(Mob mob, Player target) {
        World w = mob.getWorld();
        w.playSound(mob.getLocation(), Sound.ENTITY_ILLUSIONER_CAST_SPELL, 0.8f, 0.7f);
        spawnRing(w, target.getLocation().clone().add(0, 0.4, 0), 1.8, Particle.PORTAL, 18);

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (mob.isDead() || !mob.isValid() || !target.isOnline()) {
                return;
            }
            if (!target.getWorld().equals(mob.getWorld())) {
                return;
            }
            Vector pull = mob.getLocation().toVector().subtract(target.getLocation().toVector());
            if (pull.lengthSquared() < 1.0) {
                return;
            }
            target.setVelocity(pull.normalize().multiply(0.9).setY(0.32));
            w.spawnParticle(Particle.REVERSE_PORTAL, target.getLocation().add(0, 1.0, 0), 14, 0.4, 0.4, 0.4, 0.08);
        }, 16L);
    }

    private void spawnRing(World w, Location center, double radius, Particle particle, int points) {
        for (int i = 0; i < points; i++) {
            double angle = (2 * Math.PI * i) / points;
            w.spawnParticle(particle,
                    center.getX() + Math.cos(angle) * radius,
                    center.getY(),
                    center.getZ() + Math.sin(angle) * radius,
                    1, 0, 0, 0, 0);
        }
    }

    private void notifyNearbyPlayers(Location loc, double radius, Component msg) {
        World w = loc.getWorld();
        if (w == null) {
            return;
        }
        for (Entity ent : w.getNearbyEntities(loc, radius, radius, radius)) {
            if (ent instanceof Player p) {
                p.sendMessage(msg);
            }
        }
    }

    private boolean ready(LivingEntity mob, String key, long cdMs, long now) {
        Map<String, Long> map = cooldowns.computeIfAbsent(mob.getUniqueId(), k -> new ConcurrentHashMap<>());
        Long until = map.get(key);
        if (until != null && now < until) {
            return false;
        }
        map.put(key, now + cdMs);
        return true;
    }

    private List<String> ensureTraits(LivingEntity mob, int level) {
        PersistentDataContainer pdc = mob.getPersistentDataContainer();
        String existing = pdc.get(traitsKey, PersistentDataType.STRING);
        if (existing != null && !existing.isBlank()) {
            return Arrays.asList(existing.split(","));
        }

        List<String> chosen = new ArrayList<>();
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        boolean isRanged = mob.getType() == EntityType.SKELETON
                || mob.getType() == EntityType.STRAY
                || mob.getType() == EntityType.BOGGED
                || mob.getType() == EntityType.PILLAGER
                || mob.getType() == EntityType.BLAZE;

        if (mob.getWorld().getEnvironment() == World.Environment.NETHER && rng.nextDouble() < 0.45) {
            chosen.add("SCORCHING");
        } else if (mob.getWorld().getEnvironment() == World.Environment.THE_END && rng.nextDouble() < 0.45) {
            chosen.add("SHADOWSTEP");
        } else if (isRanged) {
            chosen.add(COMBAT_RANGED[rng.nextInt(COMBAT_RANGED.length)]);
        } else {
            chosen.add(COMBAT_MELEE[rng.nextInt(COMBAT_MELEE.length)]);
        }

        if (level >= 10) {
            chosen.add(SIGNATURE_LV10[rng.nextInt(SIGNATURE_LV10.length)]);
        } else if (level >= 9) {
            chosen.add(SIGNATURE_LV9[rng.nextInt(SIGNATURE_LV9.length)]);
        }

        pdc.set(traitsKey, PersistentDataType.STRING, String.join(",", chosen));
        return chosen;
    }

    private LivingEntity resolveAttacker(Entity damager) {
        if (damager instanceof LivingEntity living) {
            return living;
        }
        if (damager instanceof Projectile proj && proj.getShooter() instanceof LivingEntity living) {
            return living;
        }
        return null;
    }

    private boolean isEligibleHostile(LivingEntity entity) {
        if (EXCLUDED_BOSSES.contains(entity.getType())) {
            return false;
        }
        return entity instanceof Monster || entity instanceof Slime;
    }

    private int getMobLevel(LivingEntity entity) {
        PersistentDataContainer pdc = entity.getPersistentDataContainer();
        if (pdc.has(lmLevelKey, PersistentDataType.INTEGER)) {
            Integer lvl = pdc.get(lmLevelKey, PersistentDataType.INTEGER);
            if (lvl != null) return lvl;
        }
        if (pdc.has(lmLevelKey, PersistentDataType.BYTE)) {
            Byte lvl = pdc.get(lmLevelKey, PersistentDataType.BYTE);
            if (lvl != null) return lvl;
        }
        if (pdc.has(lmLevelKey, PersistentDataType.SHORT)) {
            Short lvl = pdc.get(lmLevelKey, PersistentDataType.SHORT);
            if (lvl != null) return lvl;
        }
        if (pdc.has(lmLevelKey, PersistentDataType.STRING)) {
            String raw = pdc.get(lmLevelKey, PersistentDataType.STRING);
            if (raw != null) {
                try {
                    return Integer.parseInt(raw.trim());
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return 0;
    }
}
