package mahoraga;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.HashMap;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.IEntityOwnable;
import net.minecraft.entity.boss.EntityDragonPart;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EntityDamageSource;
import net.minecraft.util.Vec3;

public class Combat {
    /** Entities already hit by the current execution of a sweeping or charging attack. */
    private static final Map<UUID, Set<Integer>> HITS = new HashMap<UUID, Set<Integer>>();
    private static final Map<UUID, Entity> GRABBED = new HashMap<UUID, Entity>();

    public static void start(EntityPlayerMP p, State s, Attack a) {
        if (s.phase != State.FORM || s.attack >= 0 || s.block || a == Attack.HURT) return;
        if (s.cooldowns[a.ordinal()] > 0) return;
        boolean swordMove = a == Attack.SLASH_H || a == Attack.SLASH_V || a == Attack.THRUST || a == Attack.COMBO;
        if (swordMove != s.sword && a != Attack.WORLD && (swordMove || a == Attack.PUNCH)) return;
        s.attack = a.ordinal();
        s.attackTicks = 0;
        s.cooldowns[a.ordinal()] = a.cooldown;
        HITS.put(p.getUniqueID(), new HashSet<Integer>());
        GRABBED.remove(p.getUniqueID());
        if (a == Attack.WORLD) p.worldObj.playSoundAtEntity(p, "mob.wither.idle", 1F, 0.5F);
        Transformation.sync(p, s);
    }

    public static void tick(EntityPlayerMP p, State s) {
        for (int i = 0; i < s.cooldowns.length; i++) if (s.cooldowns[i] > 0) s.cooldowns[i]--;
        if (s.comboTicks > 0 && --s.comboTicks == 0) s.combo = 0;
        Attack a = s.current();
        if (a == null) return;
        int t = ++s.attackTicks;
        switch (a) {
            case WORLD:
                if (t == a.hit) WorldSlash.execute(p);
                break;
            case DOUBLE:
                if (t == 6 || t == 15) strike(p, s, a, true);
                break;
            case COMBO:
                if (t == 6 || t == 18 || t == 30) strike(p, s, a, true);
                break;
            case CHARGE:
                if (t >= a.hit && t <= 24) strike(p, s, a, false);
                break;
            case GRAB:
                if (t == a.hit) grab(p);
                if (t == 20) release(p, s, a);
                break;
            case COUNTER:
            case HURT:
                break;
            default:
                if (t == a.hit) strike(p, s, a, true);
        }
        if (t >= a.total) {
            s.attack = -1;
            Transformation.sync(p, s);
        }
    }

    public static boolean valid(EntityPlayer p, Entity e) {
        if (e == p || !e.isEntityAlive()) return false;
        if (!(e instanceof EntityLivingBase || e instanceof EntityDragonPart)) return false;
        if (!MahoragaConfig.friendlyFire) {
            if (e instanceof EntityPlayer) return false;
            if (e instanceof IEntityOwnable && ((IEntityOwnable) e).getOwner() == p) return false;
        }
        return true;
    }

    @SuppressWarnings("unchecked")
    private static List<Entity> nearby(EntityPlayerMP p, double range) {
        return p.worldObj.getEntitiesWithinAABBExcludingEntity(p, p.boundingBox.expand(range, range, range));
    }

    private static boolean inCone(EntityPlayerMP p, Entity e, float range, int halfAngle) {
        double dx = e.posX - p.posX, dz = e.posZ - p.posZ;
        double dist = Math.sqrt(dx * dx + dz * dz);
        if (dist - e.width / 2 > range || e.boundingBox.minY > p.posY + 5 || e.boundingBox.maxY < p.posY - 2) return false;
        if (halfAngle >= 180 || dist < 1.2) return true;
        Vec3 look = p.getLookVec();
        double len = Math.sqrt(look.xCoord * look.xCoord + look.zCoord * look.zCoord);
        if (len < 0.001) return true;
        double dot = (dx * look.xCoord + dz * look.zCoord) / (dist * len);
        return dot >= Math.cos(Math.toRadians(halfAngle));
    }

    public static boolean hurt(EntityPlayerMP p, Entity target, float damage) {
        if (target instanceof EntityLivingBase) ((EntityLivingBase) target).hurtResistantTime = 0;
        DamageSource src = new EntityDamageSource("player", p);
        return target.attackEntityFrom(src, damage);
    }

    private static void strike(EntityPlayerMP p, State s, Attack a, boolean repeatable) {
        Set<Integer> done = HITS.get(p.getUniqueID());
        if (done == null) return;
        if (repeatable) done.clear();
        boolean any = false;
        for (Entity e : nearby(p, a.range + 2)) {
            if (!valid(p, e) || done.contains(e.getEntityId()) || !inCone(p, e, a.range, a.halfAngle)) continue;
            done.add(e.getEntityId());
            float dmg = a.damage * (s.combo >= 6 ? 1.25F : 1F);
            if (!hurt(p, e, dmg)) continue;
            any = true;
            double dx = e.posX - p.posX, dz = e.posZ - p.posZ, d = Math.max(0.1, Math.sqrt(dx * dx + dz * dz));
            double push = a == Attack.PUNCH ? 0.4 : 0.9;
            e.addVelocity(dx / d * push, a == Attack.UPPERCUT ? 1.0 : 0.25, dz / d * push);
            e.velocityChanged = true;
        }
        if (any) {
            s.combo = s.combo >= 6 ? 1 : s.combo + 1;
            s.comboTicks = 60;
            p.worldObj.playSoundAtEntity(p, "mob.zombie.metal", 1F, 0.6F);
            Transformation.sync(p, s);
        }
        if (a == Attack.SLAM) {
            p.worldObj.playSoundAtEntity(p, "random.explode", 1F, 0.8F);
            MahoragaMod.net.sendTo(Packets.Fx.shake(), p);
        }
        if (a == Attack.THROW) {
            Vec3 l = p.getLookVec();
            MahoragaMod.net.sendTo(Packets.Fx.beam(p, p.posX + l.xCoord * a.range, p.posY + 1.6 + l.yCoord * a.range,
                    p.posZ + l.zCoord * a.range, false), p);
        }
    }

    private static void grab(EntityPlayerMP p) {
        for (Entity e : nearby(p, 6)) {
            // Bosses cannot be picked up.
            if (e instanceof EntityLivingBase && valid(p, e) && e.width < 2.5F && inCone(p, e, Attack.GRAB.range, 50)) {
                GRABBED.put(p.getUniqueID(), e);
                e.mountEntity(null);
                e.addVelocity(0, 0.9, 0);
                e.velocityChanged = true;
                return;
            }
        }
    }

    private static void release(EntityPlayerMP p, State s, Attack a) {
        Entity e = GRABBED.remove(p.getUniqueID());
        if (e == null || !e.isEntityAlive()) return;
        hurt(p, e, a.damage);
        Vec3 l = p.getLookVec();
        e.addVelocity(l.xCoord * 2, 0.5, l.zCoord * 2);
        e.velocityChanged = true;
    }
}
