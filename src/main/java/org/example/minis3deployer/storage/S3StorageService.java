package org.example.minis3deployer.storage;

import org.example.minis3deployer.config.DeployerProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.BucketLocationConstraint;
import software.amazon.awssdk.services.s3.model.CreateBucketConfiguration;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.Delete;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.ObjectIdentifier;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.S3Object;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Thin wrapper around the S3 SDK for everything the deployer needs. */
@Service
public class S3StorageService {

    private static final Logger log = LoggerFactory.getLogger(S3StorageService.class);

    private final S3Client s3;
    private final DeployerProperties.S3 config;

    public S3StorageService(S3Client s3, DeployerProperties properties) {
        this.s3 = s3;
        this.config = properties.s3();
    }

    public String bucket() {
        return config.bucket();
    }

    /** Returns true if the bucket exists and is reachable with the configured credentials. */
    public boolean bucketReachable() {
        try {
            s3.headBucket(b -> b.bucket(bucket()));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public boolean bucketExists() {
        try {
            s3.headBucket(b -> b.bucket(bucket()));
            return true;
        } catch (NoSuchBucketException e) {
            return false;
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                return false;
            }
            throw e;
        }
    }

    /** Creates the bucket if it vanished (e.g. the local S3 mock was reset) and creation is allowed. */
    public synchronized void ensureBucket() {
        if (!bucketExists()) {
            if (!config.createBucket()) {
                throw new IllegalStateException("S3 bucket '" + bucket() + "' does not exist");
            }
            createBucket();
        }
    }

    public void createBucket() {
        CreateBucketRequest.Builder request = CreateBucketRequest.builder().bucket(bucket());
        // us-east-1 is the default and must NOT be sent as a location constraint.
        if (!Region.US_EAST_1.id().equals(config.region())) {
            request.createBucketConfiguration(CreateBucketConfiguration.builder()
                    .locationConstraint(BucketLocationConstraint.fromValue(config.region()))
                    .build());
        }
        s3.createBucket(request.build());
        log.info("Created S3 bucket '{}'", bucket());
    }

    /**
     * Turns on S3 static website hosting and a public-read bucket policy, so deployments are also
     * reachable directly at the S3 website endpoint. Requires "Block Public Access" to be off.
     */
    public void enableWebsiteHosting() {
        s3.putPublicAccessBlock(b -> b.bucket(bucket()).publicAccessBlockConfiguration(c -> c
                .blockPublicAcls(false).ignorePublicAcls(false)
                .blockPublicPolicy(false).restrictPublicBuckets(false)));
        s3.putBucketWebsite(b -> b.bucket(bucket()).websiteConfiguration(w -> w
                .indexDocument(i -> i.suffix("index.html"))
                .errorDocument(e -> e.key("index.html"))));
        String policy = """
                {"Version":"2012-10-17","Statement":[{"Sid":"PublicRead","Effect":"Allow",\
                "Principal":"*","Action":"s3:GetObject","Resource":"arn:aws:s3:::%s/*"}]}"""
                .formatted(bucket());
        s3.putBucketPolicy(b -> b.bucket(bucket()).policy(policy));
        log.info("Enabled static website hosting on bucket '{}'", bucket());
    }

    public String websiteUrl(String keyPrefix) {
        return "http://" + bucket() + ".s3-website-" + config.region() + ".amazonaws.com/" + keyPrefix;
    }

    public void putFile(String key, Path file, String contentType, String cacheControl) {
        PutObjectRequest request = PutObjectRequest.builder()
                .bucket(bucket())
                .key(key)
                .contentType(contentType)
                .cacheControl(cacheControl)
                .build();
        s3.putObject(request, RequestBody.fromFile(file));
    }

    /** Opens an object for streaming, or empty if it does not exist. Caller must close the stream. */
    public Optional<ResponseInputStream<GetObjectResponse>> getObject(String key, String ifNoneMatch) {
        try {
            GetObjectRequest.Builder request = GetObjectRequest.builder().bucket(bucket()).key(key);
            if (ifNoneMatch != null) {
                request.ifNoneMatch(ifNoneMatch);
            }
            return Optional.of(s3.getObject(request.build()));
        } catch (NoSuchKeyException e) {
            return Optional.empty();
        } catch (S3Exception e) {
            if (e.statusCode() == 404 || e.statusCode() == 403) {
                return Optional.empty();
            }
            if (e.statusCode() == 304) {
                throw new NotModifiedException();
            }
            throw e;
        }
    }

    /** Deletes every object under the prefix. Returns the number of deleted objects. */
    public int deletePrefix(String prefix) {
        int deleted = 0;
        List<ObjectIdentifier> batch = new ArrayList<>();
        for (S3Object object : s3.listObjectsV2Paginator(b -> b.bucket(bucket()).prefix(prefix)).contents()) {
            batch.add(ObjectIdentifier.builder().key(object.key()).build());
            if (batch.size() == 1000) {
                deleted += deleteBatch(batch);
                batch.clear();
            }
        }
        if (!batch.isEmpty()) {
            deleted += deleteBatch(batch);
        }
        return deleted;
    }

    private int deleteBatch(List<ObjectIdentifier> keys) {
        s3.deleteObjects(b -> b.bucket(bucket()).delete(Delete.builder().objects(keys).quiet(true).build()));
        return keys.size();
    }

    /** Signals an HTTP 304 from a conditional GET. */
    public static class NotModifiedException extends RuntimeException {
        public NotModifiedException() {
            super(null, null, false, false);
        }
    }
}
