package com.neotecx.neosign.document;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.neotecx.neosign.invitation.InvitationEmailService;
import com.neotecx.neosign.security.CurrentUserService;
import com.neotecx.neosign.security.TenantAuthorizationService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Read-only endpoints that support the V19 signing screens: delivery capability, a request summary
 * for senders and participants, and the sender's contact list.
 *
 * <p>Access rules: a request summary is visible to its creator and to users with a participant row on
 * a request that has left DRAFT. Drafts are invisible to everyone else. Contacts are scoped to the
 * caller's own requests plus eligible tenant members.</p>
 */
@RestController
@RequestMapping("/api/v1/workspaces/{tenant}/signing")
public class SigningHubController {

    private static final int CONTACT_LIMIT = 200;

    private final JdbcTemplate db;
    private final CurrentUserService current;
    private final TenantAuthorizationService auth;
    private final ObjectMapper json;
    private final InvitationEmailService invitations;

    public SigningHubController(JdbcTemplate db, CurrentUserService current, TenantAuthorizationService auth,
                                ObjectMapper json, InvitationEmailService invitations) {
        this.db = db;
        this.current = current;
        this.auth = auth;
        this.json = json;
        this.invitations = invitations;
    }

    /** Reports whether invitation e-mail is delivered by the server, so the UI never implies a sent e-mail. */
    @GetMapping("/delivery")
    public ResponseEntity<Map<String, Object>> delivery(@PathVariable Long tenant) {
        Long userId = current.requireCurrentUserId();
        auth.requirePermission(userId, tenant, "SIGNING_REQUEST_READ");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(Map.<String, Object>of("emailEnabled", invitations.emailEnabled()));
    }

    @GetMapping("/{id}/summary")
    @Transactional(readOnly = true)
    public ResponseEntity<Map<String, Object>> summary(@PathVariable Long tenant, @PathVariable Long id) {
        Long userId = current.requireCurrentUserId();
        auth.requirePermission(userId, tenant, "SIGNING_REQUEST_READ");

        var rows = db.queryForList(
                "SELECT r.id,r.title,r.status,r.document_id,r.version_number,r.created_by,r.created_at,"
                        + "r.draft_payload,d.title AS document_title "
                        + "FROM signing_requests r JOIN documents d ON d.tenant_id=r.tenant_id AND d.id=r.document_id "
                        + "WHERE r.tenant_id=? AND r.id=?",
                tenant, id);
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Signing request not found");
        }
        Map<String, Object> request = rows.get(0);
        boolean creator = ((Number) request.get("created_by")).longValue() == userId;
        String status = request.get("status").toString();

        if (!creator) {
            if ("DRAFT".equals(status)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Signing request not found");
            }
            Integer participantRows = db.queryForObject(
                    "SELECT COUNT(*) FROM signing_participants WHERE tenant_id=? AND request_id=? AND user_id=?",
                    Integer.class, tenant, id, userId);
            if (participantRows == null || participantRows == 0) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Signing request not found");
            }
        }

        Map<String, String[]> namesByRecipient = recipientNames(request.get("draft_payload"));

        List<Map<String, Object>> participants = new ArrayList<>();
        for (var row : db.queryForList(
                "SELECT p.id,p.user_id,p.guest_email,p.recipient_key,p.action_type,p.routing_order,p.status,p.acted_at "
                        + "FROM signing_participants p WHERE p.tenant_id=? AND p.request_id=? "
                        + "ORDER BY p.routing_order,p.id",
                tenant, id)) {
            String key = String.valueOf(row.get("recipient_key"));
            String[] nameAndEmail = namesByRecipient.getOrDefault(key, new String[] {"", ""});
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", ((Number) row.get("id")).longValue());
            item.put("name", nameAndEmail[0]);
            item.put("email", row.get("guest_email") != null
                    ? row.get("guest_email").toString()
                    : nameAndEmail[1]);
            item.put("kind", row.get("user_id") == null ? "EXTERNAL" : "INTERNAL");
            item.put("action", row.get("action_type").toString());
            item.put("order", ((Number) row.get("routing_order")).intValue());
            item.put("status", row.get("status").toString());
            item.put("actedAt", row.get("acted_at") == null ? "" : row.get("acted_at").toString());
            participants.add(item);
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", ((Number) request.get("id")).longValue());
        out.put("title", request.get("title").toString());
        out.put("status", status);
        out.put("documentId", ((Number) request.get("document_id")).longValue());
        out.put("documentTitle", request.get("document_title").toString());
        out.put("versionNumber", ((Number) request.get("version_number")).intValue());
        out.put("createdAt", request.get("created_at") == null ? "" : request.get("created_at").toString());
        out.put("isCreator", creator);
        out.put("participants", participants);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(out);
    }

    @GetMapping("/contacts")
    @Transactional(readOnly = true)
    public List<Map<String, Object>> contacts(@PathVariable Long tenant) {
        Long userId = current.requireCurrentUserId();
        auth.requirePermission(userId, tenant, "SIGNING_REQUEST_CREATE");

        List<Map<String, Object>> out = new ArrayList<>();
        Set<String> seen = new java.util.HashSet<>();

        var members = db.queryForList(
                "SELECT u.id,u.email,u.full_name FROM users u JOIN tenant_memberships m ON m.user_id=u.id "
                        + "WHERE m.tenant_id=? AND m.status='ACTIVE' AND u.status='ACTIVE' ORDER BY u.email",
                tenant);
        for (var row : members) {
            long memberId = ((Number) row.get("id")).longValue();
            if (!auth.hasPermission(memberId, tenant, "SIGNING_REQUEST_READ")) {
                continue;
            }
            String email = row.get("email").toString();
            seen.add(email.toLowerCase(Locale.ROOT));
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("email", email);
            item.put("name", row.get("full_name") == null ? "" : row.get("full_name").toString());
            item.put("kind", "MEMBER");
            out.add(item);
        }

        for (var row : db.queryForList(
                "SELECT DISTINCT p.guest_email AS email FROM signing_participants p "
                        + "JOIN signing_requests r ON r.tenant_id=p.tenant_id AND r.id=p.request_id "
                        + "WHERE p.tenant_id=? AND r.created_by=? AND p.guest_email IS NOT NULL "
                        + "ORDER BY p.guest_email LIMIT ?",
                tenant, userId, CONTACT_LIMIT)) {
            String email = row.get("email").toString();
            if (!seen.add(email.toLowerCase(Locale.ROOT))) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("email", email);
            item.put("name", "");
            item.put("kind", "EXTERNAL");
            out.add(item);
        }
        return out.size() > CONTACT_LIMIT ? out.subList(0, CONTACT_LIMIT) : out;
    }

    /** Maps recipient key to {name, email} using the draft snapshot stored with the request. */
    private Map<String, String[]> recipientNames(Object payload) {
        Map<String, String[]> names = new HashMap<>();
        if (payload == null) {
            return names;
        }
        try {
            PreparationController.Draft draft = json.readValue(payload.toString(), PreparationController.Draft.class);
            for (PreparationController.Recipient recipient : draft.recipients()) {
                names.put(recipient.id(), new String[] {recipient.name(), recipient.email()});
            }
        } catch (Exception e) {
            throw new IllegalStateException("Signing request draft unreadable", e);
        }
        return names;
    }
}
