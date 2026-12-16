package com.example.directory.web;

import com.example.directory.member.MemberException;
import com.example.directory.member.MemberService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Lets a signed-in member change their own password (required on first login). */
@Controller
public class AccountController {

    private final MemberService memberService;

    public AccountController(MemberService memberService) {
        this.memberService = memberService;
    }

    @GetMapping("/account/password")
    public String passwordForm(Model model) {
        model.addAttribute("minLength", MemberService.MIN_PASSWORD_LENGTH);
        return "account/password";
    }

    @PostMapping("/account/password")
    public String changePassword(Authentication auth,
                                 @RequestParam String currentPassword,
                                 @RequestParam String newPassword,
                                 @RequestParam String confirmPassword,
                                 Model model, RedirectAttributes redirect) {
        try {
            memberService.changePassword(auth.getName(), currentPassword, newPassword, confirmPassword);
        } catch (MemberException e) {
            model.addAttribute("error", e.getMessage());
            model.addAttribute("minLength", MemberService.MIN_PASSWORD_LENGTH);
            return "account/password";
        }
        redirect.addFlashAttribute("message", "Your password has been changed.");
        return "redirect:/members";
    }
}
