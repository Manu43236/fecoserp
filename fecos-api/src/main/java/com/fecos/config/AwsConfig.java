package com.fecos.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

@Configuration
public class AwsConfig {

    @Value("${fecos.aws.region}")
    private String region;

    @Value("${fecos.aws.access-key:}")
    private String accessKey;

    @Value("${fecos.aws.secret-key:}")
    private String secretKey;

    @Bean
    public S3Client s3Client() {
        return S3Client.builder()
                .region(Region.of(region))
                .credentialsProvider(resolveCredentialsProvider(accessKey, secretKey))
                .build();
    }

    /**
     * Both keys supplied -> static credentials. Both blank/unset -> default provider
     * chain, so the EC2 instance role is used (no blank credentials are passed to the
     * SDK). Exactly one supplied -> fail fast: half a credential silently falling back
     * to the instance role would hide a misconfiguration.
     */
    static AwsCredentialsProvider resolveCredentialsProvider(String accessKey, String secretKey) {
        boolean hasAccess = accessKey != null && !accessKey.isBlank();
        boolean hasSecret = secretKey != null && !secretKey.isBlank();

        if (hasAccess && hasSecret) {
            return StaticCredentialsProvider.create(
                    AwsBasicCredentials.create(accessKey.trim(), secretKey.trim()));
        }
        if (hasAccess != hasSecret) {
            throw new IllegalStateException(
                    "Incomplete AWS credentials: set both AWS_ACCESS_KEY_ID and AWS_SECRET_ACCESS_KEY, "
                            + "or leave both unset to use the default credentials provider chain (EC2 instance role).");
        }
        return DefaultCredentialsProvider.create();
    }
}
