
package com.neotecx.neosign.email;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class SigningMailGate {

    // NeoSign reminder guard v1
    private final JdbcTemplate db;
    private final TransactionTemplate tx;

    public SigningMailGate(
            JdbcTemplate db,
            PlatformTransactionManager manager) {
        this.db = db;
        this.tx = new TransactionTemplate(manager);
        this.tx.setIsolationLevel(
            TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    public void deliver(
            boolean guest,
            long id,
            String token,
            Runnable action) {

        String targetSql = guest
            ? "SELECT tenant_id,request_id FROM signing_invitation_emails "
                + "WHERE id=? AND lock_token=? AND status='SENDING'"
            : "SELECT n.tenant_id,n.request_id FROM signing_email_outbox o "
                + "JOIN signing_notifications n ON n.id=o.notification_id "
                + "WHERE o.notification_id=? AND o.lock_token=? "
                + "AND o.status='SENDING'";

        var targets = db.queryForList(targetSql,id,token);
        if (targets.isEmpty()) return;

        var target = targets.get(0);

        tx.executeWithoutResult(status -> {

            var request = db.queryForList(
                "SELECT id FROM signing_requests WHERE tenant_id=? "
                    + "AND id=? FOR UPDATE",
                target.get("tenant_id"),
                target.get("request_id"));

            if (request.isEmpty()) return;

            String queueSql = guest
                ? "SELECT id FROM signing_invitation_emails "
                    + "WHERE id=? AND lock_token=? AND status='SENDING' "
                    + "FOR UPDATE"
                : "SELECT notification_id FROM signing_email_outbox "
                    + "WHERE notification_id=? AND lock_token=? "
                    + "AND status='SENDING' FOR UPDATE";

            if (!db.queryForList(queueSql,id,token).isEmpty()) {
                action.run();
            }
        });
    }
}
