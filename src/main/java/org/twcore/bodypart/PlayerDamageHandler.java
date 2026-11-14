package org.twcore.bodypart;

import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingHurtEvent;

/**
 * 伤害结算事件 {@link org.twcore.api.event.PlayerDamageEvent} 的触发点。
 *
 * <p>挂在 Forge 的 {@link LivingHurtEvent} 上，只处理服务端玩家；订阅方改写后的数值直接
 * 写回事件，成为本次结算使用的伤害。结算过程见 {@link PlayerDamageResolver}。</p>
 *
 * <h2>与 Fabric 端的时机差异</h2>
 * <p>
 * Fabric 端的注入点在护甲与状态效果结算<b>之后</b>、吸收（金心）抵扣<b>之前</b>；
 * Forge 的 {@code LivingHurtEvent} 在护甲结算<b>之前</b>触发。因此订阅方在 Forge 上看到的是
 * 减伤前的数值，{@code adjust} / {@code scale} 作用在这个数值上——这是加载器固有差异，
 * 使用绝对数值（{@code set}）时两端行为一致。
 * </p>
 */
public final class PlayerDamageHandler {

    private PlayerDamageHandler() {
    }

    /**
     * 挂上伤害结算监听。由 TW Core 初始化时调用一次，模组无需调用。
     *
     * @since 1.0.5
     */
    public static void register() {
        MinecraftForge.EVENT_BUS.addListener(PlayerDamageHandler::onLivingHurt);
    }

    /**
     * 伤害即将结算到玩家身上：把数值交给伤害事件，并采用订阅方改写后的结果。
     */
    private static void onLivingHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getAmount() <= 0.0F) {
            return;
        }
        event.setAmount(PlayerDamageResolver.resolve(player, event.getSource(), event.getAmount()));
    }
}
