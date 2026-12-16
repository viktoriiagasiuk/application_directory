package com.example.directory.security;

import com.example.directory.member.Member;
import com.example.directory.member.MemberRepository;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

/** Lets members sign in with either their username or their email address. Nobody else can sign in. */
@Service
public class MemberUserDetailsService implements UserDetailsService {

    private final MemberRepository members;
    private final LoginAttemptService loginAttempts;

    public MemberUserDetailsService(MemberRepository members, LoginAttemptService loginAttempts) {
        this.members = members;
        this.loginAttempts = loginAttempts;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String input) {
        String name = input == null ? "" : input.strip().toLowerCase(Locale.ROOT);
        Member member = members.findByUsername(name)
                .or(() -> members.findByEmail(name))
                .orElseThrow(() -> new UsernameNotFoundException("No such member"));
        boolean blocked = loginAttempts.isBlocked(name)
                || loginAttempts.isBlocked(member.getUsername())
                || loginAttempts.isBlocked(member.getEmail());
        return User.withUsername(member.getUsername())
                .password(member.getPasswordHash())
                .roles(member.getRole().name())
                .accountLocked(blocked)
                .build();
    }
}
