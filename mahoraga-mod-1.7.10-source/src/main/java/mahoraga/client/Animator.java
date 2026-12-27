package mahoraga.client;

import java.util.HashMap;
import java.util.Map;
import mahoraga.Attack;
import mahoraga.MahoragaConfig;
import mahoraga.State;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.MathHelper;

/**
 * Procedural poses in degrees. The model faces -Z: positive X swings a hanging limb forward,
 * negative X leans the torso forward, positive Y on the torso drives the right shoulder forward.
 */
public class Animator {
    public final Map<String, float[]> pose = new HashMap<String, float[]>();
    public float rootY;

    private float[] p(String n) {
        float[] r = pose.get(n);
        if (r == null) pose.put(n, r = new float[3]);
        return r;
    }

    private void add(String n, float x, float y, float z) {
        float[] r = p(n);
        r[0] += x;
        r[1] += y;
        r[2] += z;
    }

    private void blend(String n, float x, float y, float z, float w) {
        float[] r = p(n);
        r[0] += (x - r[0]) * w;
        r[1] += (y - r[1]) * w;
        r[2] += (z - r[2]) * w;
    }

    private static float smooth(float x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    private static float sin(float x) {
        return MathHelper.sin(x);
    }

    public void build(EntityPlayer player, ClientProxy.View v, float pt, float headDiff) {
        State s = v.s;
        float age = player.ticksExisted + pt;
        boolean critical = s.hp < MahoragaConfig.maxHp * 0.25;
        float breath = sin(age * (critical ? 0.2F : 0.09F));

        // Idle: raised shoulders, inclined torso, breathing.
        add("upper", -6 + breath * (critical ? 4 : 2), 0, 0);
        add("sR", breath * 2, 0, 7 + breath * 2);
        add("sL", breath * 2, 0, -7 - breath * 2);
        add("fR", 14, 0, 0);
        add("fL", 14, 0, 0);
        add("wingR", 0, 0, 5 + breath * 3);
        add("wingL", 0, 0, -5 - breath * 3);
        add("tail", sin(age * 0.07F) * 5, 0, 0);
        // Occasional secondary idles.
        float cycle = age % 640, w = smooth(sin((age % 160) / 160F * 3.14159F) * 2 - 0.8F);
        if (cycle < 160) add("head", 0, sin(age * 0.05F) * 35 * w, 0);
        else if (cycle < 320) { add("sR", 0, 0, 10 * w); add("sL", 0, 0, -10 * w); }
        else if (cycle < 480) { add("upper", -10 * w, 0, 0); add("head", 12 * w, 0, 0); }

        // Head leads the turn, torso follows.
        add("head", -player.rotationPitch * 0.4F, -Math.max(-60, Math.min(60, headDiff)) * 0.7F, 0);
        add("upper", 0, -Math.max(-40, Math.min(40, headDiff)) * 0.25F, 0);

        float amount = player.prevLimbSwingAmount + (player.limbSwingAmount - player.prevLimbSwingAmount) * pt;
        float swing = (player.limbSwing - player.limbSwingAmount * (1 - pt)) * 0.45F;
        amount = Math.min(1, amount);
        boolean running = player.isSprinting();
        float stride = (running ? 50 : 30) * amount, knee = (running ? 80 : 40) * amount;
        add("tR", sin(swing) * stride, 0, 0);
        add("tL", -sin(swing) * stride, 0, 0);
        add("kR", -Math.max(0, MathHelper.cos(swing)) * knee, 0, 0);
        add("kL", -Math.max(0, -MathHelper.cos(swing)) * knee, 0, 0);
        add("sR", -sin(swing) * stride * 0.8F, 0, 0);
        add("sL", sin(swing) * stride * 0.8F, 0, 0);
        add("upper", running ? -18 * amount : 0, sin(swing) * 6 * amount, 0);
        rootY += Math.abs(MathHelper.cos(swing)) * 0.12F * amount;
        if (running) {
            add("fR", 45 * amount, 0, 0);
            add("fL", 45 * amount, 0, 0);
            add("wingR", 0, -35 * amount, 0);
            add("wingL", 0, 35 * amount, 0);
            add("wheel", sin(age * 3) * 2, 0, 0);
        }

        if (v.airTicks > 2) {
            float a = Math.min(1, v.airTicks / 6F);
            blend("tR", 35, 0, 0, a);
            blend("kR", -55, 0, 0, a);
            blend("tL", -10, 0, 0, a);
            blend("kL", -30, 0, 0, a);
            add("sR", 0, 0, 25 * a);
            add("sL", 0, 0, -25 * a);
        }
        if (v.landTicks > 0) {
            float l = sin(v.landTicks / 10F * 3.14159F);
            add("tR", 45 * l, 0, 0);
            add("tL", 45 * l, 0, 0);
            add("kR", -80 * l, 0, 0);
            add("kL", -80 * l, 0, 0);
            add("upper", -22 * l, 0, 0);
            rootY -= 0.55F * l;
        }
        if (s.block) {
            blend("sR", 70, 0, -30, 1);
            blend("sL", 70, 0, 30, 1);
            blend("fR", 85, 0, -20, 1);
            blend("fL", 85, 0, 20, 1);
            add("head", -12, 0, 0);
        }

        p("wheel")[1] += (age * (critical ? 1.5F : 0.3F)) % 360;
        if (s.current() != null) attack(s.current(), s.attackTicks + pt);
        if (s.phase == State.SUMMON) summon(s.phaseTicks + pt);
        if (s.phase == State.DESUMMON) {
            float t = s.phaseTicks + pt, k = smooth(t / 20F);
            blend("head", -40, 0, 0, k);
            blend("upper", -20, 0, 0, k);
            p("wheel")[1] += 360 * smooth(t / 40F);
            if (s.dying) {
                blend("tR", 70, 0, 0, k);
                blend("kR", -100, 0, 0, k);
                blend("kL", -90, 0, 0, k);
                rootY -= 1.1F * k;
            }
        }
    }

    private void summon(float t) {
        if (t < 180) {
            float up = 1 - smooth((t - 110) / 30F);
            blend("sR", 175, 0, 12, up);
            blend("sL", 175, 0, -12, up);
            float bowed = 1 - smooth((t - 140) / 35F);
            add("upper", -30 * bowed, 0, 0);
            add("head", -30 * bowed, 0, 0);
            float show = smooth((t - 150) / 20F);
            add("wingR", 0, 0, 25 * show);
            add("wingL", 0, 0, -25 * show);
            add("head", 20 * show, 0, 0);
            add("sR", 0, 0, 18 * show);
            add("sL", 0, 0, -18 * show);
            p("wheel")[1] += 720 * smooth((t - 150) / 30F);
        } else if (t < 228) {
            float t2 = t - 180;
            keys(t2, 20, 24, 45,
                    new Object[][] {{"sR", -55, 0, 25}, {"fR", 110, 0, 0}, {"upper", 5, -45, 0}},
                    new Object[][] {{"sR", 95, 0, 0}, {"fR", 5, 0, 0}, {"upper", -20, 40, 0}});
        }
    }

    /** Anticipation, strike, then recovery back to the base pose. */
    private void keys(float t, float wind, float hit, float total, Object[][] ready, Object[][] strike) {
        Object[][] set = t < wind ? ready : strike;
        Map<String, float[]> base = new HashMap<String, float[]>();
        for (Object[] k : strike) base.put((String) k[0], p((String) k[0]).clone());
        for (Object[] k : ready) if (!base.containsKey(k[0])) base.put((String) k[0], p((String) k[0]).clone());
        if (t < wind) {
            for (Object[] k : set) blend((String) k[0], num(k[1]), num(k[2]), num(k[3]), smooth(t / wind));
            return;
        }
        for (Object[] k : ready) blend((String) k[0], num(k[1]), num(k[2]), num(k[3]), 1);
        float go = smooth((t - wind) / Math.max(1, hit - wind));
        for (Object[] k : strike) blend((String) k[0], num(k[1]), num(k[2]), num(k[3]), go);
        float back = smooth((t - hit - 3) / Math.max(1, total - hit - 3));
        for (Map.Entry<String, float[]> e : base.entrySet())
            blend(e.getKey(), e.getValue()[0], e.getValue()[1], e.getValue()[2], back);
    }

    private static float num(Object o) {
        return ((Number) o).floatValue();
    }

    private void attack(Attack a, float t) {
        float h = a.hit, w = h * 0.7F, n = a.total;
        switch (a) {
            case PUNCH:
                keys(t, w, h, n, new Object[][] {{"sR", -30, 0, 15}, {"fR", 100, 0, 0}, {"upper", -6, -25, 0}},
                        new Object[][] {{"sR", 90, 0, 0}, {"fR", 0, 0, 0}, {"upper", -12, 28, 0}});
                break;
            case HEAVY:
                keys(t, w, h, n, new Object[][] {{"sR", -80, 0, 35}, {"fR", 120, 0, 0}, {"upper", 8, -55, 0}, {"tL", 25, 0, 0}},
                        new Object[][] {{"sR", 100, 0, -10}, {"fR", 0, 0, 0}, {"upper", -30, 45, 0}, {"tL", 30, 0, 0}});
                break;
            case UPPERCUT:
                keys(t, w, h, n, new Object[][] {{"sR", -35, 0, 10}, {"fR", 80, 0, 0}, {"upper", -35, -20, 0}},
                        new Object[][] {{"sR", 160, 0, 0}, {"fR", 30, 0, 0}, {"upper", 15, 20, 0}});
                break;
            case DOUBLE:
                if (t < 9) keys(t, 4, 6, 24, new Object[][] {{"sR", -30, 0, 15}, {"fR", 100, 0, 0}, {"upper", -6, -25, 0}},
                        new Object[][] {{"sR", 90, 0, 0}, {"fR", 0, 0, 0}, {"upper", -12, 28, 0}});
                else keys(t - 9, 4, 6, 15, new Object[][] {{"sL", -30, 0, -15}, {"fL", 100, 0, 0}, {"upper", -6, 25, 0}},
                        new Object[][] {{"sL", 90, 0, 0}, {"fL", 0, 0, 0}, {"upper", -12, -28, 0}});
                break;
            case KICK:
                keys(t, w, h, n, new Object[][] {{"tR", 40, 0, 0}, {"kR", -100, 0, 0}, {"upper", 8, 0, 0}},
                        new Object[][] {{"tR", 95, 0, 0}, {"kR", 0, 0, 0}, {"upper", 18, 0, 0}});
                break;
            case SWEEP:
                keys(t, w, h, n, new Object[][] {{"tR", -10, 0, 45}, {"lower", 0, -90, 0}, {"upper", -15, 0, 0}},
                        new Object[][] {{"tR", 40, 0, 65}, {"lower", 0, 260, 0}, {"upper", -15, 0, 0}});
                break;
            case CHARGE:
                keys(t, w, h, n, new Object[][] {{"upper", -25, -20, 0}},
                        new Object[][] {{"upper", -48, 35, 0}, {"sR", 45, 0, -15}, {"fR", 100, 0, 0}, {"sL", -40, 0, -10}});
                break;
            case SLAM:
                keys(t, w, h, n, new Object[][] {{"sR", 175, 0, -10}, {"sL", 175, 0, 10}, {"upper", 20, 0, 0}},
                        new Object[][] {{"sR", 45, 0, -10}, {"sL", 45, 0, 10}, {"upper", -60, 0, 0},
                                {"tR", 55, 0, 0}, {"kR", -85, 0, 0}, {"kL", -60, 0, 0}});
                break;
            case GRAB:
                keys(t, w, h, n, new Object[][] {{"sR", 60, 0, 40}, {"sL", 60, 0, -40}},
                        new Object[][] {{"sR", 150, 0, -15}, {"sL", 150, 0, 15}, {"upper", 15, 0, 0}});
                break;
            case THROW:
                keys(t, w, h, n, new Object[][] {{"sL", -100, 0, -30}, {"fL", 70, 0, 0}, {"upper", 10, 45, 0}},
                        new Object[][] {{"sL", 110, 0, 0}, {"fL", 0, 0, 0}, {"upper", -25, -40, 0}});
                break;
            case COUNTER:
                keys(t, 4, 6, n, new Object[][] {{"sL", 70, 0, 25}},
                        new Object[][] {{"sL", 95, 0, 25}, {"fL", 90, 0, 0}, {"sR", -40, 0, 20}, {"fR", 100, 0, 0}});
                break;
            case SLASH_H:
                keys(t, w, h, n, new Object[][] {{"sR", 70, 0, 80}, {"upper", 0, -50, 0}},
                        new Object[][] {{"sR", 80, 0, -50}, {"upper", -8, 55, 0}});
                break;
            case SLASH_V:
                keys(t, w, h, n, new Object[][] {{"sR", 185, 0, 0}, {"fR", 35, 0, 0}, {"upper", 18, -10, 0}},
                        new Object[][] {{"sR", 25, 0, 0}, {"fR", 0, 0, 0}, {"upper", -40, 10, 0}});
                break;
            case THRUST:
                keys(t, w, h, n, new Object[][] {{"sR", -20, 0, 10}, {"fR", 110, 0, 0}, {"upper", 0, -40, 0}},
                        new Object[][] {{"sR", 95, 0, -5}, {"fR", -5, 0, 0}, {"upper", -20, 35, 0}, {"tR", 35, 0, 0}});
                break;
            case COMBO:
                if (t < 12) keys(t, 4, 6, 40, new Object[][] {{"sR", 70, 0, 80}, {"upper", 0, -50, 0}},
                        new Object[][] {{"sR", 80, 0, -50}, {"upper", -8, 55, 0}});
                else if (t < 24) keys(t - 12, 4, 6, 28, new Object[][] {{"sR", 80, 0, -50}, {"upper", -8, 55, 0}},
                        new Object[][] {{"sR", 70, 0, 80}, {"upper", -8, -55, 0}});
                else keys(t - 24, 4, 6, 16, new Object[][] {{"sR", 185, 0, 0}, {"upper", 18, 0, 0}},
                        new Object[][] {{"sR", 25, 0, 0}, {"upper", -40, 0, 0}});
                break;
            case WORLD:
                keys(t, 18, h, n, new Object[][] {{"sR", -20, 0, 95}, {"fR", 45, 0, 0}, {"upper", -5, -60, 0}, {"head", -15, 45, 0}},
                        new Object[][] {{"sR", 95, 0, -40}, {"fR", 0, 0, 0}, {"upper", -12, 55, 0}, {"head", 0, -40, 0}});
                p("wheel")[1] += 90 * smooth(t / 20F);
                break;
            case HURT:
                float k = sin(Math.min(1, t / n) * 3.14159F);
                add("upper", 28 * k, 0, 0);
                add("sR", -35 * k, 0, 35 * k);
                add("sL", -35 * k, 0, -35 * k);
                add("tR", 30 * k, 0, 0);
                add("kR", -55 * k, 0, 0);
                add("kL", -40 * k, 0, 0);
                rootY -= 0.4F * k;
                break;
            default:
        }
    }
}
