package com.teamtime.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class ResetPasswordRequest {

    @NotBlank(message = "Email boş bırakılamaz")
    @Email(message = "Email formatı doğru olmalı")
    private String email;

    @NotBlank(message = "Yeni şifre boş bırakılamaz")
    @Size(min = 6, message = "Yeni şifre en az 6 karakter olmalı")
    private String newPassword;

    @NotBlank(message = "Şifre tekrarı boş bırakılamaz")
    private String confirmPassword;

    @NotBlank(message = "Kod boş bırakılamaz")
    @Pattern(regexp = "\\d{6}", message = "Kod 6 haneli olmalı")
    private String code;

    public ResetPasswordRequest() {
    }

    public ResetPasswordRequest(String email, String newPassword, String confirmPassword, String code) {
        this.email = email;
        this.newPassword = newPassword;
        this.confirmPassword = confirmPassword;
        this.code = code;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getNewPassword() {
        return newPassword;
    }

    public void setNewPassword(String newPassword) {
        this.newPassword = newPassword;
    }

    public String getConfirmPassword() {
        return confirmPassword;
    }

    public void setConfirmPassword(String confirmPassword) {
        this.confirmPassword = confirmPassword;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }
}
