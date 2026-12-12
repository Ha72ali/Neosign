package com.neotecx.neosign.document;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.neotecx.neosign.security.CurrentUserService;
import com.neotecx.neosign.security.TenantAuthorizationService;
import com.neotecx.neosign.workspace.TenantWorkspaceService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Dashboard figures computed from the database. Scope follows the same rules as the
 * document and signing endpoints: users with DOCUMENT_MANAGE see tenant-wide figures;
 * other users see only documents and requests they own or take part in.
 */
@Service
public class DashboardService {

    private static final int RECENT_LIMIT = 5;
    private static final int ACTIVITY_LIMIT = 10;

    private final JdbcTemplate db;
    private final CurrentUserService current;
    private final TenantAuthorizationService auth;
    private final TenantWorkspaceService workspace;

    public DashboardService(JdbcTemplate db, CurrentUserService current,
            TenantAuthorizationService auth, TenantWorkspaceService workspace) {
        this.db = db;
        this.current = current;
        this.auth = auth;
        this.workspace = workspace;
    }

    private boolean hasPermission(Long tenant, Long userId, String permission) {
        try {
            auth.requirePermission(userId, tenant, permission);
            return true;
        } catch (ResponseStatusException denied) {
            return false;
        }
    }

    @Transactional(readOnly = true)
    public Map<String, Object> summary(Long tenant) {
        Long u = current.requireCurrentUserId();
        workspace.getWorkspace(tenant);
        boolean canDocuments = hasPermission(tenant, u, "DOCUMENT_READ");
        boolean canSigning = hasPermission(tenant, u, "SIGNING_REQUEST_READ");
        if (!canDocuments && !canSigning) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied");
        }
        boolean manager = hasPermission(tenant, u, "DOCUMENT_MANAGE");

        // Request scope (alias r) and document scope (alias d), as bound-parameter fragments.
        String requestScope = manager ? "" :
            " AND (r.created_by = ? OR EXISTS (SELECT 1 FROM signing_participants sp"
            + " WHERE sp.request_id = r.id AND sp.tenant_id = r.tenant_id AND sp.user_id = ?))";
        String documentScope = manager ? "" : " AND " + DocumentService.DOCUMENT_ACCESS_SQL;

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("tenantId", tenant);

        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("totalDocuments", canDocuments ? count(
            "SELECT COUNT(*) FROM documents d WHERE d.tenant_id = ? AND d.status = 'ACTIVE'" + documentScope,
            documentArgs(tenant, u, manager)) : 0);
        counts.put("awaitingSignatures", canSigning ? count(
            "SELECT COUNT(*) FROM signing_requests r WHERE r.tenant_id = ? AND r.status = 'SENT'" + requestScope,
            requestArgs(tenant, u, manager)) : 0);
        counts.put("completed", canSigning ? count(
            "SELECT COUNT(*) FROM signing_requests r WHERE r.tenant_id = ? AND r.status = 'COMPLETED'" + requestScope,
            requestArgs(tenant, u, manager)) : 0);
        counts.put("declinedOrCancelled", canSigning ? count(
            "SELECT COUNT(*) FROM signing_requests r WHERE r.tenant_id = ? AND r.status IN ('REJECTED','CANCELLED')" + requestScope,
            requestArgs(tenant, u, manager)) : 0);
        // Action required is always personal: requests where this user must act now.
        counts.put("actionRequired", count(
            "SELECT COUNT(*) FROM signing_participants p JOIN signing_requests r"
            + " ON r.id = p.request_id AND r.tenant_id = p.tenant_id"
            + " WHERE p.tenant_id = ? AND p.user_id = ? AND p.status = 'READY' AND r.status = 'SENT'",
            new Object[] {tenant, u}));
        result.put("counts", counts);

        List<Map<String, Object>> recentDocuments = new ArrayList<>();
        if (canDocuments) {
            recentDocuments = db.queryForList(
                "SELECT d.id, d.title, d.status, d.current_version, v.created_at"
                + " FROM documents d JOIN document_versions v ON v.tenant_id = d.tenant_id"
                + " AND v.document_id = d.id AND v.version_number = d.current_version"
                + " WHERE d.tenant_id = ? AND d.status = 'ACTIVE'" + documentScope
                + " ORDER BY v.created_at DESC LIMIT " + RECENT_LIMIT,
                documentArgs(tenant, u, manager).toArray());
        }
        result.put("recentDocuments", recentDocuments);

        List<Map<String, Object>> progress = new ArrayList<>();
        List<Map<String, Object>> activity = new ArrayList<>();
        if (canSigning) {
            progress = db.queryForList(
                "SELECT r.id, r.title, r.status, COUNT(p.id) AS total_recipients,"
                + " COALESCE(SUM(CASE WHEN p.status = 'COMPLETED' THEN 1 ELSE 0 END), 0) AS completed_recipients"
                + " FROM signing_requests r JOIN signing_participants p"
                + " ON p.request_id = r.id AND p.tenant_id = r.tenant_id"
                + " WHERE r.tenant_id = ?" + requestScope
                + " GROUP BY r.id, r.title, r.status ORDER BY r.id DESC LIMIT " + RECENT_LIMIT,
                requestArgs(tenant, u, manager).toArray());

            activity = db.queryForList(
                "SELECT a.request_id, r.title, a.event_type, a.event_time, a.seq"
                + " FROM signing_audit a JOIN signing_requests r"
                + " ON r.id = a.request_id AND r.tenant_id = a.tenant_id"
                + " WHERE a.tenant_id = ?" + requestScope
                + " ORDER BY a.request_id DESC, a.seq DESC LIMIT " + ACTIVITY_LIMIT,
                requestArgs(tenant, u, manager).toArray());
        }
        result.put("signingProgress", progress);
        result.put("recentActivity", activity);
        return result;
    }

    private long count(String sql, List<Object> args) {
        Long n = db.queryForObject(sql, Long.class, args.toArray());
        return n == null ? 0L : n;
    }

    private long count(String sql, Object[] args) {
        Long n = db.queryForObject(sql, Long.class, args);
        return n == null ? 0L : n;
    }

    private List<Object> documentArgs(Long tenant, Long u, boolean manager) {
        List<Object> args = new ArrayList<>();
        args.add(tenant);
        if (!manager) {
            args.add(u);
            args.add(u);
        }
        return args;
    }

    private List<Object> requestArgs(Long tenant, Long u, boolean manager) {
        List<Object> args = new ArrayList<>();
        args.add(tenant);
        if (!manager) {
            args.add(u);
            args.add(u);
        }
        return args;
    }
}
