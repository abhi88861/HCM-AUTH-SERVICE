package hcm.auth.billing;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * What the client sends to register a payment method. We never see the raw card
 * data — the frontend tokenises with Razorpay Checkout and posts these IDs.
 */
@Data
public class PaymentMethodCaptureRequest {

    /** Razorpay payment_method_id returned by Razorpay Checkout. */
    @NotBlank
    private String razorpayPaymentMethodId;

    /** Razorpay token (alternative to method id, depending on Checkout flow used). */
    private String razorpayToken;
}
