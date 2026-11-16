package com.shi.saas.module.system.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChangePasswordReq(
        @NotBlank @Size(max = 128) String oldPassword,
        @NotBlank @Size(max = 128) String newPassword) {

    @Override
    public String toString() {
        return "ChangePasswordReq[***]";
    }
}
