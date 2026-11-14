package org.twcore.client.model;

import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.event.ModelEvent;
import org.slf4j.Logger;
import org.twcore.TWCore;
import org.twcore.api.config.TwConfig;
import org.twcore.client.registry.ClientConfigs;

import java.util.List;

/**
 * 模型加载规则的应用端：把配置里声明的模型规则解析成模型清单，交给 Forge 在模型烘焙前登记。
 *
 * <p>登记只是让模型进入加载队列，避免被当作缺失模型；规则本身如何组合由
 * {@link ModelRuleRegistry} 与实际使用方决定。</p>
 */
public final class ModModelLoader {

    private static final Logger LOGGER = TWCore.LOGGER;

    private ModModelLoader() {
    }

    /**
     * 客户端模型登记阶段：解析配置并登记所有规则产出的模型。
     *
     * @param event Forge 的模型补充登记事件
     */
    public static void onRegisterAdditional(ModelEvent.RegisterAdditional event) {
        // 获取已加载的模型规则配置。权威读取保证非空：若未注册或未加载会抛异常。
        ModelLoadingRulesData data = TwConfig.get(TWCore.MOD_ID, ClientConfigs.MODEL_LOADING_RULES);
        if (data.rules().isEmpty()) {
            return;
        }

        List<ResourceLocation> models = ModelRuleRegistry.getInstance().resolveAll(data.rules());

        // 输出解析错误
        for (String error : ModelRuleRegistry.getInstance().getLastErrors()) {
            LOGGER.warn("[ModelLoadingRules] {}", error);
        }

        for (ResourceLocation model : models) {
            event.register(new ModelResourceLocation(model, "standalone"));
        }
    }
}
