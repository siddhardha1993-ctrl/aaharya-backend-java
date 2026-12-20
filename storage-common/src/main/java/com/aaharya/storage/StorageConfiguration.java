package com.aaharya.storage;
import java.net.URI;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Bean;
import software.amazon.awssdk.auth.credentials.*;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
@AutoConfiguration
public class StorageConfiguration {
    @Bean(destroyMethod="close")
    R2Storage storage(@Value("$" + "{CLOUDFLARE_R2_ENDPOINT:}") String endpoint,
                      @Value("$" + "{CLOUDFLARE_R2_ACCESS_KEY_ID:}") String key,
                      @Value("$" + "{CLOUDFLARE_R2_SECRET_ACCESS_KEY:}") String secret,
                      @Value("$" + "{CLOUDFLARE_R2_BUCKET_NAME:vastramira}") String bucket,
                      @Value("$" + "{CLOUDFLARE_R2_PUBLIC_URL:}") String publicUrl) {
        S3Client client=null;
        if (!endpoint.isBlank() && !key.isBlank() && !secret.isBlank() && !publicUrl.isBlank())
            client=S3Client.builder().endpointOverride(URI.create(endpoint)).region(Region.of("auto"))
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(key,secret)))
                .forcePathStyle(true).build();
        return new R2Storage(client,bucket,publicUrl);
    }
}
