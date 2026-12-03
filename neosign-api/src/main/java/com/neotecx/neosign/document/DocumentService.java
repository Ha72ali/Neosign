package com.neotecx.neosign.document;

import com.neotecx.neosign.security.CurrentUserService;
import com.neotecx.neosign.security.TenantAuthorizationService;
import com.neotecx.neosign.workspace.TenantWorkspaceService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.sql.Statement;

@Service
public class DocumentService {
    private final JdbcTemplate db;
    private final CurrentUserService user;
    private final TenantAuthorizationService auth;
    private final TenantWorkspaceService workspace;
    private final Path root;
    public DocumentService(JdbcTemplate db, CurrentUserService user, TenantAuthorizationService auth,
            TenantWorkspaceService workspace, @Value("${neosign.documents.storage:${user.home}/.neosign/documents}") String root) {
        this.db=db; this.user=user; this.auth=auth; this.workspace=workspace;
        this.root=Path.of(root).toAbsolutePath().normalize();
    }
    private Long authorize(Long tenant, String permission) {
        Long id=user.requireCurrentUserId();
        workspace.getWorkspace(tenant);
        auth.requirePermission(id,tenant,permission);
        return id;
    }
    private ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST,message); }
    private Map<String,Object> document(Long tenant, Long id, boolean lock) {
        var rows=db.queryForList("SELECT * FROM documents WHERE tenant_id=? AND id=?"+(lock?" FOR UPDATE":""),tenant,id);
        if(rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Document not found");
        return rows.get(0);
    }
    @Transactional(readOnly=true)
    public List<Map<String,Object>> list(Long tenant,String search,String status,int page,int size) {
        authorize(tenant,"DOCUMENT_READ");
        if(page<0 || page>100000 || size<1 || size>100 || !Set.of("ACTIVE","ARCHIVED","ALL").contains(status)) throw bad("Invalid filter");
        return db.queryForList("SELECT d.*,v.filename,v.size_bytes,v.sha256 FROM documents d JOIN document_versions v ON v.tenant_id=d.tenant_id AND v.document_id=d.id AND v.version_number=d.current_version WHERE d.tenant_id=? AND (?='ALL' OR d.status=?) AND LOCATE(LOWER(?),LOWER(d.title))>0 ORDER BY d.id DESC LIMIT ? OFFSET ?",tenant,status,status,search,size,(long)page*size);
    }
    @Transactional
    public Map<String,Object> create(Long tenant,String title,String description,Long department,MultipartFile file) {
        Long owner=authorize(tenant,"DOCUMENT_CREATE");
        if(title==null || title.isBlank() || title.length()>200 || description.length()>500) throw bad("Invalid metadata");
        if(department!=null && db.queryForObject("SELECT COUNT(*) FROM departments WHERE tenant_id=? AND id=? AND status='ACTIVE'",Integer.class,tenant,department)==0) throw bad("Invalid department");
        var key=new GeneratedKeyHolder();
        db.update(c->{var s=c.prepareStatement("INSERT INTO documents(tenant_id,department_id,owner_id,title,description) VALUES(?,?,?,?,?)",Statement.RETURN_GENERATED_KEYS); s.setLong(1,tenant); s.setObject(2,department); s.setLong(3,owner); s.setString(4,title.trim()); s.setString(5,description); return s;},key);
        long id=Objects.requireNonNull(key.getKey()).longValue();
        store(tenant,id,1,file);
        return document(tenant,id,false);
    }
    @Transactional
    public void version(Long tenant,Long id,MultipartFile file) {
        authorize(tenant,"DOCUMENT_MANAGE");
        var d=document(tenant,id,true);
        if(!"ACTIVE".equals(d.get("status"))) throw bad("Document is archived");
        int next=((Number)d.get("current_version")).intValue()+1;
        store(tenant,id,next,file);
        db.update("UPDATE documents SET current_version=? WHERE tenant_id=? AND id=?",next,tenant,id);
    }
    private void store(Long tenant,Long id,int version,MultipartFile file) {
        if(file.isEmpty() || file.getSize()>20L*1024*1024) throw bad("PDF must be between 1 byte and 20 MiB");
        String name=Objects.toString(file.getOriginalFilename(),"");
        if(name.length()>255 || !name.toLowerCase(Locale.ROOT).endsWith(".pdf") || name.contains("/") || name.contains("\\") || name.chars().anyMatch(Character::isISOControl)) throw bad("Invalid PDF filename");
        try {
            byte[] bytes=file.getBytes();
            if(bytes.length<5 || !new String(bytes,0,5,java.nio.charset.StandardCharsets.US_ASCII).equals("%PDF-")) throw bad("Invalid PDF header");
            String key=UUID.randomUUID().toString();
            Files.createDirectories(root);
            Path path=root.resolve(key);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
                public void afterCompletion(int status){ if(status==STATUS_ROLLED_BACK) try{Files.deleteIfExists(path);}catch(java.io.IOException ignored){} }
            });
            Files.write(path,bytes,StandardOpenOption.CREATE_NEW);
            String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            db.update("INSERT INTO document_versions(tenant_id,document_id,version_number,filename,storage_key,size_bytes,sha256) VALUES(?,?,?,?,?,?,?)",tenant,id,version,name,key,bytes.length,hash);
        } catch(java.io.IOException | java.security.NoSuchAlgorithmException e){throw new IllegalStateException("Document storage failed",e);}
    }
    @Transactional(readOnly=true)
    public List<Map<String,Object>> versions(Long tenant,Long id){
        authorize(tenant,"DOCUMENT_READ"); document(tenant,id,false);
        return db.queryForList("SELECT version_number,filename,size_bytes,sha256,created_at FROM document_versions WHERE tenant_id=? AND document_id=? ORDER BY version_number DESC",tenant,id);
    }
    public record Download(String filename,byte[] bytes){}
    @Transactional(readOnly=true)
    public Download download(Long tenant,Long id,int version){
        authorize(tenant,"DOCUMENT_READ"); return downloadVerified(tenant,id,version);
    }
    Download downloadVerified(Long tenant,Long id,int version){
        document(tenant,id,false);
        var rows=db.queryForList("SELECT filename,storage_key,sha256 FROM document_versions WHERE tenant_id=? AND document_id=? AND version_number=?",tenant,id,version);
        if(rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Version not found");
        var v=rows.get(0);
        try {
            byte[] bytes=Files.readAllBytes(root.resolve(UUID.fromString(v.get("storage_key").toString()).toString()));
            if(!HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)).equals(v.get("sha256"))) throw new IllegalStateException("Document integrity check failed");
            return new Download(v.get("filename").toString(),bytes);
        }catch(java.io.IOException | java.security.NoSuchAlgorithmException e){throw new IllegalStateException("Document storage unavailable",e);}
    }
    @Transactional
    public void status(Long tenant,Long id,String status){
        authorize(tenant,"DOCUMENT_MANAGE"); document(tenant,id,true);
        if(!Set.of("ACTIVE","ARCHIVED").contains(status)) throw bad("Invalid status");
        db.update("UPDATE documents SET status=? WHERE tenant_id=? AND id=?",status,tenant,id);
    }
}
