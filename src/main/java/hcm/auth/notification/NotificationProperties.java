package hcm.auth.notification;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Data
@Configuration
@ConfigurationProperties(prefix = "notifications")
public class NotificationProperties {

    private String fromName    = "HCM Platform";
    private String fromAddress;

    private Outbox outbox = new Outbox();

    @Data
    public static class Outbox {
        private long pollIntervalMs    = 30_000;
        private int  maxAttempts       = 5;
        private int  retryBaseSeconds  = 60;
        private int  batchSize         = 20;
    }
}
