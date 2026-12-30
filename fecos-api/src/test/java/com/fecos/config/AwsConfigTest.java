package com.fecos.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AwsConfigTest {

    @Test
    @DisplayName("both keys blank -> default provider chain (EC2 instance role)")
    void bothBlank_usesDefaultChain() {
        assertThat(AwsConfig.resolveCredentialsProvider("", ""))
                .isInstanceOf(DefaultCredentialsProvider.class);
    }

    @Test
    @DisplayName("both keys null -> default provider chain")
    void bothNull_usesDefaultChain() {
        assertThat(AwsConfig.resolveCredentialsProvider(null, null))
                .isInstanceOf(DefaultCredentialsProvider.class);
    }

    @Test
    @DisplayName("both keys supplied -> static credentials")
    void bothSupplied_usesStaticCredentials() {
        var provider = AwsConfig.resolveCredentialsProvider("AKIAEXAMPLE", "secret123");

        assertThat(provider).isInstanceOf(StaticCredentialsProvider.class);
        var creds = (AwsBasicCredentials) provider.resolveCredentials();
        assertThat(creds.accessKeyId()).isEqualTo("AKIAEXAMPLE");
        assertThat(creds.secretAccessKey()).isEqualTo("secret123");
    }

    @Test
    @DisplayName("only access key supplied -> fails fast")
    void onlyAccessKey_throws() {
        assertThatThrownBy(() -> AwsConfig.resolveCredentialsProvider("AKIAEXAMPLE", ""))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Incomplete AWS credentials");
    }

    @Test
    @DisplayName("only secret key supplied -> fails fast")
    void onlySecretKey_throws() {
        assertThatThrownBy(() -> AwsConfig.resolveCredentialsProvider("  ", "secret123"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Incomplete AWS credentials");
    }
}
