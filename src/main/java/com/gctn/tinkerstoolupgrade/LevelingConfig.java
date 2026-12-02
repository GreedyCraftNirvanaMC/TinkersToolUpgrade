package com.gctn.tinkerstoolupgrade;

import com.gctn.tconstruct.TinkersNirvana;
import com.gctn.tconstruct.tools.tools.AntiqueTool;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;

public final class LevelingConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.IntValue BASE_XP;
    public static final ModConfigSpec.DoubleValue MULTIPLIER;
    public static final ModConfigSpec.IntValue MAX_LEVEL;
    public static final ModConfigSpec.IntValue ARMOR_BASE_XP;
    public static final ModConfigSpec.DoubleValue ARMOR_XP_MULTIPLIER;
    public static final ModConfigSpec.BooleanValue MESSAGES;
    public static final ModConfigSpec.BooleanValue SOUNDS;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> ITEM_XP;

    static {
        var builder = new ModConfigSpec.Builder();
        builder.push("general");
        MAX_LEVEL = builder.comment("Maximum level; 0 or -1 means unlimited. Existing rewards are retained.")
                .defineInRange("maximumLevels", -1, -1, Integer.MAX_VALUE);
        MESSAGES = builder.define("levelUpMessages", true);
        SOUNDS = builder.define("levelUpSounds", true);
        builder.pop().push("experience");
        BASE_XP = builder.defineInRange("defaultBaseXp", 500, 1, Integer.MAX_VALUE);
        MULTIPLIER = builder.comment("Cost multiplier after the first upgrade, matching the original minimum of 2.")
                .defineInRange("levelMultiplier", 2.0, 2.0, 100.0);
        ITEM_XP = builder.comment("Per-item first-upgrade costs: namespace:item=positive_integer.")
                .defineListAllowEmpty("baseXpForItems", List.of("tconsnirvana:tools/hammer=4500", "tconsnirvana:tools/excavator=4500",
                        "tconsnirvana:tools/lumberaxe=4500", "tconsnirvana:tools/scythe=4500"), LevelingConfig::validOverride);
        ARMOR_BASE_XP = builder.defineInRange("armorBaseXp", 500, 1, Integer.MAX_VALUE);
        ARMOR_XP_MULTIPLIER = builder.comment("XP per point of actual health damage, awarded to each equipped unbroken armor piece.")
                .defineInRange("armorXpMultiplier", 1.0, 0.0, 1000.0);
        builder.pop();
        SPEC = builder.build();
    }

    private LevelingConfig() {}

    private static boolean validOverride(Object value) {
        if (!(value instanceof String text)) { return false; }
        String[] parts = text.split("=", -1);
        if (parts.length != 2 || ResourceLocation.tryParse(parts[0]) == null) { return false; }
        try { return Integer.parseInt(parts[1]) > 0; }
        catch (NumberFormatException ignored) { return false; }
    }

    public static boolean canLevel(int level) { return MAX_LEVEL.get() <= 0 || level < MAX_LEVEL.get(); }

    public static int baseXp(ItemStack stack) {
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        String id = itemId.toString();
        // 匠魂 1.0.5 迁移了物品命名空间，旧存档的经验配置仍按原物品生效，新 ID 优先。
        String legacyKey = itemId.getNamespace().equals(TinkersNirvana.MODID) && !ModList.get().isLoaded("tconstruct")
                ? "tconstruct:" + itemId.getPath() : null;
        // 旧版默认配置和 README 使用了省略 tools/ 的写法，曾手动填写的完整 ID 优先。
        String legacyShortKey = legacyKey != null && stack.getItem() instanceof AntiqueTool tool
                ? "tconstruct:" + tool.definition().id() : null;
        int legacyCost = 0;
        int legacyShortCost = 0;
        for (String override : ITEM_XP.get()) {
            String[] parts = override.split("=", -1);
            if (parts[0].equals(id)) { return Integer.parseInt(parts[1]); }
            if (legacyCost == 0 && parts[0].equals(legacyKey)) { legacyCost = Integer.parseInt(parts[1]); }
            if (legacyShortCost == 0 && parts[0].equals(legacyShortKey)) { legacyShortCost = Integer.parseInt(parts[1]); }
        }
        if (legacyCost > 0) { return legacyCost; }
        if (legacyShortCost > 0) { return legacyShortCost; }
        return Progression.isArmor(stack) ? ARMOR_BASE_XP.get() : BASE_XP.get();
    }

    public static long requiredXp(int level, ItemStack stack) {
        return ExperienceCost.required(baseXp(stack), MULTIPLIER.get(), Math.max(0, level));
    }
}
