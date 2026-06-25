package hcm.auth.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

// ─────────────────────────────────────────────────────────────
// 6. Account Locked — 403
// ─────────────────────────────────────────────────────────────
@ResponseStatus(HttpStatus.FORBIDDEN)
public class AccountLockedException extends RuntimeException {
    /**
	 * 
	 */
	private static final long serialVersionUID = 1L;

	public AccountLockedException(String message) {
        super(message);
    }
}