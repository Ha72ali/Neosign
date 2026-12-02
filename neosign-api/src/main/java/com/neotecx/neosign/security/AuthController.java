package com.neotecx.neosign.security;

import com.neotecx.neosign.security.dto.LoginRequest;
import com.neotecx.neosign.security.dto.LoginResponse;
import com.neotecx.neosign.security.dto.CurrentUserResponse;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import java.util.Locale;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.CacheControl;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final LoginService loginService;
    private final LoginRateLimitService rateLimitService;
    private final CurrentUserProfileService currentUserProfileService;

    public AuthController(
            LoginService loginService,
            LoginRateLimitService rateLimitService,
            CurrentUserProfileService currentUserProfileService) {

        this.loginService = loginService;
        this.rateLimitService = rateLimitService;
        this.currentUserProfileService = currentUserProfileService;
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest) {

        String clientIp = httpRequest.getRemoteAddr();

        String normalizedEmail =
            request.email().trim().toLowerCase(Locale.ROOT);

        String rateLimitKey =
            clientIp + ":" + normalizedEmail;

        if (!rateLimitService.allowAttempt(rateLimitKey)) {
            throw new ResponseStatusException(
                HttpStatus.TOO_MANY_REQUESTS,
                "Too many login attempts. Try again later."
            );
        }

        LoginResponse response =
            loginService.login(request);

        return ResponseEntity.ok(response);
    }

    @GetMapping("/me")
    public ResponseEntity<CurrentUserResponse> me() {

        CurrentUserResponse response =
                currentUserProfileService.getCurrentUser();

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(response);
    }
}
