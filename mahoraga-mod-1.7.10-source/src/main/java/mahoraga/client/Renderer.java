package mahoraga.client;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import mahoraga.Attack;
import mahoraga.MahoragaConfig;
import mahoraga.MahoragaMod;
import mahoraga.State;
import mahoraga.Packets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import org.lwjgl.opengl.GL11;

public class Renderer {
    private boolean pushed;

    private static double lerp(double a, double b, float t) {
        return a + (b - a) * t;
    }

    private static boolean hidesPlayer(State s) {
        return s.phase == State.FORM || (s.phase == State.SUMMON && s.phaseTicks >= 212)
                || (s.phase == State.DESUMMON && s.phaseTicks < 45);
    }

    @SubscribeEvent
    public void playerPre(RenderPlayerEvent.Pre e) {
        ClientProxy.View v = ClientProxy.view(e.entityPlayer);
        if (v == null || v.s.phase == State.NONE) return;
        if (hidesPlayer(v.s)) {
            e.setCanceled(true);
        } else if (v.s.phase == State.SUMMON && v.s.phaseTicks >= 202) {
            // The punch throws the player back. Visual only: no damage, no real movement.
            float k = Math.min(1F, (v.s.phaseTicks + e.partialRenderTick - 202) / 10F);
            double rad = Math.toRadians(v.s.syaw);
            GL11.glPushMatrix();
            GL11.glTranslated(Math.sin(rad) * 2.5 * k, Math.sin(k * Math.PI) * 0.8, -Math.cos(rad) * 2.5 * k);
            pushed = true;
        }
    }

    @SubscribeEvent
    public void playerPost(RenderPlayerEvent.Post e) {
        if (pushed) {
            GL11.glPopMatrix();
            pushed = false;
        }
    }

    @SubscribeEvent
    public void living(LivingEvent.LivingUpdateEvent e) {
        // Faint dark particles while the talisman is held.
        if (!e.entity.worldObj.isRemote || !(e.entity instanceof EntityPlayer) || e.entity.ticksExisted % 6 != 0) return;
        EntityPlayer p = (EntityPlayer) e.entity;
        if (p.getHeldItem() != null && p.getHeldItem().getItem() == MahoragaMod.talisman && p != null)
            p.worldObj.spawnParticle("smoke", p.posX + (p.getRNG().nextDouble() - 0.5),
                    p.boundingBox.minY + 1, p.posZ + (p.getRNG().nextDouble() - 0.5), 0, 0.02, 0);
    }

    @SubscribeEvent
    public void world(RenderWorldLastEvent e) {
        Minecraft mc = Minecraft.getMinecraft();
        float pt = e.partialTicks;
        for (Object o : mc.theWorld.playerEntities) {
            EntityPlayer p = (EntityPlayer) o;
            ClientProxy.View v = ClientProxy.view(p);
            if (v != null && v.s.phase != State.NONE) mahoraga(mc, p, v, pt);
        }
        for (ClientProxy.Beam b : ClientProxy.BEAMS) {
            Packets.Fx f = b.fx;
            float a = b.life / 14F;
            boolean world = f.a == 1;
            if (world) {
                line(f.x1, f.y1, f.z1, f.x2, f.y2, f.z2, 14F * a, 0.05F, 0F, 0.1F, a * 0.7F);
                line(f.x1, f.y1, f.z1, f.x2, f.y2, f.z2, 3F, 1F, 1F, 1F, a);
            } else {
                line(f.x1, f.y1, f.z1, f.x2, f.y2, f.z2, 6F, 0.4F, 0.35F, 0.3F, a);
            }
        }
        State s = ClientProxy.local();
        EntityPlayer me = mc.thePlayer;
        if (s != null && s.current() == Attack.WORLD && s.attackTicks < Attack.WORLD.hit) {
            // Spatial distortion: thin cracks flickering ahead.
            net.minecraft.util.Vec3 l = me.getLookVec();
            for (int i = 0; i < 6; i++) {
                double d = 3 + i, x = me.posX + l.xCoord * d, y = me.posY + l.yCoord * d, z = me.posZ + l.zCoord * d;
                double j = me.getRNG().nextDouble() - 0.5, k = me.getRNG().nextDouble() - 0.5;
                line(x + j, y + k, z - j, x - k, y - j, z + k, 2F, 0.8F, 0.85F, 1F, 0.8F);
            }
        }
        Entity t = InputHandler.target;
        if (t != null) {
            double x = lerp(t.prevPosX, t.posX, pt), y = t.boundingBox.maxY + 0.4, z = lerp(t.prevPosZ, t.posZ, pt);
            line(x - 0.3, y + 0.4, z, x, y, z, 3F, 1F, 0.2F, 0.2F, 1F);
            line(x + 0.3, y + 0.4, z, x, y, z, 3F, 1F, 0.2F, 0.2F, 1F);
        }
    }

    private void mahoraga(Minecraft mc, EntityPlayer p, ClientProxy.View v, float pt) {
        State s = v.s;
        double x = lerp(p.prevPosX, p.posX, pt), y = lerp(p.prevPosY, p.posY, pt) - p.yOffset;
        double z = lerp(p.prevPosZ, p.posZ, pt);
        float yaw = v.prevBodyYaw + ClientProxy.wrap(v.bodyYaw - v.prevBodyYaw) * pt;
        float headDiff = ClientProxy.wrap(p.rotationYaw - yaw);
        float sink = 0, alpha = 1, t = s.phaseTicks + pt;

        if (s.phase == State.SUMMON) {
            shadow(x + (s.sx - p.posX) * 0.5, s.sy + 0.02, z + (s.sz - p.posZ) * 0.5,
                    t < 40 ? 0.3F + t / 80F : Math.min(4.5F, 0.8F + (t - 40) / 10F));
            if (t < 80) return;
            float approach = Math.max(0, Math.min(1, (t - 220) / 55F));
            x = lerp(s.sx, x, approach);
            z = lerp(s.sz, z, approach);
            y = s.sy;
            yaw = s.syaw + 180 * (1 - approach);
            headDiff = 0;
            float rise = Math.min(1, (t - 80) / 60F);
            sink = (1 - rise) * 7F * MahoragaConfig.modelScale;
        } else if (s.phase == State.DESUMMON) {
            shadow(x, y + 0.02, z, 2F);
            float k = Math.max(0, (t - 20) / 40F);
            alpha = Math.max(0, 1 - k);
            sink = k * 2F;
        }

        Animator anim = new Animator();
        anim.build(p, v, pt, headDiff);

        int light = mc.theWorld.getLightBrightnessForSkyBlocks((int) Math.floor(p.posX), (int) Math.floor(p.boundingBox.minY + 2),
                (int) Math.floor(p.posZ), 0);
        mc.entityRenderer.enableLightmap(pt);
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, light % 65536, light / 65536);
        RenderHelper.enableStandardItemLighting();
        GL11.glPushMatrix();
        GL11.glTranslated(x - RenderManager.renderPosX, y - sink - RenderManager.renderPosY, z - RenderManager.renderPosZ);
        GL11.glRotatef(180 - yaw, 0, 1, 0);
        float scale = MahoragaConfig.modelScale;
        GL11.glScalef(scale, scale, scale);
        GL11.glTranslatef(0, anim.rootY, 0);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(1, 1, 1, alpha);
        mc.getTextureManager().bindTexture(Model.TEXTURE);
        Model.render(anim.pose);
        GL11.glColor4f(1, 1, 1, 1);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_CULL_FACE);
        GL11.glPopMatrix();
        RenderHelper.disableStandardItemLighting();
        mc.entityRenderer.disableLightmap(pt);
    }

    private static void flatStart() {
        GL11.glPushMatrix();
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glTranslated(-RenderManager.renderPosX, -RenderManager.renderPosY, -RenderManager.renderPosZ);
    }

    private static void flatEnd() {
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_CULL_FACE);
        GL11.glEnable(GL11.GL_LIGHTING);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glColor4f(1, 1, 1, 1);
        GL11.glPopMatrix();
    }

    private static void shadow(double x, double y, double z, float radius) {
        flatStart();
        Tessellator t = Tessellator.instance;
        t.startDrawing(GL11.GL_TRIANGLE_FAN);
        t.setColorRGBA_F(0.01F, 0F, 0.03F, 0.88F);
        t.addVertex(x, y, z);
        for (int i = 0; i <= 40; i++) {
            double a = i * Math.PI / 20, r = radius * (1 + 0.08 * Math.sin(a * 5 + System.currentTimeMillis() / 250.0));
            t.addVertex(x + Math.cos(a) * r, y, z + Math.sin(a) * r);
        }
        t.draw();
        flatEnd();
    }

    private static void line(double x1, double y1, double z1, double x2, double y2, double z2,
                             float width, float r, float g, float b, float a) {
        flatStart();
        GL11.glLineWidth(width);
        Tessellator t = Tessellator.instance;
        t.startDrawing(GL11.GL_LINES);
        t.setColorRGBA_F(r, g, b, a);
        t.addVertex(x1, y1, z1);
        t.addVertex(x2, y2, z2);
        t.draw();
        GL11.glLineWidth(1F);
        flatEnd();
    }
}
