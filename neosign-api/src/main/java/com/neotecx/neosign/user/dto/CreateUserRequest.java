package com.neotecx.neosign.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateUserRequest(

    @NotBlank
    @Email
    @Size(max = 254)
    String email,

    @NotBlank
    @Size(max = 150)
    String fullName,

    @NotBlank
    @Size(min = 12, max = 72)
    String password

) {}
