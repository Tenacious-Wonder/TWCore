package org.twcore.api.util;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.tags.DamageTypeTags;

/**
 * <h1>攻击伤害判据</h1>
 * <p>
 * 判断一次伤害是否属于「玩家被攻击」，供需要在受击时出手的逻辑共用，使各方对「算不算被攻击」的
 * 理解一致。
 * </p>
 * <p>
 * 魔法、间接魔法、凋零与龙息不算；有攻击者的伤害算；没有攻击者但属于爆炸、下落铁砧、下落方块与
 * 下落钟乳石的伤害也算，其余（摔落、岩浆、仙人掌、虚空等）不算。
 * </p>
 *
 * @since 1.0.5
 */
public final class CombatDamageFilter {

    private CombatDamageFilter() {
    }

    /**
     * 判断一次伤害是否属于被攻击。
     *
     * @param source 伤害来源
     * @return 属于被攻击返回 {@code true}
     * @since 1.0.5
     */
    public static boolean isAttack(DamageSource source) {
        if (source.is(DamageTypes.MAGIC)
                || source.is(DamageTypes.INDIRECT_MAGIC)
                || source.is(DamageTypes.WITHER)
                || source.is(DamageTypes.DRAGON_BREATH)) {
            return false;
        }

        if (source.getEntity() != null) {
            return true;
        }

        return source.is(DamageTypeTags.IS_EXPLOSION)
                || source.is(DamageTypes.UNATTRIBUTED_FIREBALL)
                || source.is(DamageTypes.FALLING_ANVIL)
                || source.is(DamageTypes.FALLING_BLOCK)
                || source.is(DamageTypes.FALLING_STALACTITE);
    }
}
