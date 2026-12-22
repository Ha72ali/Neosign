package com.neotecx.neosign.membership;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import com.neotecx.neosign.membership.PlatformMembershipService.*;

@RestController
@RequestMapping("/api/v1/platform/tenants/{tenantId}")
public class PlatformMembershipController {

    private final PlatformMembershipService service;

    public PlatformMembershipController(
            PlatformMembershipService service) {

        this.service = service;
    }

    public record CreateMembershipRequest(
        @NotNull @Positive Long userId,
        @NotNull @Positive Long roleId
    ) {}

    public record MembershipStatusRequest(
        @NotNull MembershipStatus status
    ) {}

    @GetMapping("/memberships")
    public List<MembershipResponse> findAll(
            @PathVariable Long tenantId) {

        return service.findAll(tenantId);
    }

    @GetMapping("/roles")
    public List<RoleResponse> findRoles(
            @PathVariable Long tenantId) {

        return service.findRoles(tenantId);
    }

    @PostMapping("/memberships")
    @ResponseStatus(HttpStatus.CREATED)
    public MembershipResponse create(
            @PathVariable Long tenantId,
            @Valid @RequestBody CreateMembershipRequest request) {

        return service.create(
            tenantId,
            request.userId(),
            request.roleId()
        );
    }

    @PatchMapping("/memberships/{membershipId}/status")
    public MembershipResponse updateStatus(
            @PathVariable Long tenantId,
            @PathVariable Long membershipId,
            @Valid @RequestBody MembershipStatusRequest request) {

        return service.updateStatus(
            tenantId, membershipId, request.status()
        );
    }

    @PutMapping("/memberships/{membershipId}/roles/{roleId}")
    public MembershipResponse assignRole(
            @PathVariable Long tenantId,
            @PathVariable Long membershipId,
            @PathVariable Long roleId) {

        return service.assignRole(
            tenantId, membershipId, roleId
        );
    }

    @DeleteMapping("/memberships/{membershipId}/roles/{roleId}")
    public MembershipResponse removeRole(
            @PathVariable Long tenantId,
            @PathVariable Long membershipId,
            @PathVariable Long roleId) {

        return service.removeRole(
            tenantId, membershipId, roleId
        );
    }
}
