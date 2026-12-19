package org.twcore;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraft.world.level.ChunkPos;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoader;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.twcore.api.TwModManager;
import org.twcore.api.config.TwConfig;
import org.twcore.api.event.TwCoreClientRegisterEvent;
import org.twcore.api.event.TwCoreRegisterEvent;
import org.twcore.blockpile.CubeBlockPileManager;
import org.twcore.blockvolume.BlockVolumeAttachments;
import org.twcore.blockvolume.BlockVolumeManager;
import org.twcore.bodypart.MeleeBodyPartDetector;
import org.twcore.bodypart.PlayerDamageHandler;
import org.twcore.client.model.DefaultModelRules;
import org.twcore.client.model.ModModelLoader;
import org.twcore.client.registry.ClientConfigs;
import org.twcore.config.ConfigManager;
import org.twcore.process.playeraction.PlayerActionFactory;
import org.twcore.process.playeraction.impl.AddContentPlayerAction;
import org.twcore.process.playeraction.impl.AddItemPlayerAction;
import org.twcore.registry.ContainerTypes;
import org.twcore.registry.RegistryInit;

@Mod(TWCore.MOD_ID)
public class TWCore {
    /** Chunk load callbacks can run before the proto-to-full future completes. */
    private static final ConcurrentLinkedQueue<PendingBlockVolumeChunk> PENDING_BLOCK_VOLUME_CHUNKS = new ConcurrentLinkedQueue<>();
    private static final Set<PendingBlockVolumeChunk> QUEUED_BLOCK_VOLUME_CHUNKS = ConcurrentHashMap.newKeySet();

    private record PendingBlockVolumeChunk(ServerLevel level, ChunkPos pos) { }

    public static final String MOD_ID = "tw_core";
    public static final Logger LOGGER = LoggerFactory.getLogger("TW's Core");

    public TWCore() {
        IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();
        modEventBus.addListener(this::onCommonSetup);
        modEventBus.addListener(this::onClientSetup);

        RegistryInit.init(modEventBus);
        modEventBus.addListener(BlockVolumeAttachments::registerCapability);
        MinecraftForge.EVENT_BUS.addGenericListener(LevelChunk.class, BlockVolumeAttachments::attach);
        MinecraftForge.EVENT_BUS.addListener(BlockVolumeAttachments::onLegacyChunkDataLoad);
        MinecraftForge.EVENT_BUS.addListener(BlockVolumeAttachments::onLegacyChunkDataSave);
        register();
        blockVolumeInit();
        cubeBlockPileInit();

        // 杂项
        registerDefaultAction();
        MeleeBodyPartDetector.register();
        PlayerDamageHandler.register();

        LOGGER.info("TW's Core is initializing!");
    }

    public void onCommonSetup(FMLCommonSetupEvent event) {
        ModLoader.get().postEvent(new TwCoreRegisterEvent());

        // 初始化逻辑
        ConfigManager.loadCommon();
        ContainerTypes.initDefaultMappings();
    }

    public void onClientSetup(FMLClientSetupEvent event) {
        // 客户端注册：模型规则类型与客户端配置须在配置加载之前就位
        DefaultModelRules.register();
        ClientConfigs.registerAll(TwConfig.forMod(MOD_ID));
        FMLJavaModLoadingContext.get().getModEventBus().addListener(ModModelLoader::onRegisterAdditional);

        ModLoader.get().postEvent(new TwCoreClientRegisterEvent());

        // 初始化逻辑
        ConfigManager.loadClient();
    }

    /**
     * TW`s Core对自己注册。
     *
     * @see TwModManager
     */
    private void register() {
        TwModManager.IMPL.register(MOD_ID, 4);
    }

    // ==================== 其他注册逻辑 ====================

    /**
     * 方块堆事件注册。
     *
     * @see org.twcore.api.blockpile.CubeBlockPile
     */
    private static void cubeBlockPileInit(){
        MinecraftForge.EVENT_BUS.addListener(CubeBlockPileManager::onWorldStart);
        MinecraftForge.EVENT_BUS.addListener(CubeBlockPileManager::onServerStopping);
    }

    /**
     * 方块体事件注册。
     *
     * @see org.twcore.api.blockvolume.BlockVolume
     */
    private static void blockVolumeInit(){
        // 附加数据表需在模组初始化期间建立，先唤醒静态初始化
        BlockVolumeAttachments.registerAll();
        MinecraftForge.EVENT_BUS.addListener(TWCore::onChunkLoad);
        MinecraftForge.EVENT_BUS.addListener(TWCore::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(TWCore::onServerStopped);
    }

    /**
     * 区块加载时校验其中的方块体记录。
     *
     * @see BlockVolumeManager#onChunkLoad
     */
    private static void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel serverLevel) || !(event.getChunk() instanceof LevelChunk chunk)) {
            return;
        }
        // Do not inspect blocks, query other chunks, or mutate registrations from inside
        // ChunkEvent.Load: Forge fires this while the proto-to-full future is still completing.
        PendingBlockVolumeChunk pending = new PendingBlockVolumeChunk(serverLevel, chunk.getPos());
        if (QUEUED_BLOCK_VOLUME_CHUNKS.add(pending)) {
            PENDING_BLOCK_VOLUME_CHUNKS.add(pending);
        }
    }

    /**
     * Drain only at END phase. Unlike EventLoop.execute/tell, this is guaranteed not to run
     * inline on the ChunkEvent.Load stack; the current server tick has returned from chunk
     * future completion before this callback processes the queued work.
     */
    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        PendingBlockVolumeChunk pending;
        while ((pending = PENDING_BLOCK_VOLUME_CHUNKS.poll()) != null) {
            QUEUED_BLOCK_VOLUME_CHUNKS.remove(pending);
            ServerLevel level = pending.level();
            LevelChunk loaded = level.getChunkSource().getChunkNow(pending.pos().x, pending.pos().z);
            if (loaded == null) {
                // It unloaded before the deferred task ran. A future load event will enqueue it again.
                continue;
            }
            BlockVolumeAttachments.migrateLegacyData(loaded);
            BlockVolumeManager.onChunkLoad(level, loaded);
        }
    }

    /** Drop queued chunk references when a server stops, preventing old worlds being retained. */
    private static void onServerStopped(ServerStoppedEvent event) {
        PENDING_BLOCK_VOLUME_CHUNKS.clear();
        QUEUED_BLOCK_VOLUME_CHUNKS.clear();
    }

    /**
     * 玩家操作类型注册。
     *
     * @see org.twcore.api.process.PlayerAction
     */
    public static void registerDefaultAction() {
        PlayerActionFactory.register(
                AddItemPlayerAction.TYPE,
                AddItemPlayerAction::fromParams,
                context -> AddItemPlayerAction.fromContext(context).orElse(null)
        );
        PlayerActionFactory.register(
                AddContentPlayerAction.TYPE,
                AddContentPlayerAction::fromParams,
                context -> AddContentPlayerAction.fromContext(context).orElse(null)
        );
    }

    public static ResourceLocation createResourceLocation(String nameSpace, String path) {
        return ResourceLocation.fromNamespaceAndPath(nameSpace, path);
    }
}
