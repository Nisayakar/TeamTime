package com.teamtime.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.teamtime.entity.SystemRole;

public class LoginResponse {

    private Long id;
    private String name;
    private String surname;
    private String email;
    private String token;
    private String profileImageUrl;
    private SystemRole systemRole = SystemRole.USER;

    public LoginResponse() {
    }

    public LoginResponse(Long id, String name, String surname, String email, String token, String profileImageUrl) {
        this.id = id;
        this.name = name;
        this.surname = surname;
        this.email = email;
        this.token = token;
        this.profileImageUrl = profileImageUrl;
    }

    public LoginResponse(
            Long id,
            String name,
            String surname,
            String email,
            String token,
            String profileImageUrl,
            SystemRole systemRole
    ) {
        this(id, name, surname, email, token, profileImageUrl);
        this.systemRole = systemRole == null ? SystemRole.USER : systemRole;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getSurname() {
        return surname;
    }

    public void setSurname(String surname) {
        this.surname = surname;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    /** Yanıt gövdesine yazılmaz: token istemciye yalnızca HttpOnly çerezle verilir. */
    @JsonIgnore
    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public String getProfileImageUrl() {
        return profileImageUrl;
    }

    public void setProfileImageUrl(String profileImageUrl) {
        this.profileImageUrl = profileImageUrl;
    }

    public SystemRole getSystemRole() {
        return systemRole;
    }

    public void setSystemRole(SystemRole systemRole) {
        this.systemRole = systemRole;
    }
}
