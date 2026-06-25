package hcm.auth.storage;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Data
@Configuration
@ConfigurationProperties(prefix = "storage")
public class StorageProperties {
    private String  endpoint;
    private String  region            = "us-east-1";
    private String  accessKey;
    private String  secretKey;
    private String  bucket            = "hcm-platform";
    private boolean pathStyleAccess   = true;
    private int     signedUrlTtlMinutes = 15;
}
