package net.momirealms.craftengine.s3;

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.async.AsyncRequestBody;
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration;
import software.amazon.awssdk.http.nio.netty.NettyNioAsyncHttpClient;
import software.amazon.awssdk.http.nio.netty.ProxyConfiguration;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3AsyncClient;
import software.amazon.awssdk.services.s3.S3AsyncClientBuilder;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.CompletedPart;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.UploadPartRequest;
import software.amazon.awssdk.services.s3.model.UploadPartResponse;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;

public final class S3Storage implements AutoCloseable {
    private final S3AsyncClient client;
    private final S3Presigner presigner;
    private final GetObjectPresignRequest presignRequest;
    private final HeadObjectRequest headObjectRequest;
    private final String bucket;
    private final String uploadPath;
    private final String cdnUrl;
    private final boolean calculateSha256;
    private final Multipart multipart;

    private S3Storage(
            Builder builder,
            String bucket,
            String uploadPath,
            Duration validity,
            String cdnUrl,
            boolean calculateSha256
    ) {
        this.bucket = bucket;
        this.uploadPath = uploadPath;
        this.cdnUrl = cdnUrl;
        this.calculateSha256 = calculateSha256;
        this.multipart = builder.multipart;
        this.presignRequest = GetObjectPresignRequest.builder()
                .signatureDuration(validity)
                .getObjectRequest(request -> request.bucket(bucket).key(uploadPath))
                .build();
        this.headObjectRequest = HeadObjectRequest.builder().bucket(bucket).key(uploadPath).build();

        this.client = builder.client.httpClientBuilder(builder.http).build();
        this.presigner = builder.presigner.build();
    }

    public CompletableFuture<String> sha1() {
        return this.client.headObject(this.headObjectRequest).thenApply(response -> {
            String sha1 = response.metadata().get("sha1");
            if (sha1 == null) {
                throw new IllegalStateException("S3Host Error: Missing SHA-1 metadata in S3 object");
            }
            return sha1;
        });
    }

    public String downloadUrl() {
        URI signed = this.presigner.presignGetObject(this.presignRequest).httpRequest().getUri();
        if (this.cdnUrl == null || this.cdnUrl.isEmpty()) {
            return signed.toString();
        }
        String query = signed.getRawQuery();
        return this.cdnUrl + signed.getRawPath() + (query == null ? "" : "?" + query);
    }

    public CompletableFuture<Void> upload(Path path, String sha1) throws IOException {
        Map<String, String> metadata = Map.of("sha1", sha1);
        if (this.multipart != null) {
            long size = Files.size(path);
            if (size > this.multipart.partSize()) {
                return this.uploadMultipart(path, size, metadata);
            }
        }

        PutObjectRequest.Builder request = PutObjectRequest.builder()
                .bucket(this.bucket)
                .key(this.uploadPath)
                .metadata(metadata);
        if (this.calculateSha256) {
            request.checksumSHA256(calculateSha256(path));
        }
        return this.client.putObject(request.build(), AsyncRequestBody.fromFile(path)).thenApply(response -> null);
    }

    private CompletableFuture<Void> uploadMultipart(Path path, long size, Map<String, String> metadata) {
        int count = Math.toIntExact(Math.ceilDiv(size, this.multipart.partSize()));
        CompletedPart[] parts = new CompletedPart[count];
        CompletableFuture<?>[] uploads = new CompletableFuture<?>[Math.min(count, this.multipart.maxConcurrency())];
        Arrays.fill(uploads, CompletableFuture.completedFuture(null));
        return this.client.createMultipartUpload(request -> request.bucket(this.bucket).key(this.uploadPath).metadata(metadata))
                .thenCompose(created -> {
                    String uploadId = created.uploadId();
                    // Each chain streams one file range at a time, including retries, without blocking SDK threads.
                    for (int index = 0; index < count; index++) {
                        int slot = index % uploads.length;
                        int part = index;
                        uploads[slot] = uploads[slot]
                                .thenCompose(ignored -> this.uploadPart(path, size, uploadId, part + 1))
                                .thenAccept(completed -> parts[part] = completed);
                    }
                    return CompletableFuture.allOf(uploads)
                            .thenCompose(ignored -> this.client.completeMultipartUpload(request -> request
                                    .bucket(this.bucket)
                                    .key(this.uploadPath)
                                    .uploadId(uploadId)
                                    .multipartUpload(upload -> upload.parts(parts))))
                            .<Void>thenApply(response -> null)
                            .exceptionallyCompose(error -> this.abortMultipartUpload(uploadId, error));
                });
    }

    private CompletableFuture<Void> abortMultipartUpload(String uploadId, Throwable error) {
        return this.client.abortMultipartUpload(request -> request.bucket(this.bucket).key(this.uploadPath).uploadId(uploadId))
                .handle((response, abortError) -> {
                    if (abortError != null) {
                        error.addSuppressed(abortError);
                    }
                    throw new CompletionException("S3Host Error: Multipart upload failed | " + error.getMessage(), error);
                });
    }

    private CompletableFuture<CompletedPart> uploadPart(Path path, long size, String uploadId, int partNumber) {
        long offset = (partNumber - 1L) * this.multipart.partSize();
        long length = Math.min(size - offset, this.multipart.partSize());
        AsyncRequestBody body = AsyncRequestBody.fromFile(file -> file.path(path).position(offset).numBytesToRead(length));
        UploadPartRequest request = UploadPartRequest.builder()
                .bucket(this.bucket)
                .key(this.uploadPath)
                .uploadId(uploadId)
                .partNumber(partNumber)
                .build();
        return this.attemptUploadPart(request, body, 1)
                .thenApply(response -> CompletedPart.builder().partNumber(partNumber).eTag(response.eTag()).build());
    }

    private CompletableFuture<UploadPartResponse> attemptUploadPart(UploadPartRequest request, AsyncRequestBody body, int attempt) {
        return this.client.uploadPart(request, body).exceptionallyCompose(error -> {
            if (attempt >= this.multipart.maxRetries()) {
                return CompletableFuture.failedFuture(error);
            }
            long delay = 1L << Math.min(3, attempt - 1);
            return CompletableFuture.completedFuture(null)
                    .thenComposeAsync(ignored -> this.attemptUploadPart(request, body, attempt + 1), CompletableFuture.delayedExecutor(delay, TimeUnit.SECONDS));
        });
    }

    private static String calculateSha256(Path path) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (DigestInputStream input = new DigestInputStream(Files.newInputStream(path), digest)) {
                input.transferTo(OutputStream.nullOutputStream());
            }
            return Base64.getEncoder().encodeToString(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Failed to calculate SHA256", e);
        }
    }

    @Override
    public void close() {
        try {
            this.client.close();
        } finally {
            this.presigner.close();
        }
    }

    private record Multipart(long partSize, int maxConcurrency, int maxRetries) {
    }

    public static final class Builder {
        private final NettyNioAsyncHttpClient.Builder http = NettyNioAsyncHttpClient.builder();
        private final S3AsyncClientBuilder client;
        private final S3Presigner.Builder presigner;
        private Multipart multipart;

        public Builder(URI endpoint, String region, String accessKeyId, String accessKeySecret, boolean pathStyle) {
            Region awsRegion = Region.of(region);
            StaticCredentialsProvider credentials = StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKeyId, accessKeySecret));
            S3Configuration configuration = S3Configuration.builder().pathStyleAccessEnabled(pathStyle).build();
            this.client = S3AsyncClient.builder()
                    .endpointOverride(endpoint)
                    .region(awsRegion)
                    .credentialsProvider(credentials)
                    .serviceConfiguration(configuration);
            this.presigner = S3Presigner.builder()
                    .endpointOverride(endpoint)
                    .region(awsRegion)
                    .credentialsProvider(credentials)
                    .serviceConfiguration(configuration);
        }

        public void timeouts(int connect, int socket, int apiCall, int apiCallAttempt, int connectionAcquisition) {
            if (connect > 0) {
                this.http.connectionTimeout(Duration.ofSeconds(connect));
            }
            if (socket > 0) {
                Duration timeout = Duration.ofSeconds(socket);
                this.http.readTimeout(timeout).writeTimeout(timeout);
            }
            if (connectionAcquisition > 0) {
                this.http.connectionAcquisitionTimeout(Duration.ofSeconds(connectionAcquisition));
            }
            ClientOverrideConfiguration.Builder overrides = ClientOverrideConfiguration.builder();
            if (apiCall > 0) {
                overrides.apiCallTimeout(Duration.ofSeconds(apiCall));
            }
            if (apiCallAttempt > 0) {
                overrides.apiCallAttemptTimeout(Duration.ofSeconds(apiCallAttempt));
            }
            this.client.overrideConfiguration(overrides.build());
        }

        public void proxy(String host, int port, String scheme, String username, String password) {
            ProxyConfiguration.Builder builder = ProxyConfiguration.builder().host(host).port(port).scheme(scheme);
            if (!username.isEmpty()) {
                builder.username(username);
            }
            if (!password.isEmpty()) {
                builder.password(password);
            }
            this.http.proxyConfiguration(builder.build());
        }

        public void multipart(long partSize, int maxConcurrency, int maxRetries) {
            this.multipart = new Multipart(partSize, maxConcurrency, maxRetries);
        }

        public S3Storage build(String bucket, String uploadPath, Duration validity, String cdnUrl, boolean calculateSha256) {
            return new S3Storage(
                    this,
                    bucket,
                    uploadPath,
                    validity,
                    cdnUrl,
                    calculateSha256
            );
        }
    }
}
