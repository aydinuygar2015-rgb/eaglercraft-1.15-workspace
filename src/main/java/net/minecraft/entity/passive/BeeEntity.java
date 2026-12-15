package net.minecraft.entity.passive;

import com.google.common.collect.Lists;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.block.BeehiveBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropsBlock;
import net.minecraft.block.DoublePlantBlock;
import net.minecraft.block.StemBlock;
import net.minecraft.block.SweetBerryBushBlock;
import net.minecraft.entity.AgeableEntity;
import net.minecraft.entity.CreatureAttribute;
import net.minecraft.entity.CreatureEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntitySize;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.MobEntity;
import net.minecraft.entity.Pose;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.RandomPositionGenerator;
import net.minecraft.entity.ai.controller.FlyingMovementController;
import net.minecraft.entity.ai.controller.LookController;
import net.minecraft.entity.ai.goal.BreedGoal;
import net.minecraft.entity.ai.goal.FollowParentGoal;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.goal.HurtByTargetGoal;
import net.minecraft.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.entity.ai.goal.NearestAttackableTargetGoal;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.ai.goal.TemptGoal;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.fluid.Fluid;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.crafting.Ingredient;
import net.minecraft.nbt.CompoundNBT;
import net.minecraft.nbt.NBTUtil;
import net.minecraft.network.datasync.DataParameter;
import net.minecraft.network.datasync.DataSerializers;
import net.minecraft.network.datasync.EntityDataManager;
import net.minecraft.particles.IParticleData;
import net.minecraft.particles.ParticleTypes;
import net.minecraft.pathfinding.FlyingPathNavigator;
import net.minecraft.pathfinding.Path;
import net.minecraft.pathfinding.PathNavigator;
import net.minecraft.pathfinding.PathNodeType;
import net.minecraft.pathfinding.PathPoint;
import net.minecraft.potion.EffectInstance;
import net.minecraft.potion.Effects;
import net.minecraft.state.IntegerProperty;
import net.minecraft.state.properties.DoubleBlockHalf;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.Tag;
import net.minecraft.tileentity.BeehiveTileEntity;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityType;
import net.minecraft.util.DamageSource;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Difficulty;
import net.minecraft.world.IWorldReader;
import net.minecraft.world.World;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

public class BeeEntity extends AnimalEntity implements IFlyingAnimal {
   private static final DataParameter<Byte> DATA_FLAGS_ID = EntityDataManager.createKey(BeeEntity.class, DataSerializers.BYTE);
   private static final DataParameter<Integer> ANGER_TIME = EntityDataManager.createKey(BeeEntity.class, DataSerializers.VARINT);
   private String lastHurtBy;
   private float rollAmount;
   private float rollAmountO;
   private int timeSinceSting;
   private int ticksWithoutNectarSinceExitingHive;
   private int stayOutOfHiveCountdown;
   private int numCropsGrownSincePollination;
   private int remainingCooldownBeforeLocatingNewHive = 0;
   private int remainingCooldownBeforeLocatingNewFlower = 0;
   @Nullable
   private BlockPos savedFlowerPos = null;
   @Nullable
   private BlockPos hivePos = null;
   private BeeEntity.PollinateGoal pollinateGoal;
   private BeeEntity.FindBeehiveGoal findBeehiveGoal;
   private BeeEntity.FindFlowerGoal findFlowerGoal;
   private int underWaterTicks;

   public BeeEntity(EntityType<? extends BeeEntity> type, World worldIn) {
      super(type, worldIn);
      this.moveController = new FlyingMovementController(this);
      this.lookController = new BeeEntity.BeeLookController(this);
      this.setPathPriority(PathNodeType.WATER, -1.0F);
      this.setPathPriority(PathNodeType.FENCE, -1.0F);
   }

   protected void registerData() {
      super.registerData();
      this.dataManager.register(DATA_FLAGS_ID, (byte)0);
      this.dataManager.register(ANGER_TIME, 0);
   }

   public float getBlockPathWeight(BlockPos pos, IWorldReader worldIn) {
      return worldIn.getBlockState(pos).isAir() ? 10.0F : 0.0F;
   }

   protected void registerGoals() {
      this.goalSelector.addGoal(0, new BeeEntity.StingGoal(this, (double)1.4F, true));
      this.goalSelector.addGoal(1, new BeeEntity.EnterBeehiveGoal());
      this.goalSelector.addGoal(2, new BreedGoal(this, 1.0D));
      this.goalSelector.addGoal(3, new BeeEntity.BeeTemptGoal(1.25D));
      this.pollinateGoal = new BeeEntity.PollinateGoal();
      this.goalSelector.addGoal(4, this.pollinateGoal);
      this.goalSelector.addGoal(5, new FollowParentGoal(this, 1.25D));
      this.goalSelector.addGoal(5, new BeeEntity.UpdateBeehiveGoal());
      this.findBeehiveGoal = new BeeEntity.FindBeehiveGoal();
      this.goalSelector.addGoal(5, this.findBeehiveGoal);
      this.findFlowerGoal = new BeeEntity.FindFlowerGoal();
      this.goalSelector.addGoal(6, this.findFlowerGoal);
      this.goalSelector.addGoal(7, new BeeEntity.FindPollinationTargetGoal());
      this.goalSelector.addGoal(8, new BeeEntity.WanderGoal());
      this.goalSelector.addGoal(9, new SwimGoal(this));
      this.targetSelector.addGoal(1, (new BeeEntity.AngerGoal(this)).setCallsForHelp(new Class[0]));
      this.targetSelector.addGoal(2, new BeeEntity.AttackPlayerGoal(this));
   }

   public void writeAdditional(CompoundNBT compound) {
      super.writeAdditional(compound);
      if (this.hasHive()) {
         compound.put("HivePos", NBTUtil.writeBlockPos(this.getHivePos()));
      }
      if (this.hasFlower()) {
         compound.put("FlowerPos", NBTUtil.writeBlockPos(this.getFlowerPos()));
      }
      compound.putBoolean("HasNectar", this.hasNectar());
      compound.putBoolean("HasStung", this.hasStung());
      compound.putInt("TicksSincePollination", this.ticksWithoutNectarSinceExitingHive);
      compound.putInt("CannotEnterHiveTicks", this.stayOutOfHiveCountdown);
      compound.putInt("CropsGrownSincePollination", this.numCropsGrownSincePollination);
      compound.putInt("Anger", this.getAnger());
      compound.putString("HurtBy", this.lastHurtBy != null ? this.lastHurtBy : "");
   }

   public void readAdditional(CompoundNBT compound) {
      this.hivePos = compound.contains("HivePos") ? NBTUtil.readBlockPos(compound.getCompound("HivePos")) : null;
      this.savedFlowerPos = compound.contains("FlowerPos") ? NBTUtil.readBlockPos(compound.getCompound("FlowerPos")) : null;
      super.readAdditional(compound);
      this.setHasNectar(compound.getBoolean("HasNectar"));
      this.setHasStung(compound.getBoolean("HasStung"));
      this.setAnger(compound.getInt("Anger"));
      this.ticksWithoutNectarSinceExitingHive = compound.getInt("TicksSincePollination");
      this.stayOutOfHiveCountdown = compound.getInt("CannotEnterHiveTicks");
      this.numCropsGrownSincePollination = compound.getInt("CropsGrownSincePollination");
      String s = compound.getString("HurtBy");
if (!s.isEmpty()) {
   this.lastHurtBy = s;
   for (PlayerEntity playerentity : this.world.getPlayers()) {
      if (playerentity.getUniqueID().toString().equals(s)) {
         this.setRevengeTarget(playerentity);
         this.attackingPlayer = playerentity;
         this.recentlyHit = this.getRevengeTimer();
         break;
      }
   }

   }
}
   public boolean attackEntityAsMob(Entity entityIn) {
      boolean flag = entityIn.attackEntityFrom(DamageSource.causeMobDamage(this), (float)((int)this.getAttribute(SharedMonsterAttributes.ATTACK_DAMAGE).getValue()));
      if (flag) {
         this.applyEnchantments(this, entityIn);
         if (entityIn instanceof LivingEntity) {
            int i = 0;
            if (this.world.getDifficulty() == Difficulty.NORMAL) {
               i = 10;
            } else if (this.world.getDifficulty() == Difficulty.HARD) {
               i = 18;
            }
            if (i > 0) {
               ((LivingEntity)entityIn).addPotionEffect(new EffectInstance(Effects.POISON, i * 20, 0));
            }
         }
         this.setHasStung(true);
         this.setAttackTarget((LivingEntity)null);
         this.playSound(SoundEvents.ENTITY_BEE_STING, 1.0F, 1.0F);
      }
      return flag;
   }

   public void tick() {
      super.tick();
      if (this.hasNectar() && this.getCropsGrownSincePollination() < 10 && this.rand.nextFloat() < 0.05F) {
         for (int i = 0; i < this.rand.nextInt(2) + 1; ++i) {
            this.addParticle(this.world, this.posX - 0.3D, this.posX + 0.3D, this.posZ - 0.3D, this.posZ + 0.3D, this.posY + (double)(this.getHeight() * 0.5F), ParticleTypes.END_ROD);
         }
      }
      this.updateBodyPitch();
   }

   private void addParticle(World worldIn, double minX, double maxX, double minZ, double maxZ, double posY, IParticleData particleData) {
      worldIn.addParticle(particleData, MathHelper.lerp(worldIn.rand.nextDouble(), minX, maxX), posY, MathHelper.lerp(worldIn.rand.nextDouble(), minZ, maxZ), 0.0D, 0.0D, 0.0D);
   }

   private void startMovingTo(BlockPos pos) {
      Vec3d vec3d = new Vec3d(pos);
      int k = 6;
      int l = 8;
      int i1 = (new BlockPos(this)).manhattanDistance(pos);
      if (i1 < 15) {
         k = Math.max(2, i1 / 2);
         l = Math.max(2, i1 / 2);
      }
      Vec3d vec3d1 = RandomPositionGenerator.findRandomTargetBlockTowards(this, k, l, vec3d);
      if (vec3d1 != null) {
         this.navigator.tryMoveToXYZ(vec3d1.x, vec3d1.y, vec3d1.z, 1.0D);
      }
   }

   @Nullable
   public BlockPos getFlowerPos() {
      return this.savedFlowerPos;
   }

   public boolean hasFlower() {
      return this.savedFlowerPos != null;
   }

   public void setFlowerPos(BlockPos pos) {
      this.savedFlowerPos = pos;
   }

   private boolean failedPollinatingTooLong() {
      return this.ticksWithoutNectarSinceExitingHive > 3600;
   }

   private boolean canEnterHive() {
      if (this.stayOutOfHiveCountdown <= 0 && !this.pollinateGoal.isRunning() && !this.hasStung()) {
         boolean flag = this.failedPollinatingTooLong() || this.world.isRaining() || !this.world.isDaytime() || this.hasNectar();
         return flag && !this.isHiveNearFire();
      }
      return false;
   }

   public void setStayOutOfHiveCountdown(int countdown) {
      this.stayOutOfHiveCountdown = countdown;
   }

   @OnlyIn(Dist.CLIENT)
   public float getBodyPitch(float partialTick) {
      return MathHelper.lerp(partialTick, this.rollAmountO, this.rollAmount);
   }

   private void updateBodyPitch() {
      this.rollAmountO = this.rollAmount;
      if (this.isNearTarget()) {
         this.rollAmount = Math.min(1.0F, this.rollAmount + 0.2F);
      } else {
         this.rollAmount = Math.max(0.0F, this.rollAmount - 0.24F);
      }
   }

   public void setRevengeTarget(@Nullable LivingEntity livingBase) {
   super.setRevengeTarget(livingBase);
   if (livingBase != null) {
      this.lastHurtBy = livingBase.getUniqueID().toString();
   }
}

   protected void updateAITasks() {
      boolean flag = this.hasStung();
      if (this.isInWaterOrBubbleColumn()) {
         ++this.underWaterTicks;
      } else {
         this.underWaterTicks = 0;
      }

      if (this.underWaterTicks > 20) {
         this.attackEntityFrom(DamageSource.DROWN, 1.0F);
      }

      if (flag) {
         ++this.timeSinceSting;
         if (this.timeSinceSting % 5 == 0 && this.rand.nextInt(MathHelper.clamp(1200 - this.timeSinceSting, 1, 1200)) == 0) {
            this.attackEntityFrom(DamageSource.GENERIC, this.getHealth());
         }
      }

      if (this.isAngry()) {
         int i = this.getAnger();
         this.setAnger(i - 1);
         LivingEntity livingentity = this.getAttackTarget();
         if (i == 0 && livingentity != null) {
            this.setBeeAttacker(livingentity);
         }
      }

      if (!this.hasNectar()) {
         ++this.ticksWithoutNectarSinceExitingHive;
      }
   }

   public void resetTicksWithoutNectar() {
      this.ticksWithoutNectarSinceExitingHive = 0;
   }

   private boolean isHiveNearFire() {
      if (this.hivePos == null) {
         return false;
      }
      TileEntity tileentity = this.world.getTileEntity(this.hivePos);
      return tileentity instanceof BeehiveTileEntity && ((BeehiveTileEntity)tileentity).isNearFire();
   }

   public boolean isAngry() {
      return this.getAnger() > 0;
   }

   private int getAnger() {
      return this.dataManager.get(ANGER_TIME);
   }

   private void setAnger(int angerTime) {
      this.dataManager.set(ANGER_TIME, angerTime);
   }

   private boolean doesHiveHaveSpace(BlockPos pos) {
      TileEntity tileentity = this.world.getTileEntity(pos);
      return tileentity instanceof BeehiveTileEntity && !((BeehiveTileEntity)tileentity).isFullOfBees();
   }

   public boolean hasHive() {
      return this.hivePos != null;
   }

   @Nullable
   public BlockPos getHivePos() {
      return this.hivePos;
   }

   private int getCropsGrownSincePollination() {
      return this.numCropsGrownSincePollination;
   }

   private void resetCropCounter() {
      this.numCropsGrownSincePollination = 0;
   }

   private void addCropCounter() {
      ++this.numCropsGrownSincePollination;
   }

   public void livingTick() {
      super.livingTick();
      if (!this.world.isRemote) {
         if (this.stayOutOfHiveCountdown > 0) {
            --this.stayOutOfHiveCountdown;
         }
         if (this.remainingCooldownBeforeLocatingNewHive > 0) {
            --this.remainingCooldownBeforeLocatingNewHive;
         }
         if (this.remainingCooldownBeforeLocatingNewFlower > 0) {
            --this.remainingCooldownBeforeLocatingNewFlower;
         }
         boolean flag = this.isAngry() && !this.hasStung() && this.getAttackTarget() != null && this.getAttackTarget().getDistanceSq(this) < 4.0D;
         this.setNearTarget(flag);
         if (this.ticksExisted % 20 == 0 && !this.isHiveValid()) {
            this.hivePos = null;
         }
      }
   }

   private boolean isHiveValid() {
      if (!this.hasHive()) {
         return false;
      }
      TileEntity tileentity = this.world.getTileEntity(this.hivePos);
      return tileentity != null && tileentity.getType() == TileEntityType.BEEHIVE;
   }

   public boolean hasNectar() {
      return this.getBeeFlag(8);
   }

   private void setHasNectar(boolean hasNectar) {
      if (hasNectar) {
         this.resetTicksWithoutNectar();
      }
      this.setBeeFlag(8, hasNectar);
   }

   public boolean hasStung() {
      return this.getBeeFlag(4);
   }

   private void setHasStung(boolean hasStung) {
      this.setBeeFlag(4, hasStung);
   }

   private boolean isNearTarget() {
      return this.getBeeFlag(2);
   }

   private void setNearTarget(boolean nearTarget) {
      this.setBeeFlag(2, nearTarget);
   }

   private boolean isTooFar(BlockPos pos) {
      return !this.isWithinDistance(pos, 48);
   }

   private void setBeeFlag(int flagId, boolean value) {
      if (value) {
         this.dataManager.set(DATA_FLAGS_ID, (byte)(this.dataManager.get(DATA_FLAGS_ID) | flagId));
      } else {
         this.dataManager.set(DATA_FLAGS_ID, (byte)(this.dataManager.get(DATA_FLAGS_ID) & ~flagId));
      }
   }

   private boolean getBeeFlag(int flagId) {
      return (this.dataManager.get(DATA_FLAGS_ID) & flagId) != 0;
   }

   protected void registerAttributes() {
      super.registerAttributes();
      this.getAttributes().registerAttribute(SharedMonsterAttributes.FLYING_SPEED);
      this.getAttribute(SharedMonsterAttributes.MAX_HEALTH).setBaseValue(10.0D);
      this.getAttribute(SharedMonsterAttributes.FLYING_SPEED).setBaseValue((double)0.6F);
      this.getAttribute(SharedMonsterAttributes.MOVEMENT_SPEED).setBaseValue((double)0.3F);
      this.getAttributes().registerAttribute(SharedMonsterAttributes.ATTACK_DAMAGE).setBaseValue(2.0D);
      this.getAttribute(SharedMonsterAttributes.FOLLOW_RANGE).setBaseValue(48.0D);
   }

   protected PathNavigator createNavigator(World worldIn) {
      FlyingPathNavigator flyingpathnavigator = new FlyingPathNavigator(this, worldIn) {
         public boolean canEntityStandOnPos(BlockPos pos) {
            return !this.world.getBlockState(pos.down()).isAir();
         }

         public void tick() {
            if (!BeeEntity.this.pollinateGoal.isRunning()) {
               super.tick();
            }
         }
      };
      flyingpathnavigator.setCanOpenDoors(false);
      flyingpathnavigator.setCanSwim(false);
      flyingpathnavigator.setCanEnterDoors(true);
      return flyingpathnavigator;
   }

   private static boolean isFlowerBlock(BlockState state) {
      Block block = state.getBlock();
      if (block == Blocks.SUNFLOWER) {
         return state.get(DoublePlantBlock.HALF) == DoubleBlockHalf.UPPER;
      }
      return block.isIn(BlockTags.SMALL_FLOWERS) || block == Blocks.LILAC || block == Blocks.ROSE_BUSH || block == Blocks.PEONY;
   }

   public boolean isBreedingItem(ItemStack stack) {
      Block block = Block.getBlockFromItem(stack.getItem());
      return block.isIn(BlockTags.SMALL_FLOWERS) || block == Blocks.SUNFLOWER || block == Blocks.LILAC || block == Blocks.ROSE_BUSH || block == Blocks.PEONY;
   }

   private boolean isFlowers(BlockPos pos) {
      return this.world.isBlockLoaded(pos) && isFlowerBlock(this.world.getBlockState(pos));
   }

   protected void playStepSound(BlockPos pos, BlockState blockIn) {
   }

   protected SoundEvent getAmbientSound() {
      return null;
   }

   protected SoundEvent getHurtSound(DamageSource damageSourceIn) {
      return SoundEvents.ENTITY_BEE_HURT;
   }

   protected SoundEvent getDeathSound() {
      return SoundEvents.ENTITY_BEE_DEATH;
   }

   protected float getSoundVolume() {
      return 0.4F;
   }

   public BeeEntity createChild(AgeableEntity ageable) {
      return EntityType.BEE.create(this.world);
   }

   protected float getStandingEyeHeight(Pose poseIn, EntitySize sizeIn) {
      return sizeIn.height * 0.5F;
   }

   public boolean onLivingFall(float distance, float damageMultiplier) {
      return false;
   }

   protected void updateFallState(double y, boolean onGroundIn, BlockState state, BlockPos pos) {
   }

   protected boolean makeFlySound() {
      return true;
   }

   public void onHoneyDelivered() {
      this.setHasNectar(false);
      this.resetCropCounter();
   }

   public boolean setBeeAttacker(Entity attacker) {
      this.setAnger(400 + this.rand.nextInt(400));
      if (attacker instanceof LivingEntity) {
         this.setRevengeTarget((LivingEntity)attacker);
      }
      return true;
   }

   public boolean attackEntityFrom(DamageSource source, float amount) {
      if (this.isInvulnerableTo(source)) {
         return false;
      } else {
         Entity entity = source.getTrueSource();
         if (!this.world.isRemote && entity instanceof PlayerEntity && !((PlayerEntity)entity).isCreative() && this.canEntityBeSeen(entity) && !this.isAIDisabled()) {
            this.pollinateGoal.cancel();
            this.setBeeAttacker(entity);
         }
         return super.attackEntityFrom(source, amount);
      }
   }

   public CreatureAttribute getCreatureAttribute() {
      return CreatureAttribute.ARTHROPOD;
   }

   protected void handleFluidJump(Tag<Fluid> fluidTag) {
      this.setMotion(this.getMotion().add(0.0D, 0.01D, 0.0D));
   }

   private boolean isWithinDistance(BlockPos pos, int distance) {
      return pos.distanceSq(new BlockPos(this)) <= (double)(distance * distance);
   }

   class AngerGoal extends HurtByTargetGoal {
      AngerGoal(BeeEntity beeIn) {
         super(beeIn);
      }

      protected void setAttackTarget(MobEntity mobIn, LivingEntity targetIn) {
         if (mobIn instanceof BeeEntity && this.goalOwner.canEntityBeSeen(targetIn) && ((BeeEntity)mobIn).setBeeAttacker(targetIn)) {
            mobIn.setAttackTarget(targetIn);
         }
      }
   }

   static class AttackPlayerGoal extends NearestAttackableTargetGoal<PlayerEntity> {
      AttackPlayerGoal(BeeEntity beeIn) {
         super(beeIn, PlayerEntity.class, true);
      }

      public boolean shouldExecute() {
         return this.canSting() && super.shouldExecute();
      }

      public boolean shouldContinueExecuting() {
         boolean flag = this.canSting();
         if (flag && this.goalOwner.getAttackTarget() != null) {
            return super.shouldContinueExecuting();
         } else {
            this.target = null;
            return false;
         }
      }

      private boolean canSting() {
         BeeEntity beeentity = (BeeEntity)this.goalOwner;
         return beeentity.isAngry() && !beeentity.hasStung();
      }
   }

   class BeeLookController extends LookController {
      BeeLookController(MobEntity beeIn) {
         super(beeIn);
      }

      public void tick() {
         if (!BeeEntity.this.isAngry()) {
            super.tick();
         }
      }

      protected boolean func_220680_b() {
         return !BeeEntity.this.pollinateGoal.isRunning();
      }
   }

   class EnterBeehiveGoal extends BeeEntity.PassiveGoal {
      public boolean canBeeStart() {
         if (BeeEntity.this.hasHive() && BeeEntity.this.canEnterHive() && BeeEntity.this.isWithinDistance(BeeEntity.this.hivePos, 2)) {
            TileEntity tileentity = BeeEntity.this.world.getTileEntity(BeeEntity.this.hivePos);
            if (tileentity instanceof BeehiveTileEntity) {
               BeehiveTileEntity beehivetileentity = (BeehiveTileEntity)tileentity;
               if (!beehivetileentity.isFullOfBees()) {
                  return true;
               }
               BeeEntity.this.hivePos = null;
            }
         }
         return false;
      }

      public boolean canBeeContinue() {
         return false;
      }

      public void startExecuting() {
         TileEntity tileentity = BeeEntity.this.world.getTileEntity(BeeEntity.this.hivePos);
         if (tileentity instanceof BeehiveTileEntity) {
            ((BeehiveTileEntity)tileentity).tryEnterHive(BeeEntity.this, BeeEntity.this.hasNectar());
         }
      }
   }

   public class FindBeehiveGoal extends BeeEntity.PassiveGoal {
      private int ticks = BeeEntity.this.world.rand.nextInt(10);
      private final List<BlockPos> possibleHives = Lists.newArrayList();
      @Nullable
      private Path path = null;

      FindBeehiveGoal() {
         this.setMutexFlags(EnumSet.of(Goal.Flag.MOVE));
      }

      public boolean canBeeStart() {
         return BeeEntity.this.hivePos != null && !BeeEntity.this.detachHome() && BeeEntity.this.canEnterHive() && !this.isCloseEnough(BeeEntity.this.hivePos) && BeeEntity.this.world.getBlockState(BeeEntity.this.hivePos).getBlock() instanceof BeehiveBlock;
      }

      public boolean canBeeContinue() {
         return this.canBeeStart();
      }

      public void startExecuting() {
         this.ticks = 0;
         super.startExecuting();
      }

      public void resetTask() {
         this.ticks = 0;
         BeeEntity.this.navigator.clearPath();
      }

      public void tick() {
         if (BeeEntity.this.hivePos != null) {
            ++this.ticks;
            if (this.ticks > 600) {
               this.makeChosenHivePossibleHive();
            } else if (!BeeEntity.this.navigator.noPath()) {
               return;
            } else if (!BeeEntity.this.isWithinDistance(BeeEntity.this.hivePos, 16)) {
               if (BeeEntity.this.isTooFar(BeeEntity.this.hivePos)) {
                  this.reset();
               } else {
                  BeeEntity.this.startMovingTo(BeeEntity.this.hivePos);
               }
            } else {
               boolean flag = this.startMovingToFar(BeeEntity.this.hivePos);
               if (!flag) {
                  this.makeChosenHivePossibleHive();
               } else if (this.path != null && BeeEntity.this.navigator.getPath().isSamePath(this.path)) {
                  this.reset();
               } else {
                  this.path = BeeEntity.this.navigator.getPath();
               }
            }
         }
      }

      private boolean startMovingToFar(BlockPos pos) {
         BeeEntity.this.navigator.tryMoveToXYZ((double)pos.getX(), (double)pos.getY(), (double)pos.getZ(), 1.0D);
         return BeeEntity.this.navigator.getPath() != null;
      }

      private boolean isPossibleHive(BlockPos pos) {
         return this.possibleHives.contains(pos);
      }

      private void addPossibleHives(BlockPos pos) {
         this.possibleHives.add(pos);
         while (this.possibleHives.size() > 3) {
            this.possibleHives.remove(0);
         }
      }

      private void clearPossibleHives() {
         this.possibleHives.clear();
      }

      private void makeChosenHivePossibleHive() {
         if (BeeEntity.this.hivePos != null) {
            this.addPossibleHives(BeeEntity.this.hivePos);
         }
         this.reset();
      }

      private void reset() {
         BeeEntity.this.hivePos = null;
         BeeEntity.this.remainingCooldownBeforeLocatingNewHive = 200;
      }

      private boolean isCloseEnough(BlockPos pos) {
         if (BeeEntity.this.isWithinDistance(pos, 2)) {
            return true;
         } else {
            Path path = BeeEntity.this.navigator.getPath();
            if (path == null) {
               return false;
            }
            PathPoint pathpoint = path.getFinalPathPoint();
            return pathpoint != null && pathpoint.x == pos.getX() && pathpoint.y == pos.getY() && pathpoint.z == pos.getZ() && path.isFinished();
         }
      }
   }

   public class FindFlowerGoal extends BeeEntity.PassiveGoal {
      private int ticks = BeeEntity.this.world.rand.nextInt(10);

      FindFlowerGoal() {
         this.setMutexFlags(EnumSet.of(Goal.Flag.MOVE));
      }

      public boolean canBeeStart() {
         return BeeEntity.this.savedFlowerPos != null && !BeeEntity.this.detachHome() && this.shouldMoveToFlower() && BeeEntity.this.isFlowers(BeeEntity.this.savedFlowerPos) && !BeeEntity.this.isWithinDistance(BeeEntity.this.savedFlowerPos, 2);
      }

      public boolean canBeeContinue() {
         return this.canBeeStart();
      }

      public void startExecuting() {
         this.ticks = 0;
         super.startExecuting();
      }

      public void resetTask() {
         this.ticks = 0;
         BeeEntity.this.navigator.clearPath();
      }

      public void tick() {
         if (BeeEntity.this.savedFlowerPos != null) {
            ++this.ticks;
            if (this.ticks > 600) {
               BeeEntity.this.savedFlowerPos = null;
            } else if (BeeEntity.this.navigator.noPath()) {
               if (BeeEntity.this.isTooFar(BeeEntity.this.savedFlowerPos)) {
                  BeeEntity.this.savedFlowerPos = null;
               } else {
                  BeeEntity.this.startMovingTo(BeeEntity.this.savedFlowerPos);
               }
            }
         }
      }

      private boolean shouldMoveToFlower() {
         return BeeEntity.this.ticksWithoutNectarSinceExitingHive > 2400;
      }
   }

   class FindPollinationTargetGoal extends BeeEntity.PassiveGoal {
      public boolean canBeeStart() {
         if (BeeEntity.this.getCropsGrownSincePollination() >= 10) {
            return false;
         } else if (BeeEntity.this.rand.nextFloat() < 0.3F) {
            return false;
         } else {
            return BeeEntity.this.hasNectar() && BeeEntity.this.isHiveValid();
         }
      }

      public boolean canBeeContinue() {
         return this.canBeeStart();
      }

      public void tick() {
         if (BeeEntity.this.rand.nextInt(30) == 0) {
            for (int i = 1; i <= 2; ++i) {
               BlockPos blockpos = (new BlockPos(BeeEntity.this)).down(i);
               BlockState blockstate = BeeEntity.this.world.getBlockState(blockpos);
               Block block = blockstate.getBlock();
               boolean flag = false;
               IntegerProperty integerproperty = null;
               if (block instanceof CropsBlock) {
                  CropsBlock cropsblock = (CropsBlock)block;
                  if (!cropsblock.isMaxAge(blockstate)) {
                     flag = true;
                     integerproperty = cropsblock.getAgeProperty();
                  }
               } else if (block instanceof StemBlock) {
                  int j = blockstate.get(StemBlock.AGE);
                  if (j < 7) {
                     flag = true;
                     integerproperty = StemBlock.AGE;
                  }
               } else if (block == Blocks.SWEET_BERRY_BUSH) {
                  int k = blockstate.get(SweetBerryBushBlock.AGE);
                  if (k < 3) {
                     flag = true;
                     integerproperty = SweetBerryBushBlock.AGE;
                  }
               }

               if (flag) {
                  BeeEntity.this.world.playEvent(2005, blockpos, 0);
                  BeeEntity.this.world.setBlockState(blockpos, blockstate.with(integerproperty, Integer.valueOf(blockstate.get(integerproperty) + 1)));
                  BeeEntity.this.addCropCounter();
               }
            }
         }
      }
   }

   abstract class PassiveGoal extends Goal {
      public abstract boolean canBeeStart();

      public abstract boolean canBeeContinue();

      public boolean shouldExecute() {
         return this.canBeeStart() && !BeeEntity.this.isAngry();
      }

      public boolean shouldContinueExecuting() {
         return this.canBeeContinue() && !BeeEntity.this.isAngry();
      }
   }

   class PollinateGoal extends BeeEntity.PassiveGoal {
      private final Predicate<BlockState> flowerPredicate = BeeEntity::isFlowerBlock;
      private int pollinationTicks = 0;
      private int lastPollinationTick = 0;
      private boolean running;
      private Vec3d nextTarget;
      private int ticks = 0;

      PollinateGoal() {
         this.setMutexFlags(EnumSet.of(Goal.Flag.MOVE));
      }

      public boolean canBeeStart() {
         if (BeeEntity.this.remainingCooldownBeforeLocatingNewFlower > 0 || BeeEntity.this.hasNectar() || BeeEntity.this.world.isRaining() || BeeEntity.this.rand.nextFloat() < 0.7F) {
            return false;
         } else {
            Optional<BlockPos> optional = this.getFlower();
            if (optional.isPresent()) {
               BeeEntity.this.savedFlowerPos = optional.get();
               BeeEntity.this.navigator.tryMoveToXYZ((double)BeeEntity.this.savedFlowerPos.getX() + 0.5D, (double)BeeEntity.this.savedFlowerPos.getY() + 0.5D, (double)BeeEntity.this.savedFlowerPos.getZ() + 0.5D, (double)1.2F);
               return true;
            }
            return false;
         }
      }

      public boolean canBeeContinue() {
         if (!this.running || !BeeEntity.this.hasFlower() || BeeEntity.this.world.isRaining()) {
            return false;
         } else if (this.completedPollination()) {
            return BeeEntity.this.rand.nextFloat() < 0.2F;
         } else if (BeeEntity.this.ticksExisted % 20 == 0 && !BeeEntity.this.isFlowers(BeeEntity.this.savedFlowerPos)) {
            BeeEntity.this.savedFlowerPos = null;
            return false;
         }
         return true;
      }

      private boolean completedPollination() {
         return this.pollinationTicks > 400;
      }

      private boolean isRunning() {
         return this.running;
      }

      private void cancel() {
         this.running = false;
      }

      public void startExecuting() {
         this.pollinationTicks = 0;
         this.ticks = 0;
         this.lastPollinationTick = 0;
         this.running = true;
         BeeEntity.this.resetTicksWithoutNectar();
      }

      public void resetTask() {
         if (this.completedPollination()) {
            BeeEntity.this.setHasNectar(true);
         }
         this.running = false;
         BeeEntity.this.navigator.clearPath();
         BeeEntity.this.remainingCooldownBeforeLocatingNewFlower = 200;
      }

      public void tick() {
         ++this.ticks;
         if (this.ticks > 600) {
            BeeEntity.this.savedFlowerPos = null;
         } else {
            Vec3d vec3d = (new Vec3d(BeeEntity.this.savedFlowerPos)).add(0.5D, (double)0.6F, 0.5D);
            if (vec3d.distanceTo(BeeEntity.this.getPositionVec()) > 1.0D) {
               this.nextTarget = vec3d;
               this.moveToNextTarget();
            } else {
               if (this.nextTarget == null) {
                  this.nextTarget = vec3d;
               }
               boolean flag = BeeEntity.this.getPositionVec().distanceTo(this.nextTarget) <= 0.1D;
               boolean flag1 = true;
               if (!flag && this.ticks > 600) {
                  BeeEntity.this.savedFlowerPos = null;
               } else {
                  if (flag) {
                     boolean flag2 = BeeEntity.this.rand.nextInt(100) == 0;
                     if (flag2) {
                        this.nextTarget = new Vec3d(vec3d.getX() + (double)this.getRandomOffset(), vec3d.getY(), vec3d.getZ() + (double)this.getRandomOffset());
                        BeeEntity.this.navigator.clearPath();
                     } else {
                        flag1 = false;
                     }
                     BeeEntity.this.getLookController().setLookPosition(vec3d.getX(), vec3d.getY(), vec3d.getZ(), 10.0F, 10.0F);
                  }
                  if (flag1) {
                     this.moveToNextTarget();
                  }
                  ++this.pollinationTicks;
                  if (BeeEntity.this.rand.nextFloat() < 0.05F && this.pollinationTicks > this.lastPollinationTick + 60) {
                     this.lastPollinationTick = this.pollinationTicks;
                     BeeEntity.this.playSound(SoundEvents.ENTITY_BEE_POLLINATE, 1.0F, 1.0F);
                  }
               }
            }
         }
      }

      private void moveToNextTarget() {
         BeeEntity.this.getMoveHelper().setMoveTo(this.nextTarget.getX(), this.nextTarget.getY(), this.nextTarget.getZ(), (double)0.35F);
      }

      private float getRandomOffset() {
         return (BeeEntity.this.rand.nextFloat() * 2.0F - 1.0F) * 0.33333334F;
      }

      private Optional<BlockPos> getFlower() {
         return this.findFlower(this.flowerPredicate, 5.0D);
      }

      private Optional<BlockPos> findFlower(Predicate<BlockState> predicate, double distance) {
         BlockPos blockpos = new BlockPos(BeeEntity.this);
         BlockPos.MutableBlockPos blockpos$mutable = new BlockPos.MutableBlockPos();

         for (int i = 0; (double)i <= distance; i = i > 0 ? -i : 1 - i) {
            for (int j = 0; (double)j < distance; ++j) {
               for (int k = 0; k <= j; k = k > 0 ? -k : 1 - k) {
                  for (int l = k < j && k > -j ? j : 0; l <= j; l = l > 0 ? -l : 1 - l) {
                     blockpos$mutable.setPos(blockpos.getX() + k, blockpos.getY() + i - 1, blockpos.getZ() + l);
                     if (blockpos.withinDistance(blockpos$mutable, distance) && predicate.test(BeeEntity.this.world.getBlockState(blockpos$mutable))) {
                        return Optional.of(blockpos$mutable.toImmutable());
                     }
                  }
               }
            }
         }
         return Optional.empty();
      }
   }

   class StingGoal extends MeleeAttackGoal {
      StingGoal(CreatureEntity creatureIn, double speedIn, boolean useLongMemory) {
         super(creatureIn, speedIn, useLongMemory);
      }

      public boolean shouldExecute() {
         return super.shouldExecute() && BeeEntity.this.isAngry() && !BeeEntity.this.hasStung();
      }

      public boolean shouldContinueExecuting() {
         return super.shouldContinueExecuting() && BeeEntity.this.isAngry() && !BeeEntity.this.hasStung();
      }
   }

   class UpdateBeehiveGoal extends BeeEntity.PassiveGoal {
      public boolean canBeeStart() {
         return BeeEntity.this.remainingCooldownBeforeLocatingNewHive == 0 && !BeeEntity.this.hasHive() && BeeEntity.this.canEnterHive();
      }

      public boolean canBeeContinue() {
         return false;
      }

      public void startExecuting() {
         BeeEntity.this.remainingCooldownBeforeLocatingNewHive = 200;
         List<BlockPos> list = this.getNearbyFreeHives();
         if (!list.isEmpty()) {
            for (BlockPos blockpos : list) {
               if (!BeeEntity.this.findBeehiveGoal.isPossibleHive(blockpos)) {
                  BeeEntity.this.hivePos = blockpos;
                  return;
               }
            }
            BeeEntity.this.findBeehiveGoal.clearPossibleHives();
            BeeEntity.this.hivePos = list.get(0);
         }
      }

      private List<BlockPos> getNearbyFreeHives() {
         BlockPos center = new BlockPos(BeeEntity.this);
         List<BlockPos> hives = Lists.newArrayList();
         for (BlockPos pos : BlockPos.getAllInBoxMutable(center.add(-16, -6, -16), center.add(16, 6, 16))) {
            if (BeeEntity.this.world.getBlockState(pos).getBlock() instanceof BeehiveBlock && BeeEntity.this.doesHiveHaveSpace(pos)) {
               hives.add(pos.toImmutable());
            }
         }
         hives.sort(Comparator.comparingDouble((p) -> p.distanceSq(center)));
         return hives;
      }
   }

   class WanderGoal extends Goal {
      WanderGoal() {
         this.setMutexFlags(EnumSet.of(Goal.Flag.MOVE));
      }

      public boolean shouldExecute() {
         return BeeEntity.this.navigator.noPath() && BeeEntity.this.rand.nextInt(10) == 0;
      }

      public boolean shouldContinueExecuting() {
         return !BeeEntity.this.navigator.noPath();
      }

      public void startExecuting() {
         Vec3d vec3d = this.getRandomLocation();
         if (vec3d != null) {
            BeeEntity.this.navigator.setPath(BeeEntity.this.navigator.getPathToPos(new BlockPos(vec3d), 1), 1.0D);
         }
      }

      @Nullable
      private Vec3d getRandomLocation() {
         Vec3d vec3d;
         if (BeeEntity.this.isHiveValid() && !BeeEntity.this.isWithinDistance(BeeEntity.this.hivePos, 40)) {
            Vec3d vec3d1 = new Vec3d(BeeEntity.this.hivePos);
            vec3d = vec3d1.subtract(BeeEntity.this.getPositionVec()).normalize();
         } else {
            vec3d = BeeEntity.this.getLook(0.0F);
         }
         Vec3d target = BeeEntity.this.getPositionVec().add(vec3d.scale(8.0D));
         Vec3d vec3d2 = RandomPositionGenerator.findRandomTargetBlockTowards(BeeEntity.this, 8, 7, target);
         return vec3d2 != null ? vec3d2 : RandomPositionGenerator.findRandomTarget(BeeEntity.this, 8, 7);
      }
   }
   class BeeTemptGoal extends Goal {
   private final net.minecraft.entity.EntityPredicate targetPredicate = (new net.minecraft.entity.EntityPredicate()).setDistance(10.0D).allowInvulnerable().allowFriendlyFire().setSkipAttackChecks().setLineOfSiteRequired();
   private final double speed;
   private PlayerEntity closestPlayer;
   private int delayTemptCounter;

   BeeTemptGoal(double speedIn) {
      this.speed = speedIn;
      this.setMutexFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
   }

   public boolean shouldExecute() {
      if (this.delayTemptCounter > 0) {
         --this.delayTemptCounter;
         return false;
      } else {
         this.closestPlayer = BeeEntity.this.world.getClosestPlayer(this.targetPredicate, BeeEntity.this);
         if (this.closestPlayer == null) {
            return false;
         } else {
            return BeeEntity.this.isBreedingItem(this.closestPlayer.getHeldItemMainhand()) || BeeEntity.this.isBreedingItem(this.closestPlayer.getHeldItemOffhand());
         }
      }
   }

   public boolean shouldContinueExecuting() {
      return this.shouldExecute();
   }

   public void resetTask() {
      this.closestPlayer = null;
      BeeEntity.this.navigator.clearPath();
      this.delayTemptCounter = 100;
   }

   public void tick() {
      BeeEntity.this.getLookController().setLookPositionWithEntity(this.closestPlayer, (float)(BeeEntity.this.getHorizontalFaceSpeed() + 20), (float)BeeEntity.this.getVerticalFaceSpeed());
      if (BeeEntity.this.getDistanceSq(this.closestPlayer) < 6.25D) {
         BeeEntity.this.navigator.clearPath();
      } else {
         BeeEntity.this.navigator.tryMoveToEntityLiving(this.closestPlayer, this.speed);
      }
   }
}
}