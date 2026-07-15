package hcm.auth.commons.entity;

/**
 * Lifecycle status of any business row. Per spec section 5.
 * <ul>
 *   <li>{@code ACTIVE} — default, in use.</li>
 *   <li>{@code INACTIVE} — temporarily disabled (e.g. employee on long leave, role retired).</li>
 *   <li>{@code ARCHIVED} — kept for audit/history; not surfaced in active lists.</li>
 *   <li>{@code DELETED} — soft-deleted; usually paired with {@code is_deleted = true}.</li>
 * </ul>
 *
 * Use {@link #isVisible()} as the standard query filter for "rows the user should see today".
 */
public enum EntityStatus {
    ACTIVE,
    INACTIVE,
    ARCHIVED,
    DELETED;

    public boolean isVisible() {
        return this == ACTIVE || this == INACTIVE;
    }
}
