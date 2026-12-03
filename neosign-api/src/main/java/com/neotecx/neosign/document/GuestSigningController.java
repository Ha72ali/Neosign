package com.neotecx.neosign.document;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import java.util.Map;
@RestController
@RequestMapping("/api/v1/guest-sign")
public class GuestSigningController {
 private final SigningWorkflowController workflow;
 public GuestSigningController(SigningWorkflowController workflow){this.workflow=workflow;}
 @PostMapping("/review") public ResponseEntity<Map<String,Object>> review(@RequestBody SigningWorkflowController.GuestInput b){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(workflow.guestReview(b));}
 @PostMapping("/pdf") public ResponseEntity<byte[]> pdf(@RequestBody SigningWorkflowController.GuestInput b){return workflow.guestPdf(b);}
 @PostMapping("/act") public ResponseEntity<Void> act(@RequestBody SigningWorkflowController.GuestInput b){workflow.guestAct(b);return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();}
}
