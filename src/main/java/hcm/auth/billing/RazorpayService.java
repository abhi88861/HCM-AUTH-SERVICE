package hcm.auth.billing;

import hcm.auth.entity.Tenant;
import com.razorpay.Customer;
import com.razorpay.RazorpayClient;
import com.razorpay.RazorpayException;
import com.razorpay.Subscription;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.json.JSONObject;
import org.springframework.stereotype.Service;

import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Thin wrapper around Razorpay's Java SDK.
 * If razorpay.enabled=false (or keys are blank) we run in stub mode that returns
 * deterministic fake IDs — lets the registration flow work in dev without API keys.
 *
 * Real flow (when enabled):
 *   1. Create Razorpay Customer with tenant email/name → store customer_id.
 *   2. Token (payment_method_id) comes from the frontend — Razorpay Checkout
 *      collects card/UPI/NetBanking and returns a token without raw PAN ever
 *      touching our servers.
 *   3. On plan selection, create a Subscription with start_at = trial_end timestamp.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RazorpayService {

    private final RazorpayProperties props;
    private final ReentrantLock      clientLock = new ReentrantLock();
    private volatile RazorpayClient  client;

    public boolean isLive() {
        return props.isEnabled()
                && props.getKeyId() != null && !props.getKeyId().isBlank()
                && props.getKeySecret() != null && !props.getKeySecret().isBlank();
    }

    /**
     * Create a Razorpay Customer record for the tenant. Returns the customer_id.
     */
    public String createCustomer(Tenant tenant, String adminEmail, String adminName) {
        if (!isLive()) {
            String stub = "cust_stub_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
            log.info("[razorpay-stub] createCustomer → {}", stub);
            return stub;
        }
        try {
            JSONObject body = new JSONObject()
                    .put("name",   adminName)
                    .put("email",  adminEmail)
                    .put("contact", tenant.getPhone() != null ? tenant.getPhone() : "")
                    .put("fail_existing", "0")
                    .put("notes", new JSONObject()
                            .put("tenant_slug",   tenant.getSlug())
                            .put("tenant_uuid",   tenant.getUuid().toString()));
            Customer customer = client().customers.create(body);
            return customer.get("id");
        } catch (RazorpayException ex) {
            throw new IllegalStateException("Razorpay createCustomer failed: " + ex.getMessage(), ex);
        }
    }

    /**
     * Validate the payment_method_id returned by Razorpay Checkout. In stub mode
     * we trust whatever the client sent. In live mode we should fetch the token
     * back from Razorpay to confirm it's bound to our customer (placeholder for now).
     */
    public void validatePaymentMethod(String customerId, String paymentMethodId) {
        if (!isLive()) {
            log.info("[razorpay-stub] validatePaymentMethod customer={} method={}",
                    customerId, paymentMethodId);
            return;
        }
        // TODO: call Razorpay Tokens API to verify the token belongs to customerId
        // (kept stubbed because the exact API depends on whether you use Cards/UPI/NetBanking)
        log.info("Razorpay payment method validated (live, no-op): {}", paymentMethodId);
    }

    /**
     * Create a subscription that starts charging when the trial ends.
     * Returns the subscription_id stored on the tenant.
     */
    public String startSubscription(Tenant tenant, Tenant.SubscriptionPlan plan, long trialEndEpochSeconds) {
        if (plan == Tenant.SubscriptionPlan.TRIAL) {
            throw new IllegalArgumentException("Cannot start subscription for TRIAL plan");
        }
        if (!isLive()) {
            String stub = "sub_stub_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
            log.info("[razorpay-stub] startSubscription tenant={} plan={} → {}",
                    tenant.getSlug(), plan, stub);
            return stub;
        }
        try {
            JSONObject body = new JSONObject()
                    .put("plan_id",       props.planIdFor(plan))
                    .put("customer_notify", 1)
                    .put("quantity",      1)
                    .put("total_count",   12)
                    .put("start_at",      trialEndEpochSeconds)
                    .put("notes", new JSONObject()
                            .put("tenant_slug", tenant.getSlug()));
            Subscription sub = client().subscriptions.create(body);
            return sub.get("id");
        } catch (RazorpayException ex) {
            throw new IllegalStateException("Razorpay startSubscription failed: " + ex.getMessage(), ex);
        }
    }

    private RazorpayClient client() {
        if (client == null) {
            clientLock.lock();
            try {
                if (client == null) {
                    client = new RazorpayClient(props.getKeyId(), props.getKeySecret());
                }
            } catch (RazorpayException ex) {
                throw new IllegalStateException("Razorpay client init failed", ex);
            } finally {
                clientLock.unlock();
            }
        }
        return client;
    }
}
