package com.example.directory.member;

import jakarta.persistence.*;

import java.time.LocalDate;
import java.time.Period;

/**
 * One person in the directory. Every member is also a login account:
 * only people in this table can sign in.
 */
@Entity
@Table(name = "member")
public class Member {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String firstName;

    @Column(nullable = false, length = 100)
    private String lastName;

    /** Stored instead of age so the age shown is always current. */
    private LocalDate birthDate;

    @Column(length = 40)
    private String phone;

    @Column(nullable = false, unique = true, length = 254)
    private String email;

    /** Always stored lower-case so logins are case-insensitive. */
    @Column(nullable = false, unique = true, length = 100)
    private String username;

    /** BCrypt hash, never the password itself. */
    @Column(nullable = false, length = 100)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Role role = Role.USER;

    /** True after an admin sets a temporary password; the member must pick their own at next login. */
    @Column(nullable = false)
    private boolean mustChangePassword = true;

    /** The photo bytes live in {@link MemberPhoto} so listing 300 people doesn't load 300 images. */
    @Column(nullable = false)
    private boolean hasPhoto;

    /** Goes up each time the photo changes, so phones don't keep showing a cached old photo. */
    @Column(nullable = false)
    private int photoVersion;

    protected Member() {
    }

    public Member(String firstName, String lastName, LocalDate birthDate, String phone,
                  String email, String username, Role role) {
        this.firstName = firstName.strip();
        this.lastName = lastName.strip();
        this.birthDate = birthDate;
        this.phone = phone == null || phone.isBlank() ? null : phone.strip();
        this.email = email.strip().toLowerCase();
        this.username = username.strip().toLowerCase();
        this.role = role;
    }

    public Integer getAge() {
        return birthDate == null ? null : Period.between(birthDate, LocalDate.now()).getYears();
    }

    public String getFullName() {
        return firstName + " " + lastName;
    }

    public String getInitials() {
        return (firstName.isEmpty() ? "" : firstName.substring(0, 1))
                + (lastName.isEmpty() ? "" : lastName.substring(0, 1));
    }

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }

    public Long getId() { return id; }
    public String getFirstName() { return firstName; }
    public String getLastName() { return lastName; }
    public LocalDate getBirthDate() { return birthDate; }
    public String getPhone() { return phone; }
    public String getEmail() { return email; }
    public String getUsername() { return username; }
    public String getPasswordHash() { return passwordHash; }
    public Role getRole() { return role; }
    public boolean isMustChangePassword() { return mustChangePassword; }
    public boolean isHasPhoto() { return hasPhoto; }
    public int getPhotoVersion() { return photoVersion; }

    public void setPassword(String passwordHash, boolean mustChangePassword) {
        this.passwordHash = passwordHash;
        this.mustChangePassword = mustChangePassword;
    }

    public void setHasPhoto(boolean hasPhoto) { this.hasPhoto = hasPhoto; }
    public void photoChanged() { this.hasPhoto = true; this.photoVersion++; }
    public void setRole(Role role) { this.role = role; }

    /** Updates contact details from a re-import. Blank values keep what was there. */
    public boolean updateDetails(String firstName, String lastName, LocalDate birthDate, String phone) {
        boolean changed = false;
        if (firstName != null && !firstName.isBlank() && !firstName.strip().equals(this.firstName)) {
            this.firstName = firstName.strip();
            changed = true;
        }
        if (lastName != null && !lastName.isBlank() && !lastName.strip().equals(this.lastName)) {
            this.lastName = lastName.strip();
            changed = true;
        }
        if (birthDate != null && !birthDate.equals(this.birthDate)) {
            this.birthDate = birthDate;
            changed = true;
        }
        if (phone != null && !phone.isBlank() && !phone.strip().equals(this.phone)) {
            this.phone = phone.strip();
            changed = true;
        }
        return changed;
    }
}
