package com.example.directory.web;

import com.example.directory.member.Member;
import com.example.directory.security.CurrentMemberInterceptor;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/** Makes the signed-in member available to every page template as {@code me}. */
@ControllerAdvice
public class GlobalModel {

    @ModelAttribute("me")
    public Member me(HttpServletRequest request) {
        return (Member) request.getAttribute(CurrentMemberInterceptor.ATTRIBUTE);
    }
}
