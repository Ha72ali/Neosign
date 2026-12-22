
package com.neotecx.neosign.security;

import com.neotecx.neosign.security.dto.LoginRequest;
import com.neotecx.neosign.security.dto.LoginResponse;
import com.neotecx.neosign.tenant.TenantResponse;
import com.neotecx.neosign.user.User;
import com.neotecx.neosign.user.UserRepository;

import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LoginService {

    private final NeoSignAuthenticationService authenticationService;
    private final JwtService jwtService;
    private final UserRepository userRepository;

    public LoginService(
            NeoSignAuthenticationService authenticationService,
            JwtService jwtService,
            UserRepository userRepository) {

        this.authenticationService = authenticationService;
        this.jwtService = jwtService;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public LoginResponse login(LoginRequest request) {

        Authentication authentication =
            authenticationService.authenticate(
                request.email(),
                request.password()
            );

        User user = userRepository
            .findByEmail(authentication.getName())
            .orElseThrow(() ->
                new BadCredentialsException(
                    "Invalid email or password"
                )
            );

        String accessToken =
            jwtService.generateAccessToken(user.getId());

        return new LoginResponse(
            accessToken,
            "Bearer",
            jwtService.getExpirationSeconds(),
            user.getId(),
            user.getEmail(),
            user.getFullName()
        );
    }
}
