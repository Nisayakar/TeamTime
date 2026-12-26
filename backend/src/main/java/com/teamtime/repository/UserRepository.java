package com.teamtime.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.teamtime.entity.User;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.teamtime.entity.SystemRole;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
        Optional<User> findByEmail(String email);
        Optional<User> findByEmailIgnoreCase(String email);
        boolean existsByEmailIgnoreCase(String email);
        boolean existsByUsernameIgnoreCase(String username);
        /** Ad, soyad ve kullanıcı adında parça arama; e-posta yalnızca tam adresle eşleşir. */
        @org.springframework.data.jpa.repository.Query("""
                SELECT u FROM User u
                WHERE LOWER(u.username) LIKE LOWER(CONCAT('%', :pattern, '%')) ESCAPE '\\'
                   OR LOWER(u.name) LIKE LOWER(CONCAT('%', :pattern, '%')) ESCAPE '\\'
                   OR LOWER(u.surname) LIKE LOWER(CONCAT('%', :pattern, '%')) ESCAPE '\\'
                   OR LOWER(u.email) = :email
                """)
        List<User> searchUsers(@org.springframework.data.repository.query.Param("pattern") String pattern,
                @org.springframework.data.repository.query.Param("email") String email,
                org.springframework.data.domain.Pageable pageable);

        long countByBlockedTrue();

        long countBySystemRole(SystemRole systemRole);

        @Query("""
                select u from User u
                where lower(u.name) like lower(concat('%', :search, '%'))
                   or lower(u.surname) like lower(concat('%', :search, '%'))
                   or lower(concat(u.name, ' ', u.surname)) like lower(concat('%', :search, '%'))
                   or lower(u.username) like lower(concat('%', :search, '%'))
                   or lower(u.email) like lower(concat('%', :search, '%'))
                """)
        Page<User> searchForAdmin(@Param("search") String search, Pageable pageable);
//Spring Data JPA metodun ismine bakarak arka planda otomatik SQL oluşturuyor.
}
