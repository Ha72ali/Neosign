package com.neotecx.neosign.document;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.Map;
@RestController
@RequestMapping("/api/v1/guest-sign")
public class GuestSigningController {
 private final SigningWorkflowController workflow;
 private final GuestRequestRateLimiter limiter;
 public GuestSigningController(SigningWorkflowController workflow, GuestRequestRateLimiter limiter){this.workflow=workflow;this.limiter=limiter;}
 private void throttle(HttpServletRequest request){
  if(!limiter.allow(request.getRemoteAddr())) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Too many requests. Try again later.");
 }
 @PostMapping("/review") public ResponseEntity<Map<String,Object>> review(@RequestBody SigningWorkflowController.GuestInput b,HttpServletRequest request){throttle(request);return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(workflow.guestReview(b));}
 @PostMapping("/pdf") public ResponseEntity<byte[]> pdf(@RequestBody SigningWorkflowController.GuestInput b,HttpServletRequest request){throttle(request);return workflow.guestPdf(b);}
 @PostMapping("/act") public ResponseEntity<Void> act(@RequestBody SigningWorkflowController.GuestInput b,HttpServletRequest request){throttle(request);workflow.guestAct(b);return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();}
}
