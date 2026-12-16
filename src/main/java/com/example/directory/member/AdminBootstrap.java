package com.example.directory.member;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * On a brand-new server the directory is empty, so nobody could sign in.
 * If ADMIN_EMAIL (and ADMIN_PASSWORD) are set and there is no administrator yet, this creates one.
 * After that, the admin imports the spreadsheet from the website (menu → Import spreadsheet).
 */
@Component
@Order(1)
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final MemberService memberService;
    private final String email;
    private final String password;
    private final String firstName;
    private final String lastName;

    public AdminBootstrap(MemberService memberService,
                          @Value("${app.admin.email:}") String email,
                          @Value("${app.admin.password:}") String password,
                          @Value("${app.admin.first-name:Admin}") String firstName,
                          @Value("${app.admin.last-name:Administrator}") String lastName) {
        this.memberService = memberService;
        this.email = email;
        this.password = password;
        this.firstName = firstName;
        this.lastName = lastName;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (email == null || email.isBlank()) {
            return;
        }
        memberService.ensureAdmin(email, password, firstName, lastName).ifPresent(log::info);
    }
}
