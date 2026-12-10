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

    private final JwtService jwtService;
    private final SessionRevocationService revocations;
    private final LoginService loginService;
    private final LoginRateLimitService rateLimitService;
    private final CurrentUserProfileService currentUserProfileService;

    public AuthController(
            LoginService loginService,
            LoginRateLimitService rateLimitService,
            CurrentUserProfileService currentUserProfileService, JwtService jwtService, SessionRevocationService revocations) {
        this.jwtService = jwtService;
        this.revocations = revocations;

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

        if (!rateLimitService.allowLogin(clientIp, normalizedEmail)) {
            throw new ResponseStatusException(
                HttpStatus.TOO_MANY_REQUESTS,
                "Too many login attempts. Try again later."
            );
        }

        LoginResponse response =
            loginService.login(request);

        return ResponseEntity.ok(response);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        String token = header.substring(7).trim();
        revocations.revoke(token, jwtService.extractExpiration(token));
        return ResponseEntity.noContent().build();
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
