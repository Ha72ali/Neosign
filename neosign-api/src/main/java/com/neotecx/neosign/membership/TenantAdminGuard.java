package com.neotecx.neosign.membership;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Protects every tenant from losing its last active TENANT_ADMIN.
 *
 * Callers must run inside a transaction. requireRemainingAdmin first locks the tenant row
 * (SELECT ... FOR UPDATE), which serialises concurrent administrator changes for that tenant,
 * and then counts remaining administrators with locking reads so that the decision always uses
 * the latest committed state, not a stale transaction snapshot.
 */
@Component
public class TenantAdminGuard {

    static final String ACTIVE_ADMIN_FROM_WHERE =
        " FROM tenant_memberships m"
        + " JOIN users u ON u.id = m.user_id"
        + " JOIN membership_roles mr ON mr.membership_id = m.id AND mr.tenant_id = m.tenant_id"
        + " JOIN roles r ON r.id = mr.role_id AND r.tenant_id = m.tenant_id"
        + " WHERE m.status = 'ACTIVE' AND u.status = 'ACTIVE' AND r.role_code = 'TENANT_ADMIN'";

    private final JdbcTemplate db;

    public TenantAdminGuard(JdbcTemplate db) {
        this.db = db;
    }

    /** True when the membership is currently an active, enabled tenant administrator. */
    public boolean isActiveTenantAdmin(long membershipId) {
        Integer count = db.queryForObject(
            "SELECT COUNT(*)" + ACTIVE_ADMIN_FROM_WHERE + " AND m.id = ?",
            Integer.class, membershipId);
        return count != null && count > 0;
    }

    /**
     * Fails with 409 unless at least one active tenant administrator remains in the tenant
     * after the given memberships are excluded.
     */
    public void requireRemainingAdmin(long tenantId, Collection<Long> excludedMembershipIds) {
        db.queryForList("SELECT id FROM tenants WHERE id = ? FOR UPDATE", tenantId);

        StringBuilder sql = new StringBuilder("SELECT m.id")
            .append(ACTIVE_ADMIN_FROM_WHERE)
            .append(" AND m.tenant_id = ?");
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        if (!excludedMembershipIds.isEmpty()) {
            sql.append(" AND m.id NOT IN (")
               .append(excludedMembershipIds.stream().map(id -> "?").collect(Collectors.joining(",")))
               .append(")");
            args.addAll(excludedMembershipIds);
        }
        sql.append(" FOR UPDATE");

        List<Long> remaining = db.queryForList(sql.toString(), Long.class, args.toArray());
        if (remaining.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "This change would remove the last active tenant administrator");
        }
    }

    /** Guards disabling or suspending a user: that user must not be the last administrator of any tenant. */
    public void requireUserCanBeDisabled(long userId) {
        List<Long> tenantIds = db.queryForList(
            "SELECT DISTINCT m.tenant_id" + ACTIVE_ADMIN_FROM_WHERE + " AND m.user_id = ? ORDER BY m.tenant_id",
            Long.class, userId);
        for (Long tenantId : tenantIds) {
            List<Long> ownMemberships = db.queryForList(
                "SELECT m.id" + ACTIVE_ADMIN_FROM_WHERE + " AND m.user_id = ? AND m.tenant_id = ?",
                Long.class, userId, tenantId);
            requireRemainingAdmin(tenantId, ownMemberships);
        }
    }
}
