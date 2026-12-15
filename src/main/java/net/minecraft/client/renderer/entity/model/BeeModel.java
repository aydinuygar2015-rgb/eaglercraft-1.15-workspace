package net.minecraft.client.renderer.entity.model;

import com.mojang.blaze3d.platform.GlStateManager;
import net.minecraft.entity.passive.BeeEntity;
import net.minecraft.util.math.MathHelper;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public class BeeModel<T extends BeeEntity> extends EntityModel<T> {
   private final RendererModel body;
   private final RendererModel torso;
   private final RendererModel rightWing;
   private final RendererModel leftWing;
   private final RendererModel frontLegs;
   private final RendererModel middleLegs;
   private final RendererModel backLegs;
   private final RendererModel stinger;
   private final RendererModel leftAntenna;
   private final RendererModel rightAntenna;
   private float bodyPitch;

   public BeeModel() {
      this.textureWidth = 64;
      this.textureHeight = 64;
      this.body = new RendererModel(this);
      this.body.setRotationPoint(0.0F, 19.0F, 0.0F);

      this.torso = new RendererModel(this, 0, 0);
      this.torso.setRotationPoint(0.0F, 0.0F, 0.0F);
      this.body.addChild(this.torso);
      this.torso.addBox(-3.5F, -4.0F, -5.0F, 7, 7, 10, 0.0F);

      this.stinger = new RendererModel(this, 26, 7);
      this.stinger.addBox(0.0F, -1.0F, 5.0F, 0, 1, 2, 0.0F);
      this.torso.addChild(this.stinger);

      this.leftAntenna = new RendererModel(this, 2, 0);
      this.leftAntenna.setRotationPoint(0.0F, -2.0F, -5.0F);
      this.leftAntenna.addBox(1.5F, -2.0F, -3.0F, 1, 2, 3, 0.0F);

      this.rightAntenna = new RendererModel(this, 2, 3);
      this.rightAntenna.setRotationPoint(0.0F, -2.0F, -5.0F);
      this.rightAntenna.addBox(-2.5F, -2.0F, -3.0F, 1, 2, 3, 0.0F);

      this.torso.addChild(this.leftAntenna);
      this.torso.addChild(this.rightAntenna);

      this.rightWing = new RendererModel(this, 0, 18);
      this.rightWing.setRotationPoint(-1.5F, -4.0F, -3.0F);
      this.rightWing.rotateAngleX = 0.0F;
      this.rightWing.rotateAngleY = -0.2618F;
      this.rightWing.rotateAngleZ = 0.0F;
      this.body.addChild(this.rightWing);
      this.rightWing.addBox(-9.0F, 0.0F, 0.0F, 9, 0, 6, 0.001F);

      this.leftWing = new RendererModel(this, 0, 18);
      this.leftWing.setRotationPoint(1.5F, -4.0F, -3.0F);
      this.leftWing.rotateAngleX = 0.0F;
      this.leftWing.rotateAngleY = 0.2618F;
      this.leftWing.rotateAngleZ = 0.0F;
      this.leftWing.mirror = true;
      this.body.addChild(this.leftWing);
      this.leftWing.addBox(0.0F, 0.0F, 0.0F, 9, 0, 6, 0.001F);

      this.frontLegs = new RendererModel(this, 26, 1);
      this.frontLegs.setRotationPoint(1.5F, 3.0F, -2.0F);
      this.body.addChild(this.frontLegs);
      this.frontLegs.addBox(-5.0F, 0.0F, 0.0F, 7, 2, 0, 0.0F);

      this.middleLegs = new RendererModel(this, 26, 3);
      this.middleLegs.setRotationPoint(1.5F, 3.0F, 0.0F);
      this.body.addChild(this.middleLegs);
      this.middleLegs.addBox(-5.0F, 0.0F, 0.0F, 7, 2, 0, 0.0F);

      this.backLegs = new RendererModel(this, 26, 5);
      this.backLegs.setRotationPoint(1.5F, 3.0F, 2.0F);
      this.body.addChild(this.backLegs);
      this.backLegs.addBox(-5.0F, 0.0F, 0.0F, 7, 2, 0, 0.0F);
   }

   public void render(T entityIn, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch, float scale) {
      this.setRotationAngles(entityIn, limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch, scale);
      if (this.isChild) {
         GlStateManager.pushMatrix();
         GlStateManager.scalef(0.5F, 0.5F, 0.5F);
         GlStateManager.translatef(0.0F, 1.5F, 0.0F);
         this.body.render(scale);
         GlStateManager.popMatrix();
      } else {
         this.body.render(scale);
      }
   }

   public void setLivingAnimations(T entityIn, float limbSwing, float limbSwingAmount, float partialTick) {
      super.setLivingAnimations(entityIn, limbSwing, limbSwingAmount, partialTick);
      this.bodyPitch = entityIn.getBodyPitch(partialTick);
      this.stinger.showModel = !entityIn.hasStung();
   }

   public void setRotationAngles(T entityIn, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch, float scaleFactor) {
      this.rightWing.rotateAngleX = 0.0F;
      this.leftAntenna.rotateAngleX = 0.0F;
      this.rightAntenna.rotateAngleX = 0.0F;
      this.body.rotateAngleX = 0.0F;
      this.body.rotationPointY = 19.0F;
      boolean flag = entityIn.onGround && entityIn.getMotion().lengthSquared() < 1.0E-7D;
      if (flag) {
         this.rightWing.rotateAngleY = -0.2618F;
         this.rightWing.rotateAngleZ = 0.0F;
         this.leftWing.rotateAngleX = 0.0F;
         this.leftWing.rotateAngleY = 0.2618F;
         this.leftWing.rotateAngleZ = 0.0F;
         this.frontLegs.rotateAngleX = 0.0F;
         this.middleLegs.rotateAngleX = 0.0F;
         this.backLegs.rotateAngleX = 0.0F;
      } else {
         float f = ageInTicks * 2.1F;
         this.rightWing.rotateAngleY = 0.0F;
         this.rightWing.rotateAngleZ = MathHelper.cos(f) * (float)Math.PI * 0.15F;
         this.leftWing.rotateAngleX = this.rightWing.rotateAngleX;
         this.leftWing.rotateAngleY = this.rightWing.rotateAngleY;
         this.leftWing.rotateAngleZ = -this.rightWing.rotateAngleZ;
         this.frontLegs.rotateAngleX = ((float)Math.PI / 4F);
         this.middleLegs.rotateAngleX = ((float)Math.PI / 4F);
         this.backLegs.rotateAngleX = ((float)Math.PI / 4F);
         this.body.rotateAngleX = 0.0F;
         this.body.rotateAngleY = 0.0F;
         this.body.rotateAngleZ = 0.0F;
      }

      if (!entityIn.isAngry()) {
         this.body.rotateAngleX = 0.0F;
         this.body.rotateAngleY = 0.0F;
         this.body.rotateAngleZ = 0.0F;
         if (!flag) {
            float f1 = MathHelper.cos(ageInTicks * 0.18F);
            this.body.rotateAngleX = 0.1F + f1 * (float)Math.PI * 0.025F;
            this.leftAntenna.rotateAngleX = f1 * (float)Math.PI * 0.03F;
            this.rightAntenna.rotateAngleX = f1 * (float)Math.PI * 0.03F;
            this.frontLegs.rotateAngleX = -f1 * (float)Math.PI * 0.1F + ((float)Math.PI / 8F);
            this.backLegs.rotateAngleX = -f1 * (float)Math.PI * 0.05F + ((float)Math.PI / 4F);
            this.body.rotationPointY = 19.0F - MathHelper.cos(ageInTicks * 0.18F) * 0.9F;
         }
      }

      if (this.bodyPitch > 0.0F) {
         this.body.rotateAngleX = this.body.rotateAngleX + (3.0915928F - this.body.rotateAngleX) * this.bodyPitch;
      }
   }
}