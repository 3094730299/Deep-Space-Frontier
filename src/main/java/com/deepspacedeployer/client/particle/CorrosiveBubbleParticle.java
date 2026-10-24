package com.deepspacedeployer.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;

/**
 * 腐蚀液气泡粒子：慢慢上浮，最后几帧迅速胀大（像气泡崩裂），配半透明渲染。
 */
public class CorrosiveBubbleParticle extends TextureSheetParticle {

    private final float baseSize;

    protected CorrosiveBubbleParticle(ClientLevel level, double x, double y, double z,
                                      double dx, double dy, double dz, SpriteSet sprites) {
        super(level, x, y, z, 0.0D, 0.0D, 0.0D);
        this.setSprite(sprites.get(this.random));
        this.lifetime = 12 + this.random.nextInt(10);
        this.gravity = -0.012F;                       // 往上浮
        this.xd = dx;
        this.yd = Math.abs(dy) + 0.01D;
        this.zd = dz;
        this.friction = 0.96F;
        this.hasPhysics = false;
        this.baseSize = 0.07F + this.random.nextFloat() * 0.05F;
        this.quadSize = this.baseSize;
        this.setColor(0.42F, 0.82F, 0.22F);
        this.alpha = 0.85F;
    }

    @Override
    public void tick() {
        super.tick();
        int left = this.lifetime - this.age;
        if (left <= 4) {
            // 最后 4 帧：胀大 + 变透明 → "崩裂"
            this.quadSize = this.baseSize * (1.0F + (5 - left) * 0.55F);
            this.alpha = Math.max(0.0F, left / 4.0F * 0.85F);
        }
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    /** 粒子工厂 */
    public static class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level,
                                       double x, double y, double z, double dx, double dy, double dz) {
            return new CorrosiveBubbleParticle(level, x, y, z, dx, dy, dz, this.sprites);
        }
    }
}
