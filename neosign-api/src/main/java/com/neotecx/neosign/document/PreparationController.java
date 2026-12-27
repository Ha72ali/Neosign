package com.neotecx.neosign.document;
import com.neotecx.neosign.security.*;
import com.neotecx.neosign.platform.PlatformAuthorizationService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.util.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;

@RestController
public class PreparationController {
 private final JdbcTemplate db; private final CurrentUserService user; private final TenantAuthorizationService auth;
 private final PlatformAuthorizationService platform; private final DocumentService documents; private final ObjectMapper json;
 public PreparationController(JdbcTemplate db, CurrentUserService user, TenantAuthorizationService auth, PlatformAuthorizationService platform, DocumentService documents, ObjectMapper json){this.db=db;this.user=user;this.auth=auth;this.platform=platform;this.documents=documents;this.json=json;}
 public record Recipient(String id,String name,String email){}
 public record Field(String id,String recipientId,String type,int page,double x,double y,double width,double height,boolean required){}
 public record Draft(int revision,List<Recipient> recipients,List<Field> fields){}
 private static final String PATH="/api/v1/workspaces/{tenant}/documents/{id}/versions/{version}/draft";
 private Long authorize(Long tenant){Long u=user.requireCurrentUserId(); for(String p:List.of("DOCUMENT_READ","DOCUMENT_MANAGE","SIGNING_REQUEST_CREATE"))auth.requirePermission(u,tenant,p);return u;}
 private void check(boolean ok,String message){if(!ok)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,message);}
 private void active(Long tenant,Long id,int version,boolean lock){var rows=db.queryForList("SELECT status FROM documents WHERE tenant_id=? AND id=?"+(lock?" FOR UPDATE":""),tenant,id);if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Document not found");check("ACTIVE".equals(rows.get(0).get("status")),"Document archived");check(db.queryForObject("SELECT COUNT(*) FROM document_versions WHERE tenant_id=? AND document_id=? AND version_number=?",Integer.class,tenant,id,version)==1,"Version not found");}
 private Draft read(Long tenant,Long id,int version){var rows=db.queryForList("SELECT payload,revision FROM preparation_drafts WHERE tenant_id=? AND document_id=? AND version_number=?",tenant,id,version);if(rows.isEmpty())return new Draft(0,List.of(),List.of());try{return json.readValue(rows.get(0).get("payload").toString(),Draft.class);}catch(Exception e){throw new IllegalStateException("Draft unreadable",e);}}
 @GetMapping(PATH) @Transactional(readOnly=true) public Draft get(@PathVariable Long tenant,@PathVariable Long id,@PathVariable int version){authorize(tenant);active(tenant,id,version,false);return read(tenant,id,version);}
 @PutMapping(PATH) @Transactional public Draft save(@PathVariable Long tenant,@PathVariable Long id,@PathVariable int version,@RequestBody Draft draft){Long u=authorize(tenant);active(tenant,id,version,true);Draft old=read(tenant,id,version);if(draft.revision()!=old.revision())throw new ResponseStatusException(HttpStatus.CONFLICT,"Draft changed; reopen before saving");
 check(draft.recipients()!=null&&draft.fields()!=null&&draft.recipients().size()<=50&&draft.fields().size()<=500,"Draft limits exceeded");
 Set<String> recipients=new HashSet<>(),emails=new HashSet<>(),ids=new HashSet<>();
 for(Recipient r:draft.recipients()){check(r!=null&&valid(r.id(),64)&&valid(r.name(),150)&&valid(r.email(),254)&&r.email().matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")&&recipients.add(r.id())&&emails.add(r.email().trim().toLowerCase(Locale.ROOT)),"Invalid or duplicate recipient");}
 int pages;try(PDDocument pdf=Loader.loadPDF(documents.download(tenant,id,version).bytes())){pages=pdf.getNumberOfPages();}catch(java.io.IOException e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"PDF cannot be prepared",e);}
 for(Field f:draft.fields()){check(f!=null&&valid(f.id(),64)&&ids.add(f.id())&&recipients.contains(f.recipientId())&&f.type()!=null&&Set.of("SIGNATURE","INITIALS","NAME","DATE","TEXT","CHECKBOX","COMPANY","JOB_TITLE").contains(f.type())&&f.page()>=1&&f.page()<=pages&&f.x()>=0&&f.y()>=0&&f.width()>=.01&&f.height()>=.01&&f.x()+f.width()<=1.000000001&&f.y()+f.height()<=1.000000001,"Invalid field placement");}
 // The stamp is inside the reserved field bounds. Do not let a second field cover it.
 for (Field signature : draft.fields()) {
     if (!Set.of("SIGNATURE","INITIALS").contains(signature.type())) continue;
     for (Field other : draft.fields()) {
         if (other == signature || other.page()!=signature.page()) continue;
         check(signature.x()+signature.width()<=other.x()+1e-8 || other.x()+other.width()<=signature.x()+1e-8
             || signature.y()+signature.height()<=other.y()+1e-8 || other.y()+other.height()<=signature.y()+1e-8,
             "Signature boxes and timestamps must not overlap another field");
     }
 }
 Draft next=new Draft(old.revision()+1,draft.recipients(),draft.fields());try{db.update("INSERT INTO preparation_drafts(tenant_id,document_id,version_number,payload,revision,updated_by) VALUES(?,?,?,?,?,?) ON DUPLICATE KEY UPDATE payload=?,revision=?,updated_by=?",tenant,id,version,json.writeValueAsString(next),next.revision(),u,json.writeValueAsString(next),next.revision(),u);}catch(com.fasterxml.jackson.core.JsonProcessingException e){throw new IllegalStateException(e);}return next;}
 private boolean valid(String s,int max){return s!=null&&!s.isBlank()&&s.length()<=max;}
 @GetMapping("/api/v1/platform/document-count") public Map<String,Long> count(){platform.requirePlatformAdmin();return Map.of("count",db.queryForObject("SELECT COUNT(*) FROM documents",Long.class));}
}