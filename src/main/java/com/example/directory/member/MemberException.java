package com.example.directory.member;

/** A problem with the request that should be shown to the admin/user as a plain message. */
public class MemberException extends RuntimeException {
    public MemberException(String message) {
        super(message);
    }
}
