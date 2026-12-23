package com.teamtime.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Column;


@Entity
@Table(name="users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;

    private String surname;

    private String email;

    @Column(nullable = false, unique = true)
    private String username;

    private String password;

    @Column(name = "profile_image_path")
    private String profileImagePath;

    // Sistem rolü ve engel durumu: veritabanında boş kalırsa USER / engelsiz sayılır.
    @Enumerated(EnumType.STRING)
    @Column(name = "system_role", length = 20)
    private SystemRole systemRole = SystemRole.USER;

    @Column(name = "blocked")
    private Boolean blocked = Boolean.FALSE;


    public User() {

    }

    public User(Long id, String name, String surname, String email, String password) {
        this.id = id;
        this.name = name;
        this.surname = surname;
        this.email = email;
        this.password = password;
        this.username = "user_" + java.util.UUID.randomUUID().toString().substring(0, 8);
    }


    public User(Long id, String name, String surname, String username, String email, String password) {
        this.id = id;
        this.name = name;
        this.surname = surname;
        this.username = username;
        this.email = email;
        this.password = password;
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


    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPassword() {
        return password;
    }


    public void setPassword(String password) {
        this.password = password;
    }

    public String getProfileImagePath() {
        return profileImagePath;
    }

    public void setProfileImagePath(String profileImagePath) {
        this.profileImagePath = profileImagePath;
    }

    public SystemRole getSystemRole() {
        return systemRole == null ? SystemRole.USER : systemRole;
    }

    public void setSystemRole(SystemRole systemRole) {
        this.systemRole = systemRole == null ? SystemRole.USER : systemRole;
    }

    public boolean isBlocked() {
        return Boolean.TRUE.equals(blocked);
    }

    public void setBlocked(boolean blocked) {
        this.blocked = blocked;
    }
}
