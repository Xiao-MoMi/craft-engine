package net.momirealms.craftengine.core.pack.host.impl;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Scheduler;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import net.momirealms.craftengine.core.pack.host.ResourcePackDownloadData;
import net.momirealms.craftengine.core.pack.host.ResourcePackHost;
import net.momirealms.craftengine.core.pack.host.ResourcePackHostType;
import net.momirealms.craftengine.core.pack.host.ResourcePackHosts;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.network.NetWorkUser;
import net.momirealms.craftengine.core.util.HashUtils;
import net.momirealms.craftengine.s3.S3Storage;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

public final class S3Host implements ResourcePackHost {
    private final S3Storage storage;
    private final Bandwidth limit;
    private final Cache<UUID, Bucket> userRateLimiters;

    S3Host(S3Storage storage, @Nullable Bandwidth limit) {
        this.storage = storage;
        this.limit = limit;
        this.userRateLimiters = limit == null ? null : Caffeine.newBuilder()
                .scheduler(Scheduler.systemScheduler())
                .expireAfterAccess(10, TimeUnit.MINUTES)
                .build();
    }

    @Override
    public boolean canUpload() {
        return true;
    }

    @Override
    public ResourcePackHostType<S3Host> type() {
        return ResourcePackHosts.S3;
    }

    @Override
    public CompletableFuture<List<ResourcePackDownloadData>> requestResourcePackDownloadLink(NetWorkUser user) {
        if (this.userRateLimiters != null) {
            Bucket bucket = this.userRateLimiters.get(user.uuid(), key -> Bucket.builder().addLimit(this.limit).build());
            if (!bucket.tryConsume(1)) {
                return CompletableFuture.completedFuture(List.of());
            }
        }
        return this.storage.sha1().thenApply(sha1 -> {
            UUID uuid = UUID.nameUUIDFromBytes(sha1.getBytes(StandardCharsets.UTF_8));
            return List.of(new ResourcePackDownloadData(this.storage.downloadUrl(), uuid, sha1));
        });
    }

    @Override
    public CompletableFuture<Void> upload(Path resourcePackPath) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return this.storage.upload(resourcePackPath, HashUtils.sha1(resourcePackPath));
            } catch (IOException e) {
                throw new CompletionException(e);
            }
        }, CraftEngine.instance().scheduler().async()).thenCompose(Function.identity());
    }
}
