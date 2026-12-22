package com.gctn.tinkerstoolupgrade;

import com.gctn.tconstruct.tools.ToolDefinition;
import com.gctn.tconstruct.tools.ToolRanged;
import com.gctn.tconstruct.tools.tools.AntiqueTool;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

@EventBusSubscriber(modid = TinkersToolUpgrade.MOD_ID)
public final class GameplayEvents {
    private static final String DAMAGE_DATA = TinkersToolUpgrade.MOD_ID + ":damage";
    private static final List<PendingAction> ACTIONS = new ArrayList<>();
    private static final List<LivingDeathEvent> DEATHS = new ArrayList<>();
    private static final List<PendingReward> REWARDS = new ArrayList<>();
    private static final Map<LivingEntity, PendingHit> HITS = new IdentityHashMap<>();
    private record PendingAction(ServerPlayer player, ItemStack tool, ServerLevel level, BlockPos pos,
                                 BlockState original, BooleanSupplier succeeded) {}
    private record PendingReward(ServerPlayer player, ItemStack tool, long xp, BooleanSupplier succeeded) {}
    private GameplayEvents() {}

    private static boolean eligible(ServerPlayer player, ItemStack tool) {
        return !player.isCreative() && !player.isSpectator() && Progression.supported(tool) && !Progression.broken(tool);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void breakBlock(BlockEvent.BreakEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player)) { return; }
        ItemStack tool = player.getMainHandItem();
        if (!eligible(player, tool)) { return; }
        BlockState state = event.getState();
        boolean crop = state.getBlock() instanceof CropBlock plant && plant.isMaxAge(state)
                && tool.getItem() instanceof AntiqueTool item
                && (item.definition().action() == ToolDefinition.Action.KAMA || item.definition().action() == ToolDefinition.Action.SCYTHE);
        if (!crop && (!tool.isCorrectToolForDrops(state) || state.getDestroySpeed(player.level(), event.getPos()) <= 0)) { return; }
        ACTIONS.add(new PendingAction(player, tool, player.serverLevel(), event.getPos().immutable(), state, () -> !event.isCanceled()));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void modifyBlock(BlockEvent.BlockToolModificationEvent event) {
        if (event.isSimulated() || !(event.getPlayer() instanceof ServerPlayer player)
                || !eligible(player, event.getHeldItemStack())) { return; }
        if (event.getItemAbility() != ItemAbilities.HOE_TILL && event.getItemAbility() != ItemAbilities.SHOVEL_FLATTEN) { return; }
        ACTIONS.add(new PendingAction(player, event.getHeldItemStack(), player.serverLevel(), event.getPos().immutable(),
                event.getState(), () -> !event.isCanceled() && event.getFinalState() != null
                        && player.serverLevel().getBlockState(event.getPos()).equals(event.getFinalState())));
    }

    @SubscribeEvent
    public static void playerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) { return; }
        // 在发射/受击之前为实际物品分配身份；复制到投射物的数据只能用于定位，绝不直接发奖。
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (Progression.supported(stack) && Progression.identity(stack) == null) { Progression.ensureIdentity(stack); }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void prepareLauncher(PlayerInteractEvent.RightClickItem event) {
        // 新得到的装备可能在第一次背包 tick 前就被使用；确保发射快照也含有身份。
        if (event.getEntity() instanceof ServerPlayer player && eligible(player, event.getItemStack())) {
            Progression.ensureIdentity(event.getItemStack());
        }
    }

    // Post 的伤害已扣除吸收值，但可能超过剩余生命。按实体配对 Pre/Post，
    // 并从外层的生命差值中排除同一目标在本次受击期间受到的嵌套伤害。
    private static final class PendingHit {
        final DamageSource source;
        final float health;
        final PendingHit outer;
        float nestedLoss;

        PendingHit(LivingDamageEvent.Pre event, PendingHit outer) {
            source = event.getSource();
            health = event.getEntity().getHealth();
            this.outer = outer;
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void beforeDamage(LivingDamageEvent.Pre event) {
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide) { return; }
        PendingHit outer = HITS.get(target);
        if (outer != null || target instanceof ServerPlayer || event.getSource().getEntity() instanceof ServerPlayer) {
            HITS.put(target, new PendingHit(event, outer));
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void damage(LivingDamageEvent.Post event) {
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide) { return; }
        PendingHit hit = HITS.get(target);
        if (hit == null || hit.source != event.getSource()) { return; }
        float loss = hit.health - target.getHealth();
        if (hit.outer == null) {
            HITS.remove(target);
        } else {
            HITS.put(target, hit.outer);
            hit.outer.nestedLoss += loss;
        }
        float healthLost = Math.min(event.getNewDamage(), loss - hit.nestedLoss);
        if (!Float.isFinite(event.getNewDamage()) || !Float.isFinite(healthLost)) { return; }
        if (event.getSource().getEntity() instanceof ServerPlayer player
                && event.getSource().getDirectEntity() instanceof AbstractArrow projectile
                && (event.getNewDamage() > 0 || event.getReduction(DamageContainer.Reduction.ABSORPTION) > 0)) {
            projectileDamage(target, player, projectile, healthLost);
        }
        if (healthLost <= 0) { return; }
        if (event.getSource().getEntity() instanceof ServerPlayer player
                && event.getSource().getDirectEntity() == player && event.getSource().is(DamageTypes.PLAYER_ATTACK)) {
            ItemStack tool = player.getMainHandItem();
            if (eligible(player, tool)) {
                recordDamage(target, player, tool, healthLost);
            }
        }
        if (event.getEntity() instanceof ServerPlayer wearer && !wearer.isCreative() && !wearer.isSpectator()) {
            long xp = Math.round(healthLost * LevelingConfig.ARMOR_XP_MULTIPLIER.get());
            for (ItemStack armor : wearer.getArmorSlots()) {
                if (Progression.isArmor(armor)) { Progression.addXp(armor, xp, wearer); }
            }
        }
    }

    private static void recordDamage(LivingEntity target, ServerPlayer player, ItemStack tool, float healthLost) {
        UUID id = Progression.ensureIdentity(tool);
        CompoundTag root = target.getPersistentData().getCompound(DAMAGE_DATA);
        String key = player.getUUID() + "/" + id;
        CompoundTag contribution = root.getCompound(key);
        contribution.putUUID("Player", player.getUUID());
        contribution.putUUID("Tool", id);
        contribution.putDouble("Damage", Math.min(Integer.MAX_VALUE,
                Math.max(0, contribution.getDouble("Damage")) + healthLost));
        root.put(key, contribution);
        target.getPersistentData().put(DAMAGE_DATA, root);
    }

    private static void projectileDamage(LivingEntity target, ServerPlayer player, AbstractArrow projectile, float healthLost) {
        ItemStack launcherSnapshot = ToolRanged.launcherFor(projectile);
        ItemStack launcher = actualTool(player, launcherSnapshot);
        if (eligible(player, launcher) && launcherSnapshot.getItem() instanceof AntiqueTool item && item.isLauncher()
                && projectile.getDeltaMovement().lengthSqr() > .4 * .4) {
            // 与旧版相同：每秒完整蓄力时间奖励 5 XP，向上取整。必须读取发射时的
            // 属性；玩家切换手持、替换部件或升级后均不能改变已发射箭的奖励。
            int drawTicks = ToolRanged.drawTime(item, launcherSnapshot);
            Progression.addXp(launcher, (drawTicks + 3L) / 4, player);
        }
        // 吸收值可以挡下整次命中。弓仍按蓄力时间发奖，弹药只累计实际扣血。
        if (healthLost <= 0) { return; }
        ItemStack ammoSnapshot = ToolRanged.traitsFor(projectile);
        if (ammoSnapshot.getItem() instanceof AntiqueTool ammo && ammo.isAmmo()) {
            ItemStack actualAmmo = actualTool(player, ammoSnapshot);
            if (eligible(player, actualAmmo)) { recordDamage(target, player, actualAmmo, healthLost); }
        }
    }

    private static ItemStack actualTool(ServerPlayer player, ItemStack snapshot) {
        if (!Progression.supported(snapshot)) { return ItemStack.EMPTY; }
        UUID id = Progression.identity(snapshot);
        if (id == null) { return ItemStack.EMPTY; }
        ItemStack actual = findTool(player, id);
        // 旧投射物无来源或身份、装备已移出背包、复制 ID 有歧义时均不猜测目标。
        return actual.getItem() == snapshot.getItem() ? actual : ItemStack.EMPTY;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void shield(LivingShieldBlockEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ItemStack tool = player.getUseItem();
            if (eligible(player, tool)) {
                REWARDS.add(new PendingReward(player, tool, Math.round(event.getOriginalBlockedDamage()),
                        () -> !event.isCanceled() && event.getBlocked() && event.getBlockedDamage() > 0));
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public static void reflected(ProjectileImpactEvent event) {
        if (!(event.getRayTraceResult() instanceof net.minecraft.world.phys.EntityHitResult hit)
                || !(hit.getEntity() instanceof ServerPlayer player) || !player.isBlocking()
                || event.getProjectile().getOwner() == player) { return; }
        ItemStack tool = player.getUseItem();
        if (!eligible(player, tool) || !(tool.getItem() instanceof AntiqueTool item)
                || item.definition().action() != ToolDefinition.Action.BATTLESIGN) { return; }
        double speed = event.getProjectile().getDeltaMovement().length();
        double damage = event.getProjectile() instanceof net.minecraft.world.entity.projectile.AbstractArrow arrow ? arrow.getBaseDamage() * speed : speed;
        REWARDS.add(new PendingReward(player, tool, Math.max(1, Math.round(damage)),
                () -> event.isCanceled() && event.getProjectile().getOwner() == player));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void death(LivingDeathEvent event) {
        if (!event.getEntity().level().isClientSide) { DEATHS.add(event); }
    }

    @SubscribeEvent
    public static void serverTick(ServerTickEvent.Post event) {
        // 原生受击在同一调用内完成，清理其他模组单独发送 Pre 时留下的引用。
        if (!HITS.isEmpty()) { HITS.clear(); }
        // 原生事件是操作前通知。推迟到本 tick 结束，同时检查最终取消状态和世界结果，
        // 防止模拟、领地拒绝、失败操作或后续监听器取消时错误奖励经验。
        List<PendingAction> actions = List.copyOf(ACTIONS);
        ACTIONS.clear();
        for (PendingAction action : actions) {
            if (action.player.hasDisconnected() || action.player.serverLevel() != action.level
                    || !action.level.hasChunkAt(action.pos) || !owns(action.player, action.tool)) { continue; }
            BlockState current = action.level.getBlockState(action.pos);
            if (current.equals(action.original) || !action.succeeded.getAsBoolean()) { continue; }
            Progression.addXp(action.tool, 1, action.player);
        }
        List<PendingReward> rewards = List.copyOf(REWARDS);
        REWARDS.clear();
        for (PendingReward reward : rewards) {
            if (!reward.player.hasDisconnected() && owns(reward.player, reward.tool) && reward.succeeded.getAsBoolean()) {
                Progression.addXp(reward.tool, reward.xp, reward.player);
            }
        }
        List<LivingDeathEvent> deaths = List.copyOf(DEATHS);
        DEATHS.clear();
        for (LivingDeathEvent death : deaths) {
            if (death.isCanceled() || death.getEntity().getHealth() > 0) { continue; }
            CompoundTag root = death.getEntity().getPersistentData().getCompound(DAMAGE_DATA);
            death.getEntity().getPersistentData().remove(DAMAGE_DATA);
            for (String key : root.getAllKeys()) {
                CompoundTag entry = root.getCompound(key);
                if (!entry.hasUUID("Player") || !entry.hasUUID("Tool")) { continue; }
                ServerPlayer player = event.getServer().getPlayerList().getPlayer(entry.getUUID("Player"));
                if (player == null) { continue; }
                ItemStack tool = findTool(player, entry.getUUID("Tool"));
                Progression.addXp(tool, Math.round(entry.getDouble("Damage")), player);
            }
        }
    }

    static ItemStack findTool(ServerPlayer player, UUID id) {
        ItemStack found = ItemStack.EMPTY;
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack candidate = player.getInventory().getItem(slot);
            if (!Progression.supported(candidate) || !id.equals(Progression.identity(candidate))) { continue; }
            // 创造复制等操作可能产生相同 ID。歧义时拒绝，不把一份奖励随机发给另一件装备。
            if (!found.isEmpty()) { return ItemStack.EMPTY; }
            found = candidate;
        }
        return found;
    }

    private static boolean owns(ServerPlayer player, ItemStack tool) {
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            if (player.getInventory().getItem(slot) == tool) { return true; }
        }
        return false;
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        ACTIONS.removeIf(action -> action.player == event.getEntity());
        REWARDS.removeIf(reward -> reward.player == event.getEntity());
    }
    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) { ACTIONS.clear(); DEATHS.clear(); REWARDS.clear(); HITS.clear(); }
}
