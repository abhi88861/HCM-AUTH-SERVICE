package hcm.auth.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

// ─────────────────────────────────────────────────────────────
// 7. Account Inactive — 403
// ─────────────────────────────────────────────────────────────
@ResponseStatus(HttpStatus.FORBIDDEN)
public class AccountInactiveException extends RuntimeException {
    /**
	 * 
	 */
	private static final long serialVersionUID = 1L;

	public AccountInactiveException(String message) {
        super(message);
    }
}