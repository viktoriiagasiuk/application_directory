package com.example.directory.security;

import com.example.directory.member.Member;
import com.example.directory.member.MemberRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Optional;

/**
 * Runs before every page for signed-in users:
 * <ul>
 *   <li>if the member was deleted, signs them out immediately;</li>
 *   <li>if they still have a temporary password, sends them to choose their own;</li>
 *   <li>otherwise makes the current member available to pages as {@code me}.</li>
 * </ul>
 */
@Component
public class CurrentMemberInterceptor implements HandlerInterceptor {

    public static final String ATTRIBUTE = "me";
    static final String PASSWORD_PAGE = "/account/password";

    private final MemberRepository members;

    public CurrentMemberInterceptor(MemberRepository members) {
        this.members = members;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return true;
        }
        Optional<Member> member = members.findByUsername(auth.getName());
        if (member.isEmpty()) {
            request.getSession().invalidate();
            SecurityContextHolder.clearContext();
            response.sendRedirect(request.getContextPath() + "/login?removed");
            return false;
        }
        request.setAttribute(ATTRIBUTE, member.get());
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (member.get().isMustChangePassword() && !path.equals(PASSWORD_PAGE)) {
            response.sendRedirect(request.getContextPath() + PASSWORD_PAGE);
            return false;
        }
        return true;
    }
}
