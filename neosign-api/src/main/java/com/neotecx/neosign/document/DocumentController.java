package com.neotecx.neosign.document;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
@RestController
@RequestMapping("/api/v1/workspaces/{tenantId}/documents")
public class DocumentController {
    @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
    public ResponseEntity<Map<String,String>> uploadError(org.springframework.web.server.ResponseStatusException ex) {
        String reason = ex.getReason();
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message",
            reason == null ? "Document request failed" : reason));
    }
    private final DocumentService service;
    public DocumentController(DocumentService service){this.service=service;}
    @GetMapping public List<Map<String,Object>> list(@PathVariable Long tenantId,@RequestParam(defaultValue="") String search,@RequestParam(defaultValue="ACTIVE") String status,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){return service.list(tenantId,search,status,page,size);}
    @PostMapping @ResponseStatus(HttpStatus.CREATED) public Map<String,Object> create(@PathVariable Long tenantId,@RequestParam String title,@RequestParam(defaultValue="") String description,@RequestParam(required=false) Long departmentId,@RequestParam MultipartFile file){return service.create(tenantId,title,description,departmentId,file);}
    @PostMapping("/{id}/versions") @ResponseStatus(HttpStatus.NO_CONTENT) public void version(@PathVariable Long tenantId,@PathVariable Long id,@RequestParam MultipartFile file){service.version(tenantId,id,file);}
    @GetMapping("/{id}/versions") public List<Map<String,Object>> versions(@PathVariable Long tenantId,@PathVariable Long id){return service.versions(tenantId,id);}
    @GetMapping("/{id}/versions/{version}/download") public ResponseEntity<byte[]> download(@PathVariable Long tenantId,@PathVariable Long id,@PathVariable int version){var d=service.download(tenantId,id,version);return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("X-Content-Type-Options","nosniff").header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename(d.filename(),StandardCharsets.UTF_8).build().toString()).contentType(MediaType.APPLICATION_PDF).body(d.bytes());}
    @PatchMapping("/{id}/status") @ResponseStatus(HttpStatus.NO_CONTENT) public void status(@PathVariable Long tenantId,@PathVariable Long id,@RequestParam String status){service.status(tenantId,id,status);}
}
