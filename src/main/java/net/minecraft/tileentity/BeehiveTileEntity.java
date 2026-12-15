package net.minecraft.tileentity;

import com.google.common.collect.Lists;
import java.util.Iterator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.block.BeehiveBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.FireBlock;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.passive.BeeEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.CompoundNBT;
import net.minecraft.nbt.ListNBT;
import net.minecraft.nbt.NBTUtil;
import net.minecraft.util.Direction;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.SoundEvents;
import net.minecraft.util.math.BlockPos;

public class BeehiveTileEntity extends TileEntity implements ITickableTileEntity {
   private final List<BeehiveTileEntity.Bee> bees = Lists.newArrayList();
   @Nullable
   private BlockPos flowerPos = null;

   public BeehiveTileEntity() {
      super(TileEntityType.BEEHIVE);
   }

   private static void stripUuid(CompoundNBT nbt) {
      nbt.remove("UUIDMost");
      nbt.remove("UUIDLeast");
      nbt.remove("UUID");
   }

   public void markDirty() {
      if (this.isNearFire()) {
         this.angerBees((PlayerEntity)null, this.world.getBlockState(this.getPos()), BeehiveTileEntity.State.EMERGENCY);
      }
      super.markDirty();
   }

   public boolean isNearFire() {
      if (this.world == null) {
         return false;
      } else {
         for (BlockPos blockpos : BlockPos.getAllInBoxMutable(this.pos.add(-1, -1, -1), this.pos.add(1, 1, 1))) {
            if (this.world.getBlockState(blockpos).getBlock() instanceof FireBlock) {
               return true;
            }
         }
         return false;
      }
   }

   public boolean hasNoBees() {
      return this.bees.isEmpty();
   }

   public boolean isFullOfBees() {
      return this.bees.size() == 3;
   }

   public void angerBees(@Nullable PlayerEntity player, BlockState state, BeehiveTileEntity.State beeState) {
      List<Entity> list = this.tryReleaseBee(state, beeState);
      if (player != null) {
         for (Entity entity : list) {
            if (entity instanceof BeeEntity) {
               BeeEntity beeentity = (BeeEntity)entity;
               if (player.getPositionVec().squareDistanceTo(entity.getPositionVec()) <= 16.0D) {
                  if (!this.isSmoked()) {
                     beeentity.setBeeAttacker(player);
                  } else {
                     beeentity.setStayOutOfHiveCountdown(400);
                  }
               }
            }
         }
      }
   }

   private List<Entity> tryReleaseBee(BlockState state, BeehiveTileEntity.State beeState) {
      List<Entity> list = Lists.newArrayList();
      this.bees.removeIf((bee) -> this.releaseBee(state, bee.entityData, list, beeState));
      return list;
   }

   public void tryEnterHive(Entity entityIn, boolean isDeliveringNectar) {
      this.tryEnterHive(entityIn, isDeliveringNectar, 0);
   }

   public int getBeeCount() {
      return this.bees.size();
   }

   public static int getHoneyLevel(BlockState state) {
      return state.get(BeehiveBlock.HONEY_LEVEL);
   }

   public boolean isSmoked() {
      return BeehiveBlock.isLitCampfireInRange(this.world, this.getPos(), 5);
   }

   public void tryEnterHive(Entity entityIn, boolean isDeliveringNectar, int ticksInHive) {
      if (this.bees.size() < 3) {
         entityIn.stopRiding();
         entityIn.removePassengers();
         CompoundNBT compoundnbt = new CompoundNBT();
         entityIn.writeUnlessPassenger(compoundnbt);
         this.bees.add(new BeehiveTileEntity.Bee(compoundnbt, ticksInHive, isDeliveringNectar ? 2400 : 600));
         if (this.world != null) {
            if (entityIn instanceof BeeEntity) {
               BeeEntity beeentity = (BeeEntity)entityIn;
               if (beeentity.hasFlower() && (!this.hasFlowerPos() || this.world.rand.nextBoolean())) {
                  this.flowerPos = beeentity.getFlowerPos();
               }
            }
            BlockPos blockpos = this.getPos();
            this.world.playSound((PlayerEntity)null, (double)blockpos.getX(), (double)blockpos.getY(), (double)blockpos.getZ(), SoundEvents.BLOCK_BEEHIVE_ENTER, SoundCategory.BLOCKS, 1.0F, 1.0F);
         }
         entityIn.remove();
      }
   }

   private boolean releaseBee(BlockState state, CompoundNBT nbt, @Nullable List<Entity> entities, BeehiveTileEntity.State beeState) {
      BlockPos blockpos = this.getPos();
      if ((!this.world.isDaytime() || this.world.isRaining()) && beeState != BeehiveTileEntity.State.EMERGENCY) {
         return false;
      } else {
         nbt.remove("Passengers");
         nbt.remove("Leash");
         stripUuid(nbt);
         Direction direction = state.get(BeehiveBlock.FACING);
         BlockPos blockpos1 = blockpos.offset(direction);
         boolean flag = !this.world.getBlockState(blockpos1).getCollisionShape(this.world, blockpos1).isEmpty();
         if (flag && beeState != BeehiveTileEntity.State.EMERGENCY) {
            return false;
         } else {
            Entity entity = EntityType.func_220335_a(nbt, this.world, (e) -> e);
            if (entity != null) {
               float f = entity.getWidth();
               double d0 = flag ? 0.0D : 0.55D + (double)(f / 2.0F);
               double d1 = (double)blockpos.getX() + 0.5D + d0 * (double)direction.getXOffset();
               double d2 = (double)blockpos.getY() + 0.5D - (double)(entity.getHeight() / 2.0F);
               double d3 = (double)blockpos.getZ() + 0.5D + d0 * (double)direction.getZOffset();
               entity.setLocationAndAngles(d1, d2, d3, entity.rotationYaw, entity.rotationPitch);
               if (!(entity instanceof BeeEntity)) {
                  return false;
               } else {
                  BeeEntity beeentity = (BeeEntity)entity;
                  if (this.hasFlowerPos() && !beeentity.hasFlower() && this.world.rand.nextFloat() < 0.9F) {
                     beeentity.setFlowerPos(this.flowerPos);
                  }

                  if (beeState == BeehiveTileEntity.State.HONEY_DELIVERED) {
                     beeentity.onHoneyDelivered();
                     if (state.getBlock() instanceof BeehiveBlock) {
                        int i = getHoneyLevel(state);
                        if (i < 5) {
                           int j = this.world.rand.nextInt(100) == 0 ? 2 : 1;
                           if (i + j > 5) {
                              --j;
                           }
                           this.world.setBlockState(this.getPos(), state.with(BeehiveBlock.HONEY_LEVEL, Integer.valueOf(i + j)));
                        }
                     }
                  }

                  beeentity.resetTicksWithoutNectar();
                  if (entities != null) {
                     entities.add(beeentity);
                  }

                  BlockPos blockpos2 = this.getPos();
                  this.world.playSound((PlayerEntity)null, (double)blockpos2.getX(), (double)blockpos2.getY(), (double)blockpos2.getZ(), SoundEvents.BLOCK_BEEHIVE_EXIT, SoundCategory.BLOCKS, 1.0F, 1.0F);
                  return this.world.addEntity(entity);
               }
            } else {
               return false;
            }
         }
      }
   }

   private boolean hasFlowerPos() {
      return this.flowerPos != null;
   }

   private void tickBees() {
      Iterator<BeehiveTileEntity.Bee> iterator = this.bees.iterator();
      BlockState blockstate = this.getBlockState();

      while (iterator.hasNext()) {
         BeehiveTileEntity.Bee bee = iterator.next();
         if (bee.ticksInHive > bee.minOccupationTicks) {
            CompoundNBT compoundnbt = bee.entityData;
            BeehiveTileEntity.State state = compoundnbt.getBoolean("HasNectar") ? BeehiveTileEntity.State.HONEY_DELIVERED : BeehiveTileEntity.State.BEE_RELEASED;
            if (this.releaseBee(blockstate, compoundnbt, (List<Entity>)null, state)) {
               iterator.remove();
            }
         } else {
            bee.ticksInHive++;
         }
      }
   }

   public void tick() {
      if (!this.world.isRemote) {
         this.tickBees();
         BlockPos blockpos = this.getPos();
         if (this.bees.size() > 0 && this.world.getRandom().nextDouble() < 0.005D) {
            double d0 = (double)blockpos.getX() + 0.5D;
            double d1 = (double)blockpos.getY();
            double d2 = (double)blockpos.getZ() + 0.5D;
            this.world.playSound((PlayerEntity)null, d0, d1, d2, SoundEvents.BLOCK_BEEHIVE_WORK, SoundCategory.BLOCKS, 1.0F, 1.0F);
         }
      }
   }

   public void read(CompoundNBT compound) {
      super.read(compound);
      this.bees.clear();
      ListNBT listnbt = compound.getList("Bees", 10);

      for (int i = 0; i < listnbt.size(); ++i) {
         CompoundNBT compoundnbt = listnbt.getCompound(i);
         this.bees.add(new BeehiveTileEntity.Bee(compoundnbt.getCompound("EntityData"), compoundnbt.getInt("TicksInHive"), compoundnbt.getInt("MinOccupationTicks")));
      }

      this.flowerPos = null;
      if (compound.contains("FlowerPos")) {
         this.flowerPos = NBTUtil.readBlockPos(compound.getCompound("FlowerPos"));
      }
   }

   public CompoundNBT write(CompoundNBT compound) {
      super.write(compound);
      compound.put("Bees", this.getBees());
      if (this.hasFlowerPos()) {
         compound.put("FlowerPos", NBTUtil.writeBlockPos(this.flowerPos));
      }
      return compound;
   }

   public ListNBT getBees() {
      ListNBT listnbt = new ListNBT();
      for (BeehiveTileEntity.Bee bee : this.bees) {
         stripUuid(bee.entityData);
         CompoundNBT compoundnbt = new CompoundNBT();
         compoundnbt.put("EntityData", bee.entityData);
         compoundnbt.putInt("TicksInHive", bee.ticksInHive);
         compoundnbt.putInt("MinOccupationTicks", bee.minOccupationTicks);
         listnbt.add(compoundnbt);
      }
      return listnbt;
   }

   static class Bee {
      private final CompoundNBT entityData;
      private int ticksInHive;
      private final int minOccupationTicks;

      private Bee(CompoundNBT nbt, int ticksInHive, int minOccupationTicks) {
         stripUuid(nbt);
         this.entityData = nbt;
         this.ticksInHive = ticksInHive;
         this.minOccupationTicks = minOccupationTicks;
      }
   }

   public static enum State {
      HONEY_DELIVERED,
      BEE_RELEASED,
      EMERGENCY;
   }
}