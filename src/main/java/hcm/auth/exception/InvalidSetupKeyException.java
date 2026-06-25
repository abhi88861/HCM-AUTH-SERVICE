package hcm.auth.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

// ─────────────────────────────────────────────────────────────
// 8. Invalid Setup Key — 403
// ─────────────────────────────────────────────────────────────
@ResponseStatus(HttpStatus.FORBIDDEN)
public class InvalidSetupKeyException extends RuntimeException {
    /**
	 * 
	 */
	private static final long serialVersionUID = 1L;

	public InvalidSetupKeyException(String message) {
        super(message);
    }
}