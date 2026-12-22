package com.neotecx.neosign.user.dto;

import com.neotecx.neosign.user.UserStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateUserStatusRequest(

    @NotNull
    UserStatus status

) {}
