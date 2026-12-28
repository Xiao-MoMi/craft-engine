package net.momirealms.craftengine.core.pack.host.impl;

import io.github.bucket4j.Bandwidth;
import net.momirealms.craftengine.core.pack.host.ResourcePackHostFactory;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.config.ConfigKeys;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.plugin.config.ConfigValue;
import net.momirealms.craftengine.core.plugin.dependency.Dependencies;
import net.momirealms.craftengine.s3.S3Storage;
import org.jetbrains.annotations.Nullable;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;

public final class S3HostFactory implements ResourcePackHostFactory<S3Host> {
    public static final ResourcePackHostFactory<S3Host> INSTANCE = new S3HostFactory();
    private static final String[] USE_ENVIRONMENT_VARIABLES = ConfigKeys.of("use_environment_variables");
    private static final String[] PATH_STYLE = ConfigKeys.of("path_style");
    private static final String[] ACCESS_KEY_ID = ConfigKeys.of("access_key_id");
    private static final String[] ACCESS_KEY_SECRET = ConfigKeys.of("access_key_secret");
    private static final String[] UPLOAD_PATH = ConfigKeys.of("upload_path");
    private static final String[] DISABLE_CALCULATE_SHA256 = ConfigKeys.of("disable_calculate_sha256");
    private static final String[] RATE_LIMIT = ConfigKeys.of("rate_map", "rate_limit");
    private static final String[] MAX_REQUESTS = ConfigKeys.of("max_requests");
    private static final String[] RESET_INTERVAL = ConfigKeys.of("reset_interval");
    private static final String[] MULTIPART_UPLOAD = ConfigKeys.of("multipart_upload");
    private static final String[] PART_SIZE = ConfigKeys.of("part_size");
    private static final String[] MAX_CONCURRENCY = ConfigKeys.of("max_concurrency");
    private static final String[] MAX_RETRIES = ConfigKeys.of("max_retries");
    private static final String[] API_CALL = ConfigKeys.of("api_call");
    private static final String[] API_CALL_ATTEMPT = ConfigKeys.of("api_call_attempt");
    private static final String[] CONNECTION_ACQUISITION = ConfigKeys.of("connection_acquisition");

    private S3HostFactory() {
    }

    @Override
    public S3Host create(String id, ConfigSection section) {
        loadDependencies();
        boolean useEnv = section.getBoolean(USE_ENVIRONMENT_VARIABLES);
        String accessKeyId = useEnv ? getNonNullEnvironmentVariable(section, "CE_S3_ACCESS_KEY_ID") : section.getNonEmptyString(ACCESS_KEY_ID);
        String accessKeySecret = useEnv ? getNonNullEnvironmentVariable(section, "CE_S3_ACCESS_KEY_SECRET") : section.getNonEmptyString(ACCESS_KEY_SECRET);
        URI endpoint = URI.create(section.getString("protocol", "https") + "://" + section.getNonEmptyString("endpoint"));
        String cdnUrl = section.getValue("cdn", value -> {
            ConfigSection cdn = value.getAsSection();
            String protocol = cdn.getValue("protocol", ConfigValue::getAsNonEmptyString, "https");
            String url = protocol + "://" + cdn.getNonEmptyString("domain");
            return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
        });
        Bandwidth limit = section.getValue(RATE_LIMIT, value -> {
            ConfigSection rate = value.getAsSection();
            int maxRequests = Math.max(rate.getInt(MAX_REQUESTS, 5), 1);
            int resetInterval = Math.max(rate.getInt(RESET_INTERVAL, 20), 1);
            return Bandwidth.builder().capacity(maxRequests).refillGreedy(maxRequests, Duration.ofSeconds(resetInterval)).build();
        });
        String bucket = section.getNonEmptyString("bucket");
        String path = section.getString(UPLOAD_PATH, "craftengine/resource_pack.zip");
        Duration validity = Duration.ofSeconds(section.getInt("validity", 10));
        S3Storage.Builder builder = new S3Storage.Builder(endpoint, section.getString("region", "auto"), accessKeyId, accessKeySecret, section.getBoolean(PATH_STYLE));
        if (Config.enableProxy()) {
            builder.proxy(Config.proxyHost(), Config.proxyPort(), Config.proxyScheme(), Config.proxyUsername(), Config.proxyPassword());
        }
        ConfigValue timeout = section.getValue("timeout");
        if (timeout != null) {
            configureTimeouts(builder, timeout);
        }
        Multipart multipart = multipart(section);
        if (multipart != null) {
            builder.multipart(multipart.partSize(), multipart.maxConcurrency(), multipart.maxRetries());
        }
        S3Storage storage = builder.build(bucket, path, validity, cdnUrl, !section.getBoolean(DISABLE_CALCULATE_SHA256));
        return new S3Host(storage, limit);
    }

    private static void configureTimeouts(S3Storage.Builder builder, ConfigValue value) {
        if (!value.is(Map.class)) {
            int seconds = value.getAsInt(1);
            builder.timeouts(seconds, seconds, seconds, seconds, seconds);
            return;
        }
        ConfigSection section = value.getAsSection();
        int connect = section.getInt("connect", -1);
        int socket = section.getInt("socket", -1);
        int apiCall = section.getInt(API_CALL, 300);
        int attempt = section.getInt(API_CALL_ATTEMPT, -1);
        int acquisition = section.getInt(CONNECTION_ACQUISITION, -1);
        builder.timeouts(connect, socket, apiCall, attempt, acquisition);
    }

    @Nullable
    static Multipart multipart(ConfigSection section) {
        ConfigSection multipart = section.getSection(MULTIPART_UPLOAD);
        if (multipart == null) {
            return null;
        }
        long partSize = multipart.getLong(PART_SIZE);
        int maxConcurrency = multipart.getInt(MAX_CONCURRENCY);
        if (partSize <= 0 || maxConcurrency <= 0) {
            return null;
        }
        int maxRetries = multipart.getValue(MAX_RETRIES, value -> value.getAsInt(1), 3);
        return new Multipart(partSize, maxConcurrency, maxRetries);
    }

    record Multipart(long partSize, int maxConcurrency, int maxRetries) {
    }

    private static void loadDependencies() {
        CraftEngine.instance().dependencyManager().loadDependencies(
                List.of(
                        Dependencies.NETTY_HTTP2,
                        Dependencies.REACTIVE_STREAMS,
                        Dependencies.AMAZON_AWSSDK_S3,
                        Dependencies.AMAZON_AWSSDK_NETTY_NIO_CLIENT,
                        Dependencies.AMAZON_AWSSDK_SDK_CORE,
                        Dependencies.AMAZON_AWSSDK_AUTH,
                        Dependencies.AMAZON_AWSSDK_REGIONS,
                        Dependencies.AMAZON_AWSSDK_IDENTITY_SPI,
                        Dependencies.AMAZON_AWSSDK_HTTP_CLIENT_SPI,
                        Dependencies.AMAZON_AWSSDK_PROTOCOL_CORE,
                        Dependencies.AMAZON_AWSSDK_AWS_XML_PROTOCOL,
                        Dependencies.AMAZON_AWSSDK_JSON_UTILS,
                        Dependencies.AMAZON_AWSSDK_AWS_CORE,
                        Dependencies.AMAZON_AWSSDK_UTILS,
                        Dependencies.AMAZON_AWSSDK_ANNOTATIONS,
                        Dependencies.AMAZON_AWSSDK_CRT_CORE,
                        Dependencies.AMAZON_AWSSDK_CHECKSUMS,
                        Dependencies.AMAZON_EVENTSTREAM,
                        Dependencies.AMAZON_AWSSDK_PROFILES,
                        Dependencies.AMAZON_AWSSDK_RETRIES,
                        Dependencies.AMAZON_AWSSDK_ENDPOINTS_SPI,
                        Dependencies.AMAZON_AWSSDK_ARNS,
                        Dependencies.AMAZON_AWSSDK_AWS_QUERY_PROTOCOL,
                        Dependencies.AMAZON_AWSSDK_HTTP_AUTH_AWS,
                        Dependencies.AMAZON_AWSSDK_HTTP_AUTH_SPI,
                        Dependencies.AMAZON_AWSSDK_HTTP_AUTH,
                        Dependencies.AMAZON_AWSSDK_HTTP_AUTH_AWS_EVENTSTREAM,
                        Dependencies.AMAZON_AWSSDK_CHECKSUMS_SPI,
                        Dependencies.AMAZON_AWSSDK_RETRIES_SPI,
                        Dependencies.AMAZON_AWSSDK_METRICS_SPI,
                        Dependencies.AMAZON_AWSSDK_THIRD_PARTY_JACKSON_CORE
                )
        );
    }
}
