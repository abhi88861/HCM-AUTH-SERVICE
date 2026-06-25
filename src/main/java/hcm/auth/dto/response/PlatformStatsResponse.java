package hcm.auth.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlatformStatsResponse {
    private long totalTenants;
    private long trialTenants;
    private long activeTenants;
    private long pastDueTenants;
    private long suspendedTenants;
    private long cancelledTenants;
    private long expiringInNext7Days;
}
