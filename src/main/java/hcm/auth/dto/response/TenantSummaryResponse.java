package hcm.auth.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class TenantSummaryResponse {
    private String id;
    private String name;
    private String slug;
    private String subdomain;
    private String brandedUrl;
    private String email;
    private String status;
    private String plan;
    private Integer employeeCount;
    private Integer maxEmployees;
    private LocalDateTime trialEndsAt;
    private LocalDateTime paidUntil;
    private String paymentMethodStatus;
    private LocalDateTime createdAt;
}
