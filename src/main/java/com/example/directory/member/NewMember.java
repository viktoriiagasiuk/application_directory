package com.example.directory.member;

import java.time.LocalDate;

/** The details needed to add a person, whether from the admin form or the spreadsheet import. */
public record NewMember(
        String firstName,
        String lastName,
        LocalDate birthDate,
        String phone,
        String email,
        String username,   // blank = use the email address as the username
        Role role) {
}
