package com.neotecx.neosign.security.dto;

public record CurrentUserResponse(

    Long userId,

    String email,

    String fullName,

    boolean platformAdmin

) {
}
