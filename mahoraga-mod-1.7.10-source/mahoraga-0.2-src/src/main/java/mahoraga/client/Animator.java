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
        if (s.sword && !s.block) {
            // Sword stance: blade raised in front, body side-on.
            add("sR", 42, 0, 6);
            add("fR", 48, 0, 0);
            add("sL", 25, 0, -5);
            add("fL", 45, 0, 0);
            add("upper", 0, -18, 0);
            add("head", 0, 14, 0);
        }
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
            punchPlayer(t - 180);
        }
    }

    /** The punch during the summoning. */
    private void punchPlayer(float t) {
        float wind = smooth(t / 20F), go = smooth((t - 20) / 4F), back = smooth((t - 30) / 15F);
        float w = wind * (1 - back);
        blend("sR", -55 + 150 * go, 0, 25 - 25 * go, w);
        blend("fR", 110 - 105 * go, 0, 0, w);
        blend("upper", 5 - 25 * go, -45 + 85 * go, 0, w);
    }

    /*
     * Keyframes per attack: "tick: part x y z, part x y z". "root" moves the whole body down or up.
     * A part that a frame does not mention is at its stance value in that frame.
     */
    private static String[] frames(Attack a) {
        switch (a) {
            case PUNCH: return new String[] {
                "4: sR -40 0 18, fR 115 0 0, upper -4 -28 0, head 0 20 0",
                "6: sR 92 0 -4, fR 0 0 0, upper -12 30 0, head 0 -20 0",
                "8: sR 92 0 -4, fR 0 0 0, upper -15 36 0, head 0 -24 0",
                "11: sR 40 0 8, fR 80 0 0, upper -8 8 0"};
            case HEAVY: return new String[] {
                "10: root -0.45 0 0, sR -95 0 40, fR 130 0 0, sL 55 0 -20, fL 50 0 0, upper 16 -65 0, lower 0 -15 0, head 0 55 0, tR 5 0 10, kR -40 0 0, tL 45 0 -5, kL -50 0 0",
                "14: root -0.35 0 0, sR 98 0 -8, fR 0 0 0, sL -45 0 -25, fL 80 0 0, upper -28 45 0, lower 0 20 0, head 10 -45 0, tR -25 0 8, kR -10 0 0, tL 40 0 -5, kL -55 0 0",
                "20: root -0.4 0 0, sR 80 0 -28, fR 10 0 0, sL -45 0 -25, fL 80 0 0, upper -36 58 0, lower 0 25 0, head 12 -55 0, tR -25 0 8, kR -10 0 0, tL 45 0 -5, kL -60 0 0"};
            case UPPERCUT: return new String[] {
                "7: root -0.95 0 0, sR -55 0 14, fR 60 0 0, upper -32 -30 0, head 20 20 0, tR 55 0 6, kR -100 0 0, tL 55 0 -6, kL -100 0 0",
                "9: root 0.1 0 0, sR 105 0 0, fR 70 0 0, upper 0 15 0, tR 5 0 0, kR -10 0 0, tL 5 0 0, kL -10 0 0",
                "13: root 0.35 0 0, sR 172 0 -5, fR 15 0 0, sL -30 0 -30, upper 20 28 0, head 25 -20 0",
                "17: root 0.2 0 0, sR 165 0 -5, fR 20 0 0, upper 15 22 0, head 20 -15 0"};
            case DOUBLE: return new String[] {
                "3: sR -40 0 20, fR 110 0 0, sL 55 0 -20, fL 95 0 0, upper -5 -35 0",
                "6: sR 92 0 -5, fR 0 0 0, sL 45 0 -20, fL 105 0 0, upper -14 34 0, head 0 -22 0",
                "8: sR 92 0 -5, fR 0 0 0, sL 45 0 -20, fL 105 0 0, upper -14 38 0, head 0 -24 0",
                "12: sL -40 0 -20, fL 110 0 0, sR 50 0 18, fR 100 0 0, upper -8 30 0",
                "15: sL 92 0 5, fL 0 0 0, sR 45 0 20, fR 105 0 0, upper -14 -36 0, head 0 24 0",
                "18: sL 92 0 5, fL 0 0 0, sR 45 0 20, fR 105 0 0, upper -14 -40 0, head 0 26 0",
                "21: sL 55 0 -18, fL 90 0 0, sR 55 0 18, fR 90 0 0, upper -8 0 0"};
            case KICK: return new String[] {
                "5: root -0.15 0 0, tR 75 0 0, kR -115 0 0, kL -15 0 0, tL 8 0 0, upper 0 -25 0, sR -30 0 30, sL 40 0 -35, lower 0 -12 0",
                "8: root -0.1 0 0, tR 100 0 0, kR -3 0 0, tL -8 0 0, kL -8 0 0, upper 24 15 0, sR -45 0 40, sL 30 0 -45, lower 0 22 0",
                "11: tR 110 0 0, kR -10 0 0, upper 27 20 0, sR -45 0 40, sL 30 0 -45, lower 0 28 0",
                "14: tR 60 0 0, kR -95 0 0, upper 8 0 0, sR -15 0 25, sL 20 0 -30"};
            case SWEEP: return new String[] {
                "8: root -0.9 0 0, lower 0 -55 0, upper -28 -10 0, tL 60 0 -8, kL -110 0 0, tR 15 0 45, kR -30 0 0, sR 15 0 70, sL 15 0 -70",
                "11: root -1.05 0 0, lower 0 80 0, upper -30 0 0, tL 65 0 -8, kL -120 0 0, tR 20 0 75, kR 0 0 0, sR -10 0 85, sL 30 0 -65",
                "18: root -1.0 0 0, lower 0 310 0, upper -25 0 0, tL 60 0 -8, kL -110 0 0, tR 20 0 70, kR 0 0 0, sR 0 0 80, sL 10 0 -75",
                "26: lower 0 360 0"};
            case CHARGE: return new String[] {
                "7: root -0.6 0 0, upper -35 -20 0, sR -45 0 20, fR 90 0 0, sL -35 0 -20, fL 70 0 0, tL 40 0 0, kL -70 0 0, tR -20 0 0, kR -40 0 0",
                "10: root -0.3 0 0, upper -48 38 0, head 30 -30 0, sR 45 0 -25, fR 115 0 0, sL -60 0 -20, fL 40 0 0",
                "24: root -0.3 0 0, upper -48 38 0, head 30 -30 0, sR 45 0 -25, fR 115 0 0, sL -60 0 -20, fL 40 0 0"};
            case SLAM: return new String[] {
                "9: root -0.5 0 0, sR 60 0 20, sL 60 0 -20, upper -15 0 0, tR 35 0 8, kR -70 0 0, tL 35 0 -8, kL -70 0 0",
                "15: root 0.55 0 0, sR 180 0 -14, fR 20 0 0, sL 180 0 14, fL 20 0 0, upper 24 0 0, head 20 0 0",
                "18: root -1.15 0 0, sR 48 0 -12, fR 5 0 0, sL 48 0 12, fL 5 0 0, upper -62 0 0, head 35 0 0, tR 75 0 12, kR -115 0 0, tL 25 0 -12, kL -105 0 0",
                "26: root -1.15 0 0, sR 45 0 -12, sL 45 0 12, upper -64 0 0, head 30 0 0, tR 75 0 12, kR -115 0 0, tL 25 0 -12, kL -105 0 0"};
            case GRAB: return new String[] {
                "6: root -0.3 0 0, sR 70 0 55, sL 70 0 -55, upper -18 0 0, kR -40 0 0, kL -40 0 0, tR 20 0 0, tL 20 0 0",
                "10: root -0.3 0 0, sR 88 0 -16, fR 25 0 0, sL 88 0 16, fL 25 0 0, upper -24 0 0",
                "16: sR 160 0 -18, fR 30 0 0, sL 160 0 18, fL 30 0 0, upper 22 -30 0",
                "20: root -0.3 0 0, sR 80 0 0, fR 0 0 0, sL 80 0 0, fL 0 0 0, upper -32 30 0, tL 35 0 0, kL -40 0 0"};
            case THROW: return new String[] {
                "6: root -0.8 0 0, upper -45 10 0, sL 45 0 -5, fL 10 0 0, tR 55 0 0, kR -100 0 0, tL 40 0 0, kL -80 0 0",
                "11: sL -125 0 -35, fL 80 0 0, sR 70 0 20, upper 14 50 0, head 0 -40 0, tR 30 0 0, kR -30 0 0",
                "14: sL 115 0 5, fL 0 0 0, sR -35 0 25, upper -25 -42 0, head 0 35 0, tL -15 0 0, tR 40 0 0, kR -50 0 0",
                "19: sL 55 0 30, fL 10 0 0, sR -35 0 25, upper -34 -55 0, head 0 45 0, tR 40 0 0, kR -50 0 0"};
            case COUNTER: return new String[] {
                "3: root -0.3 0 0, sL 80 0 30, fL 95 0 0, sR -35 0 20, fR 110 0 0, upper -5 -30 0, kR -30 0 0, kL -30 0 0",
                "16: root -0.3 0 0, sL 80 0 30, fL 95 0 0, sR -35 0 20, fR 110 0 0, upper -5 -30 0, kR -30 0 0, kL -30 0 0"};
            case SLASH_H: return new String[] {
                "6: root -0.2 0 0, sR 75 0 88, fR 45 0 0, sL 40 0 -30, upper 0 -62 0, lower 0 -12 0, head 0 45 0",
                "9: root -0.25 0 0, sR 90 0 5, fR 0 0 0, upper -10 10 0, head 0 -8 0",
                "12: root -0.25 0 0, sR 78 0 -62, fR 0 0 0, sL -20 0 -45, upper -10 65 0, lower 0 18 0, head 0 -50 0",
                "15: root -0.2 0 0, sR 65 0 -68, fR 25 0 0, upper -8 60 0, head 0 -45 0"};
            case SLASH_V: return new String[] {
                "8: root 0.2 0 0, sR 188 0 -8, fR 45 0 0, sL 165 0 20, fL 40 0 0, upper 26 -8 0, head 15 0 0",
                "11: root -0.75 0 0, sR 45 0 -6, fR 5 0 0, sL 45 0 25, upper -45 8 0, head 30 0 0, tR 60 0 0, kR -90 0 0, tL -10 0 0, kL -60 0 0",
                "17: root -0.8 0 0, sR 25 0 -6, fR 0 0 0, sL 30 0 25, upper -52 10 0, head 35 0 0, tR 60 0 0, kR -90 0 0, tL -10 0 0, kL -60 0 0"};
            case THRUST: return new String[] {
                "5: root -0.3 0 0, sR -35 0 14, fR 125 0 0, sL 75 0 -8, upper 0 -48 0, head 0 38 0, kR -35 0 0, kL -35 0 0",
                "7: root -0.55 0 0, sR 93 0 -6, fR -4 0 0, sL -50 0 -25, upper -22 36 0, head 10 -30 0, tR 55 0 0, kR -65 0 0, tL -35 0 0, kL -10 0 0",
                "12: root -0.6 0 0, sR 93 0 -6, fR -4 0 0, sL -50 0 -25, upper -24 38 0, head 10 -32 0, tR 58 0 0, kR -70 0 0, tL -35 0 0, kL -10 0 0"};
            case COMBO: return new String[] {
                "3: sR 75 0 88, fR 45 0 0, upper 0 -60 0, head 0 40 0",
                "6: sR 85 0 -30, fR 0 0 0, upper -10 45 0, head 0 -30 0",
                "9: sR 80 0 -65, fR 15 0 0, upper -8 62 0, head 0 -45 0",
                "15: sR 130 0 -50, fR 40 0 0, upper 8 50 0, head 0 -35 0",
                "18: sR 70 0 45, fR 0 0 0, upper -14 -40 0, head 0 30 0",
                "21: sR 55 0 70, fR 10 0 0, upper -10 -58 0, head 0 42 0",
                "27: root 0.3 0 0, sR 188 0 -5, fR 45 0 0, sL 160 0 20, upper 26 0 0, head 15 0 0",
                "30: root -0.8 0 0, sR 38 0 -5, fR 0 0 0, sL 40 0 25, upper -50 0 0, head 35 0 0, tR 60 0 0, kR -90 0 0, kL -60 0 0",
                "35: root -0.8 0 0, sR 28 0 -5, fR 0 0 0, sL 32 0 25, upper -52 0 0, head 35 0 0, tR 60 0 0, kR -90 0 0, kL -60 0 0"};
            case WORLD: return new String[] {
                "18: root -0.3 0 0, sR -20 0 98, fR 45 0 0, sL 55 0 -20, upper -5 -62 0, head -15 48 0, tL 30 0 0, kL -35 0 0, kR -20 0 0",
                "24: root -0.3 0 0, sR -25 0 102, fR 50 0 0, sL 55 0 -20, upper -5 -68 0, head -15 52 0, tL 30 0 0, kL -35 0 0, kR -20 0 0",
                "27: root -0.5 0 0, sR 95 0 -45, fR 0 0 0, sL -40 0 -30, upper -14 58 0, head 0 -42 0, tL 45 0 0, kL -50 0 0, tR -15 0 0",
                "36: root -0.5 0 0, sR 95 0 -50, fR 0 0 0, sL -40 0 -30, upper -14 62 0, head 0 -45 0, tL 45 0 0, kL -50 0 0, tR -15 0 0"};
            default: return null;
        }
    }

    private static final Map<Attack, java.util.List<Object[]>> PARSED = new HashMap<Attack, java.util.List<Object[]>>();

    private static java.util.List<Object[]> parse(Attack a) {
        java.util.List<Object[]> out = PARSED.get(a);
        if (out != null) return out;
        out = new java.util.ArrayList<Object[]>();
        for (String frame : frames(a)) {
            String[] halves = frame.split(":");
            Map<String, float[]> parts = new HashMap<String, float[]>();
            for (String entry : halves[1].split(",")) {
                String[] w = entry.trim().split(" ");
                parts.put(w[0], new float[] {Float.parseFloat(w[1]), Float.parseFloat(w[2]), Float.parseFloat(w[3])});
            }
            out.add(new Object[] {Float.valueOf(halves[0].trim()), parts});
        }
        PARSED.put(a, out);
        return out;
    }

    @SuppressWarnings("unchecked")
    private void attack(Attack a, float t) {
        if (a == Attack.HURT) {
            float k = sin(Math.min(1, t / a.total) * 3.14159F);
            add("upper", 28 * k, 0, 0);
            add("sR", -35 * k, 0, 35 * k);
            add("sL", -35 * k, 0, -35 * k);
            add("tR", 30 * k, 0, 0);
            add("kR", -55 * k, 0, 0);
            add("kL", -40 * k, 0, 0);
            rootY -= 0.4F * k;
            return;
        }
        java.util.List<Object[]> list = parse(a);
        java.util.Set<String> names = new java.util.HashSet<String>();
        for (Object[] f : list) names.addAll(((Map<String, float[]>) f[1]).keySet());

        // Find the two frames around t. Before the first and after the last one is the stance.
        float from = 0, to = a.total;
        Map<String, float[]> before = null, after = null;
        for (Object[] f : list) {
            float at = (Float) f[0];
            if (at <= t) {
                from = at;
                before = (Map<String, float[]>) f[1];
            } else {
                to = at;
                after = (Map<String, float[]>) f[1];
                break;
            }
        }
        float x = Math.max(0, Math.min(1, (t - from) / Math.max(0.01F, to - from)));
        // Short segments are the strikes: they accelerate into the impact. Long ones ease in and out.
        float k = to - from <= 4 ? x * x : smooth(x);
        // A full turn (sweep) ends where it started, so it must not unwind.
        boolean turned = a == Attack.SWEEP && from >= a.total;
        for (String n : names) {
            boolean root = n.equals("root");
            float[] stance = root ? new float[] {rootY, 0, 0} : p(n).clone();
            float[] u = value(before, n, stance, root), v = value(after, n, stance, root);
            if (turned) continue;
            if (root) rootY = u[0] + (v[0] - u[0]) * k;
            else blend(n, u[0] + (v[0] - u[0]) * k, u[1] + (v[1] - u[1]) * k, u[2] + (v[2] - u[2]) * k, 1);
        }
        if (a == Attack.WORLD) p("wheel")[1] += 270 * smooth(t / 24F);
    }

    private float[] value(Map<String, float[]> frame, String name, float[] stance, boolean root) {
        float[] v = frame == null ? null : frame.get(name);
        if (v == null) return stance;
        return root ? new float[] {rootY + v[0], 0, 0} : v;
    }
}
