package com.lovezs.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** Django's built-in auth_user table. id is INTEGER (Django's own AutoField). */
@Entity
@Table(name = "auth_user")
@Getter
@Setter
@NoArgsConstructor
public class UserEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @Column(name = "password", length = 128, nullable = false)
    private String password;

    @Column(name = "last_login")
    private Instant lastLogin;

    @Column(name = "is_superuser", nullable = false)
    private Boolean isSuperuser = false;

    @Column(name = "username", length = 150, nullable = false, unique = true)
    private String username;

    @Column(name = "first_name", length = 150, nullable = false)
    private String firstName = "";

    @Column(name = "last_name", length = 150, nullable = false)
    private String lastName = "";

    @Column(name = "email", length = 254, nullable = false)
    private String email = "";

    @Column(name = "is_staff", nullable = false)
    private Boolean isStaff = false;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @Column(name = "date_joined", nullable = false, updatable = false)
    private Instant dateJoined;

    public Long idAsLong() {
        return id == null ? null : id.longValue();
    }
}
