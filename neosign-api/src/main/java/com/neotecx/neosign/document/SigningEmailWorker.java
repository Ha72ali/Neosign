package com.neotecx.neosign.document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

@Configuration
@EnableScheduling
@ConditionalOnProperty(name="neosign.email.enabled",havingValue="true")
public class SigningEmailWorker {
 private final JdbcTemplate db;
 private final JavaMailSender mail;
 private final String from;
 public SigningEmailWorker(JdbcTemplate db,JavaMailSender mail,@Value("${neosign.email.from}") String from){this.db=db;this.mail=mail;this.from=from;}
 @Scheduled(fixedDelay=5000)
 public void deliver(){
  for(var row:db.queryForList("SELECT notification_id FROM signing_email_outbox WHERE status='PENDING' AND next_attempt<=CURRENT_TIMESTAMP(6) ORDER BY next_attempt LIMIT 10")){
   long id=((Number)row.get("notification_id")).longValue();
   if(db.update("UPDATE signing_email_outbox SET status='SENDING',attempts=attempts+1 WHERE notification_id=? AND status='PENDING'",id)!=1)continue;
   try{
    var recipients=db.queryForList("SELECT u.email,n.event_type FROM signing_notifications n JOIN users u ON u.id=n.user_id JOIN tenant_memberships m ON m.user_id=u.id AND m.tenant_id=n.tenant_id JOIN tenants t ON t.id=n.tenant_id JOIN signing_requests r ON r.id=n.request_id AND r.tenant_id=n.tenant_id WHERE n.id=? AND u.status='ACTIVE' AND m.status='ACTIVE' AND t.status='ACTIVE' AND (n.event_type NOT IN ('SIGN_READY','APPROVE_READY') OR (r.status='SENT' AND EXISTS(SELECT 1 FROM signing_participants p WHERE p.tenant_id=n.tenant_id AND p.request_id=n.request_id AND p.user_id=n.user_id AND p.status='READY')))",id);
    if(recipients.isEmpty()){db.update("UPDATE signing_email_outbox SET status='SKIPPED' WHERE notification_id=?",id);continue;}
    var recipient=recipients.get(0);
    var message=new SimpleMailMessage();message.setFrom(from);message.setTo(recipient.get("email").toString());message.setSubject("NeoSign notification");message.setText("A signing workflow update is available. Sign in to your NeoSign workspace to review it.");mail.send(message);
    db.update("UPDATE signing_email_outbox SET status='SENT',sent_at=CURRENT_TIMESTAMP(6) WHERE notification_id=?",id);
   }catch(Exception ex){db.update("UPDATE signing_email_outbox SET status=CASE WHEN attempts>=5 THEN 'FAILED' ELSE 'PENDING' END,next_attempt=TIMESTAMPADD(MINUTE,5,CURRENT_TIMESTAMP(6)) WHERE notification_id=?",id);}
  }
 }
}