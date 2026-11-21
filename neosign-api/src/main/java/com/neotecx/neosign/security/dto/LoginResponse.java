
package com.neotecx.neosign.security.dto;

public record LoginResponse(

    String accessToken,

    String tokenType,

    long expiresIn,

    Long userId,

    String email,

    String fullName

) {
}
