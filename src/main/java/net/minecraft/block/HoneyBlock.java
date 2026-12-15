package net.minecraft.block;

import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.item.BoatEntity;
import net.minecraft.entity.item.TNTEntity;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.entity.item.minecart.AbstractMinecartEntity;
import net.minecraft.particles.BlockParticleData;
import net.minecraft.particles.ParticleTypes;
import net.minecraft.util.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.shapes.ISelectionContext;
import net.minecraft.util.math.shapes.VoxelShape;
import net.minecraft.world.IBlockReader;
import net.minecraft.world.World;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

public class HoneyBlock extends BreakableBlock {
   protected static final VoxelShape SHAPES = Block.makeCuboidShape(1.0D, 0.0D, 1.0D, 15.0D, 15.0D, 15.0D);

   public HoneyBlock(Block.Properties properties) {
      super(properties);
   }

   private static boolean func_226937_c_(Entity p_226937_0_) {
      return p_226937_0_ instanceof LivingEntity || p_226937_0_ instanceof AbstractMinecartEntity || p_226937_0_ instanceof TNTEntity || p_226937_0_ instanceof BoatEntity;
   }

   public VoxelShape getCollisionShape(BlockState state, IBlockReader worldIn, BlockPos pos, ISelectionContext context) {
      return SHAPES;
   }
   public BlockRenderLayer getRenderLayer() {
   return BlockRenderLayer.TRANSLUCENT;
}

   public void onFallenUpon(World worldIn, BlockPos pos, Entity entityIn, float fallDistance) {
      entityIn.playSound(SoundEvents.BLOCK_HONEY_BLOCK_SLIDE, 1.0F, 1.0F);
      if (!worldIn.isRemote) {
         worldIn.setEntityState(entityIn, (byte)54);
      }

      entityIn.fall(fallDistance, 0.2F);
      if (fallDistance > 3.0F) {
         entityIn.playSound(this.soundType.getFallSound(), this.soundType.getVolume() * 0.5F, this.soundType.getPitch() * 0.75F);
      }
   }

   public void onEntityWalk(World worldIn, BlockPos pos, Entity entityIn) {
      if (Math.abs(entityIn.getMotion().y) < 0.1D && !entityIn.isSneaking()) {
         double d0 = 0.4D + Math.abs(entityIn.getMotion().y) * 0.2D;
         entityIn.setMotion(entityIn.getMotion().mul(d0, 1.0D, d0));
      }
      super.onEntityWalk(worldIn, pos, entityIn);
   }

   public void onEntityCollision(BlockState state, World worldIn, BlockPos pos, Entity entityIn) {
      if (this.func_226935_a_(pos, entityIn)) {
         this.func_226938_d_(entityIn);
         this.func_226934_a_(worldIn, entityIn);
      }

      super.onEntityCollision(state, worldIn, pos, entityIn);
   }

   private boolean func_226935_a_(BlockPos pos, Entity entityIn) {
      if (entityIn.onGround) {
         return false;
      } else if (entityIn.posY > (double)pos.getY() + 0.9375D - 1.0E-7D) {
         return false;
      } else if (entityIn.getMotion().y >= -0.08D) {
         return false;
      } else {
         double d0 = Math.abs((double)pos.getX() + 0.5D - entityIn.posX);
         double d1 = Math.abs((double)pos.getZ() + 0.5D - entityIn.posZ);
         double d2 = 0.4375D + (double)(entityIn.getWidth() / 2.0F);
         return d0 + 1.0E-7D > d2 || d1 + 1.0E-7D > d2;
      }
   }

   private void func_226938_d_(Entity entityIn) {
      Vec3d vec3d = entityIn.getMotion();
      if (vec3d.y < -0.13D) {
         double d0 = -0.05D / vec3d.y;
         entityIn.setMotion(new Vec3d(vec3d.x * d0, -0.05D, vec3d.z * d0));
      } else {
         entityIn.setMotion(new Vec3d(vec3d.x, -0.05D, vec3d.z));
      }

      entityIn.fallDistance = 0.0F;
   }

   private void func_226934_a_(World worldIn, Entity entityIn) {
      if (func_226937_c_(entityIn)) {
         if (worldIn.rand.nextInt(5) == 0) {
            entityIn.playSound(SoundEvents.BLOCK_HONEY_BLOCK_SLIDE, 1.0F, 1.0F);
         }

         if (!worldIn.isRemote && worldIn.rand.nextInt(5) == 0) {
            worldIn.setEntityState(entityIn, (byte)53);
         }
      }
   }

   @OnlyIn(Dist.CLIENT)
   public static void func_226931_a_(Entity entityIn) {
      func_226932_a_(entityIn, 5);
   }

   @OnlyIn(Dist.CLIENT)
   public static void func_226936_b_(Entity entityIn) {
      func_226932_a_(entityIn, 10);
   }

   @OnlyIn(Dist.CLIENT)
   private static void func_226932_a_(Entity entityIn, int p_226932_1_) {
      if (entityIn.world.isRemote) {
         BlockState blockstate = Blocks.HONEY_BLOCK.getDefaultState();

         for(int i = 0; i < p_226932_1_; ++i) {
            entityIn.world.addParticle(new BlockParticleData(ParticleTypes.BLOCK, blockstate), entityIn.posX, entityIn.posY, entityIn.posZ, 0.0D, 0.0D, 0.0D);
         }
      }
   }
}