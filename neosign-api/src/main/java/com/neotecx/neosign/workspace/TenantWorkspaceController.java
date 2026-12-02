package com.neotecx.neosign.workspace;

import java.util.List;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/workspaces")
public class TenantWorkspaceController {

    private final TenantWorkspaceService workspaceService;

    public TenantWorkspaceController(
            TenantWorkspaceService workspaceService) {

        this.workspaceService = workspaceService;
    }

    @GetMapping
    public ResponseEntity<List<TenantWorkspaceResponse>> list() {

        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(workspaceService.listWorkspaces());
    }

    @GetMapping("/{tenantId}")
    public ResponseEntity<TenantWorkspaceResponse> get(
            @PathVariable Long tenantId) {

        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(workspaceService.getWorkspace(tenantId));
    }
}
