package com.signedpaintingscache.gui;

import com.signedpaintingscache.PaintingsCache;
import com.signedpaintingscache.cache.DiskCache;
import com.signedpaintingscache.cache.PaintingFetcher;
import com.signedpaintingscache.config.CacheConfig;
import com.signedpaintingscache.config.ScalingFilter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.Function;

/**
 * Options in four tabs. Edits a copy of the config and applies it once, when the screen closes, because changing
 * the quality rebuilds every loaded painting.
 */
public class CacheConfigScreen extends OptionsMenu<CacheConfig> {
    private static final String K = PaintingsCache.MODID + ".";

    public CacheConfigScreen(Screen parent) {
        super(parent, Component.translatable(K + "title"), PaintingsCache.config().copy(), new CacheConfig());
    }

    @Override
    protected void addPages() {
        CacheConfig c = config;
        page(t("tab.cache"))
                .full().toggle(name("disk_cache"), tip("disk_cache"), o -> o.diskCacheEnabled, (o, v) -> o.diskCacheEnabled = v)
                .needs(() -> c.diskCacheEnabled)
                .choice(name("cache_size"), tip("cache_size"), List.of(256, 512, 1024, 2048, 4096, 0),
                        v -> v == 0 ? t("value.unlimited") : Component.literal(v >= 1024 ? (v / 1024) + " GB" : v + " MB"),
                        o -> o.maxCacheSizeMB, (o, v) -> o.maxCacheSizeMB = v)
                .button(t("button.clear"), t("button.clear.tooltip"), this::clearCache)
                .text(statsText());

        page(t("tab.downloads"))
                .section(t("section.updates"))
                .choice(name("max_age"), tip("max_age"), List.of(1, 7, 30, 90, 365, 0),
                        v -> v == 0 ? t("value.never") : v == 1 ? t("value.day") : t("value.days", v), o -> o.maxAgeDays, (o, v) -> o.maxAgeDays = v)
                .needs(() -> c.maxAgeDays != 0)
                .toggle(name("revalidate"), tip("revalidate"), o -> o.revalidate, (o, v) -> o.revalidate = v)
                .section(t("section.limits"))
                .choice(name("parallel_downloads"), tip("parallel_downloads"), List.of(1, 2, 4, 6, 8),
                        v -> Component.literal(Integer.toString(v)), o -> o.maxConcurrentDownloads, (o, v) -> o.maxConcurrentDownloads = v)
                .choice(name("max_download"), tip("max_download"), List.of(8, 16, 32, 64, 128),
                        v -> Component.literal(v + " MB"), o -> o.maxDownloadMB, (o, v) -> o.maxDownloadMB = v)
                .full().choice(name("retry_failed"), tip("retry_failed"), List.of(0, 1, 5, 15, 60),
                        v -> v == 0 ? t("value.immediately") : t("value.minutes", v), o -> o.failedRetryMinutes, (o, v) -> o.failedRetryMinutes = v);

        page(t("tab.quality"))
                .section(t("section.large_images"))
                .choice(name("max_resolution"), tip("max_resolution"), List.of(0, 4096, 2048, 1024, 512, 256), pixels("value.original"),
                        o -> o.maxImageResolution, (o, v) -> o.maxImageResolution = v)
                .needs(() -> c.maxImageResolution != 0)
                .choice(name("filter"), tip("filter"), List.of(ScalingFilter.values()), v -> Component.translatable(v.translationKey()),
                        o -> o.scalingFilter, (o, v) -> o.scalingFilter = v)
                .needs(() -> c.maxImageResolution != 0)
                .toggle(name("hard_edges"), tip("hard_edges"), o -> o.preserveHardEdges, (o, v) -> o.preserveHardEdges = v)
                .section(t("section.all_paintings"))
                .choice(name("texture_detail"), tip("texture_detail"), List.of(100, 75, 50, 25), v -> Component.literal(v + "%"),
                        o -> o.textureDetailPercent, (o, v) -> o.textureDetailPercent = v)
                .choice(name("max_texture"), tip("max_texture"), List.of(0, 2048, 1024, 512, 256, 128), pixels("value.unlimited"),
                        o -> o.maxTextureSize, (o, v) -> o.maxTextureSize = v);

        page(t("tab.memory"))
                .full().toggle(name("reuse_base"), tip("reuse_base"), o -> o.reuseBaseForUpscales, (o, v) -> o.reuseBaseForUpscales = v)
                .section(t("section.unseen"))
                .full().choice(name("vram_keep"), tip("vram_keep"), List.of(1, 2, 5, 10, 30, -1), minutes(), o -> o.vramKeepMinutes, (o, v) -> o.vramKeepMinutes = v)
                .full().choice(name("ram_keep"), tip("ram_keep"), List.of(5, 15, 30, 60, -1), minutes(), o -> o.ramKeepMinutes, (o, v) -> o.ramKeepMinutes = v);
    }

    @Override
    protected void save() {
        PaintingsCache.apply(config);
    }

    private static Component statsText() {
        DiskCache disk = PaintingsCache.disk();
        PaintingFetcher f = PaintingsCache.fetcher();
        return t("stats", disk.entryCount(), DiskCache.formatBytes(disk.sizeBytes()),
                f.diskHits.get(), f.downloads.get(), f.notModified.get(), f.failures.get());
    }

    private void clearCache(Button button) {
        button.active = false;
        PaintingsCache.workers().execute(() -> {
            PaintingsCache.disk().clear();
            Minecraft client = Minecraft.getInstance();
            client.execute(() -> {
                if (client.gui.screen() == this) rebuildWidgets();
            });
        });
    }

    private static Function<Integer, Component> pixels(String zero) {
        return v -> v == 0 ? t(zero) : Component.literal(v + " px");
    }

    private static Function<Integer, Component> minutes() {
        return v -> v < 0 ? t("value.never") : t("value.minutes", v);
    }

    private static Component t(String key, Object... args) {
        return Component.translatable(K + key, args);
    }

    private static Component name(String key) {
        return t("option." + key);
    }

    private static Component tip(String key) {
        return t("option." + key + ".tooltip");
    }
}
