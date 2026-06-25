package hcm.auth.security;

public class TenantContextHolder {

    private static final ThreadLocal<String> TENANT_ID     = new ThreadLocal<>();
    private static final ThreadLocal<String> TENANT_SCHEMA = new ThreadLocal<>();

    private TenantContextHolder() {}

    public static void setTenantId(String tenantId)         { TENANT_ID.set(tenantId); }
    public static String getTenantId()                       { return TENANT_ID.get(); }

    public static void setTenantSchema(String schemaName)    { TENANT_SCHEMA.set(schemaName); }
    public static String getTenantSchema()                   { return TENANT_SCHEMA.get(); }

    public static boolean hasTenant()                        { return TENANT_ID.get() != null; }

    public static void clear() {
        TENANT_ID.remove();
        TENANT_SCHEMA.remove();
    }
}
