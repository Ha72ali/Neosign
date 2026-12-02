package com.neotecx.neosign.user;

import com.neotecx.neosign.user.dto.*;

import jakarta.validation.Valid;

import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/platform/users")
public class PlatformUserController {

    private final PlatformUserService service;

    public PlatformUserController(
            PlatformUserService service) {

        this.service = service;
    }

    @GetMapping
    public Page<UserResponse> findAll(
            @RequestParam(defaultValue = "") String search,
            @RequestParam(required = false) UserStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        return service.findAll(search, status, page, size);
    }

    @GetMapping("/{id}")
    public UserResponse findById(@PathVariable Long id) {

        return service.findById(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse create(
            @Valid @RequestBody CreateUserRequest request) {

        return service.create(request);
    }

    @PutMapping("/{id}")
    public UserResponse update(
            @PathVariable Long id,
            @Valid @RequestBody UpdateUserRequest request) {

        return service.update(id, request);
    }

    @PatchMapping("/{id}/status")
    public UserResponse updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateUserStatusRequest request) {

        return service.updateStatus(id, request.status());
    }
}
